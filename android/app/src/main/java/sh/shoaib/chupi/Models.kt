package sh.shoaib.chupi

import android.net.Uri
import android.provider.OpenableColumns
import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.InputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPInputStream

data class Download(val name: String, val revision: String, val hash: String, val size: Long) {
    val url: String get() {
        val model = name.replace(' ', '-')
        return "https://huggingface.co/litert-community/$model/resolve/$revision/${model}_dynamic_wi4b32_afp32.litertlm"
    }
}
val catalog = listOf(
    Download(SMALL, "8d42ab5f1db14cad987fac57aeb17d070f9e180d", "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0", 343490560),
    Download(LARGE, "3e71fdc616e563401dead2e0992fbf39c79390f6", "2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8", 977184032)
)

object NativeSpeech {
    init { System.loadLibrary("chupi") }
    external fun decode(directory: String, custom: String, language: String, last: String,
                        dictionary: ByteArray, audio: ShortArray): ByteArray?
}

data class Transcript(val text: String, val language: String)

fun parseSpeech(bytes: ByteArray): Transcript {
    val lines = bytes.decodeToString().lineSequence().iterator()
    val language = lines.next()
    val text = buildString {
        for (line in lines) {
            if (line.isBlank()) continue
            val words = JSONArray(line)
            for (i in 0 until words.length()) {
                val item = words.getJSONObject(i)
                if (isNotEmpty() && !item.optBoolean("join")) append(' ')
                append(item.getString("text"))
            }
        }
    }
    return Transcript(text.trim(), language)
}

class Models(private val app: Chupi) {
    private val dir = File(app.noBackupFilesDir, "models").apply { mkdirs() }
    private val bundled = listOf("bn.tzf","en-ru-uk.tzf","tinylid.bin","silero_vad.onnx")
    private val local = Dispatchers.IO.limitedParallelism(1)
    val progress = MutableStateFlow("")
    val installed = MutableStateFlow(catalog.filter { file(it.name).length() == it.size }.map { it.name })
    private var last = "bn"
    private var transfer: Job? = null
    private fun file(name: String) = File(dir, app.prefs.value.imports[name] ?: "$name.litertlm")
    fun available(name: String) = name in installed.value || name in app.prefs.value.imports

    suspend fun recognize(config: Config, samples: ShortArray): Transcript = withContext(local) {
        for (asset in bundled) {
            val dest = File(dir, asset)
            if (dest.exists()) continue
            val tmp = File(dir, "$asset.tmp")
            app.assets.open("models/$asset").use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            }
            check(tmp.renameTo(dest))
        }
        val custom = if (config.recognizer == TINY) "" else file(config.recognizer).absolutePath
        val bytes = checkNotNull(NativeSpeech.decode(dir.absolutePath, custom, config.language,
            last, config.speechHints().toByteArray(), samples))
        parseSpeech(bytes).also { if (it.text.isNotBlank() && it.language in listOf("en","bn")) last = it.language }
    }

    private fun install(task: suspend (File) -> Unit) {
        if (transfer?.isActive == true) return
        transfer = app.scope.launch {
            val tmp = File(dir, "model.part")
            progress.value = "Preparing…"
            try {
                task(tmp)
                installed.value = catalog.filter { file(it.name).length() == it.size }.map { it.name }
            } catch (e: Exception) {
                if (e !is CancellationException) app.problem.value = when (e) {
                    is IOException -> "Transfer interrupted. Check your connection and free space."
                    is IllegalArgumentException -> "The model file is incomplete or incompatible."
                    else -> "Model installation failed. Check storage and try again."
                }
            } finally {
                tmp.delete()
                progress.value = ""
            }
        }
    }
    fun cancel() = transfer?.cancel()

    private suspend fun copy(input: InputStream, tmp: File, label: String, max: Long, append: Boolean = false) {
        val buf = ByteArray(128 * 1024)
        var total = if (append) tmp.length() else 0L
        FileOutputStream(tmp, append).buffered().use { out ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                total += n
                require(total <= max)
                out.write(buf,0,n)
                progress.value = "$label · ${total / 1_000_000} MB"
            }
        }
        require(total > 1024)
    }

    private val downloader = OkHttpClient.Builder().readTimeout(65,TimeUnit.SECONDS)
        .connectTimeout(25, TimeUnit.SECONDS).build()

    fun download(model: Download) = install { tmp ->
        withContext(Dispatchers.IO) {
            if (dir.usableSpace < model.size + 64_000_000) throw IOException("Insufficient space")
            tmp.delete()
            for (attempt in 0..2) {
                ensureActive()
                val offset = tmp.length()
                val req = Request.Builder().url(model.url)
                if (offset > 0) req.header("Range", "bytes=$offset-")
                try {
                    downloader.newCall(req.build()).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("Download rejected")
                        val resume = response.code == 206
                        if (resume) require(response.header("Content-Range")?.startsWith("bytes $offset-") == true)
                        copy(response.body!!.byteStream(), tmp, model.name, model.size, resume)
                    }
                    if (tmp.length() == model.size) break
                    throw IOException("Short read")
                } catch (e: IOException) {
                    if (attempt == 2) throw e
                    progress.value = "Retrying download…"
                    delay(1000L * (attempt+1))
                }
            }
            progress.value = "Checking model…"
            val digest = MessageDigest.getInstance("SHA-256")
            tmp.inputStream().use { input ->
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer,0,count)
                }
            }
            require(digest.digest().joinToString("") { "%02x".format(it) } == model.hash)
            ensureActive()
            check(tmp.renameTo(file(model.name)))
        }
    }

    fun importModel(uri: Uri) = install { tmp ->
        val (name, dest) = withContext(Dispatchers.IO) {
            val resolver = app.contentResolver
            val filename = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null,null,null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: error("Missing file")
            val ext = filename.lowercase().removeSuffix(".gz").substringAfterLast('.')
            require(ext == "litertlm" || ext == "tzf")
            val id = UUID.randomUUID().toString()
            val label = filename.substringBeforeLast(".gz").substringBeforeLast('.').take(35) + " · " + id.take(5)
            checkNotNull(resolver.openInputStream(uri)).use { source ->
                val input = if (filename.endsWith(".gz",true)) GZIPInputStream(source) else source
                copy(input, tmp, "Importing", minOf(dir.usableSpace - 32_000_000, 4_000_000_000L))
            }
            val magic = if (ext == "tzf") "TZF" else "LITERTLM"
            require(tmp.inputStream().use { it.readNBytes(magic.length).decodeToString() } == magic)
            ensureActive()
            val target = File(dir, "$id.$ext")
            check(tmp.renameTo(target))
            label to target.name
        }
        app.update { it.copy(imports = it.imports + (name to dest)) }
    }

    fun remove(name: String) {
        if (app.session.busy) return
        file(name).delete()
        installed.value -= name
        app.update { cfg ->
            cfg.copy(imports = cfg.imports - name,
                speech = if (name == cfg.speech) TINY else cfg.speech,
                text = if (name == cfg.text) RAW else cfg.text,
                modes = cfg.modes.map { it.copy(speech = if (it.speech == name) DEFAULT else it.speech,
                    text = if (it.text == name) DEFAULT else it.text) })
        }
        release()
    }

    // Serialize native inference, independent of the caller's timeout.
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private var current = ""
    private var engine: Engine? = null
    private var idle: Job? = null
    private var prepared: Conversation? = null
    private var preparedPrompt = ""

    private fun clearPrepared() {
        prepared?.close()
        prepared = null
        preparedPrompt = ""
    }

    private fun newConversation(model: Engine, prompt: String): Conversation {
        val review = prompt == REVIEW_PROMPT || prompt == BATCH_REVIEW_PROMPT
        return model.createConversation(ConversationConfig(systemInstruction = Contents.of(prompt),
            extraContext = mapOf("enable_thinking" to false),
            maxOutputToken = if (review) 12 else 1400,
            samplerConfig = if (review) SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 42) else null,
            automaticToolCalling = false, prefillPrefaceOnInit = true))
    }

    private fun takeConversation(model: Engine, prompt: String): Conversation {
        if (preparedPrompt != prompt) clearPrepared()
        return prepared?.also { prepared = null; preparedPrompt = "" } ?: newConversation(model,prompt)
    }


    fun release() {
        app.scope.launch(worker) {
            clearPrepared()
            engine?.close()
            engine = null
            current = ""
        }
    }

    private fun load(name: String): Engine {
        if (current == name) engine?.let { return it }
        clearPrepared()
        engine?.close()
        engine = null
        val candidate = Engine(EngineConfig(modelPath = file(name).absolutePath, backend = Backend.CPU(),
            maxNumTokens = 4096, cacheDir = app.cacheDir.absolutePath))
        candidate.initialize()
        current = name
        engine = candidate
        return candidate
    }
    fun warm(config: Config) {
        val reviewer = config.reviewModel(installed.value)
        val name = reviewer ?: config.cleaner
        if (name !in config.localText || !available(name)) return
        val prompt = if (reviewer != null) REVIEW_PROMPT else config.instructionsForCleanup()
        idle?.cancel()
        app.scope.launch(worker) {
            runCatching {
                val model = load(name)
                if (preparedPrompt != prompt || prepared == null) {
                    clearPrepared()
                    prepared = newConversation(model, prompt)
                    preparedPrompt = prompt
                }
            }
        }
        idle = app.scope.launch { delay(180_000); release() }
    }
    internal suspend fun checkSpellings(name: String, review: SpellingReview): String =
        polish(name, review.prompt, listOf(requireNotNull(review.input)))

    suspend fun polish(name: String, prompt: String, inputs: List<String>): String {
        val answer = CompletableDeferred<String>()
        val task = app.scope.launch(worker) {
            try {
                val model = load(name)
                val parts = mutableListOf<String>()
                for (part in inputs) {
                    ensureActive()
                    takeConversation(model,prompt).use { conversation ->
                        val handle = answer.invokeOnCompletion { if (it != null) runCatching { conversation.cancelProcess() } }
                        try {
                            ensureActive()
                            val output = conversation.sendMessage("$part\n/no_think").contents.toString()
                                .substringAfterLast("</think>").trim()
                            require(output.isNotBlank() && !output.startsWith("<think>"))
                            parts += output
                        } finally { handle.dispose() }
                    }
                }
                answer.complete(parts.joinToString(" "))
            } catch (e: Throwable) {
                answer.completeExceptionally(e)
            }
        }
        return try { answer.await() } finally { task.cancel(); answer.cancel() }
    }
}
