package sh.shoaib.chupi

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

fun wav(samples: ShortArray): ByteArray {
    val size = samples.size * 2
    return ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(36 + size); put("WAVEfmt ".toByteArray())
        putInt(16); putShort(1); putShort(1); putInt(16000); putInt(32000)
        putShort(2); putShort(16); put("data".toByteArray()); putInt(size)
        asShortBuffer().put(samples)
    }.array()
}

class Providers(
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(50, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build(),
    private val settings: () -> Config
) {
    // Check the live setting for each chunk. Don't share removed entries or
    // start sharing mid-recording when the session began with hints off.
    private fun canShare(cfg: Config): Boolean {
        val live = settings()
        return cfg.cloudDictionary && live.cloudDictionary && !cfg.offline && !live.offline &&
            cfg.dictionary == live.dictionary && cfg.heardAs == live.heardAs &&
            cfg.exactDictionary == live.exactDictionary
    }

    private suspend fun request(provider: String, url: String, payload: RequestBody): JSONObject {
        val cfg = settings()
        check(provider in providers && cfg.allowed(provider))
        val secret = cfg.keys.getValue(provider)
        val builder = Request.Builder().url(url).post(payload)
        when (provider) {
            OPEN -> builder.header("Authorization", "Bearer $secret")
            CLAUDE -> builder.header("x-api-key", secret).header("anthropic-version", "2023-06-01")
            ELEVEN -> builder.header("xi-api-key", secret)
        }
        val call = client.newCall(builder.build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(IOException("Network error"))
                }
                override fun onResponse(call: Call, response: Response) {
                    val body = runCatching { response.use {
                        check(it.isSuccessful)
                        JSONObject(it.body!!.string())
                    } }
                    continuation.resumeWith(body)
                }
            })
        }
    }

    suspend fun speech(cfg: Config, audio: ShortArray): Transcript {
        val model = requireNotNull(speechCloud[cfg.recognizer])
        val open = model.provider == OPEN
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "speech.wav", wav(audio).toRequestBody("audio/wav".toMediaType()))
            .addFormDataPart(if (open) "model" else "model_id", model.id)
        if (open && !cfg.exactDictionary && canShare(cfg)) {
            // Keep hints short and whole, including multi-byte Bengali names.
            val hints = mutableListOf<String>()
            var remaining = 200
            for (word in cfg.dictionaryWords) {
                val size = word.toByteArray().size + if (hints.isEmpty()) 0 else 2
                if (size > remaining || word.any { it == '<' || it == '>' }) continue
                remaining -= size
                hints += word
            }
            if (model.id == "gpt-transcribe") hints.forEach { form.addFormDataPart("keywords[]", it) }
            else if (hints.isNotEmpty()) form.addFormDataPart("prompt", hints.joinToString(", "))
        }
        if (cfg.language != AUTO) {
            val field = when {
                !open -> "language_code"
                model.id == "gpt-transcribe" -> "languages[]"
                else -> "language"
            }
            form.addFormDataPart(field, cfg.language)
        }
        val url = if (open) "https://api.openai.com/v1/audio/transcriptions" else "https://api.elevenlabs.io/v1/speech-to-text"
        val result = request(model.provider, url, form.build())
        val detected = result.optJSONArray("languages")?.optJSONObject(0)?.optString("code")
        return Transcript(result.getString("text").trim(),
            detected?.takeIf { it.isNotBlank() } ?: result.optString("language_code", cfg.language))
    }

    internal suspend fun cleanupTranscript(cfg: Config, selection: String, text: CleanupText): String? {
        val model = requireNotNull(textCloud[selection])
        check(textCloud[cfg.cloudCleanup.orEmpty()] == model)
        val share = canShare(cfg)
        val review = if (share) text.pendingReview else null
        val approved = mutableSetOf<Int>()
        var cursor = 0
        val parts = mutableListOf<String>()
        for (part in text.inputs(3500, share)) {
            val spelling = review?.let {
                val start = text.transcript.indexOf(part, cursor)
                check(start >= 0)
                cursor = start + part.length
                CloudSpelling.forSegment(text.plan, it, part, start)
            }
            if (share) check(canShare(cfg))
            // History reprocessing can target a mode other than the one on Home.
            val live = settings().copy(mode = cfg.mode)
            check(textCloud[live.cloudCleanup.orEmpty()] == model)
            val prompt = cfg.instructionsForCleanup(share, review = spelling != null)
            val response = cleanup(selection, prompt, spelling?.input ?: part)
            if (spelling == null) parts += response
            else {
                val result = spelling.parse(response) ?: return null
                approved += result.approved
                parts += result.text
            }
        }
        val proposal = parts.joinToString(" ")
        if (review == null) return text.checked(proposal)
        if (!canShare(cfg)) return null
        return text.checked(proposal, approved)
    }

    suspend fun cleanup(selection: String, instruction: String, text: String): String {
        val model = requireNotNull(textCloud[selection])
        val open = model.provider == OPEN
        val obj = if (open) JSONObject().put("model",model.id).put("store",false)
            .put("instructions",instruction).put("input",text)
        else JSONObject().put("model",model.id).put("max_tokens",4096)
            .put("system",instruction).put("messages",JSONArray().put(JSONObject().put("role","user").put("content",text)))
        val url = if (open) "https://api.openai.com/v1/responses" else "https://api.anthropic.com/v1/messages"
        val result = request(model.provider, url, obj.toString().toRequestBody("application/json".toMediaType()))
        check(if (open) result.getString("status") == "completed" else result.optString("stop_reason") != "max_tokens")
        val blocks = if (open) result.getJSONArray("output") else JSONArray().put(result)
        return buildString {
            for (i in 0 until blocks.length()) {
                val contents = blocks.getJSONObject(i).optJSONArray("content") ?: continue
                for (j in 0 until contents.length()) {
                    val item = contents.getJSONObject(j)
                    if (item.optString("type") in listOf("text","output_text")) append(item.getString("text"))
                }
            }
        }.trim().also { check(it.isNotBlank()) }
    }
}
