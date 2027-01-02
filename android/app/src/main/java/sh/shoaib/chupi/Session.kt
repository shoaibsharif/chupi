package sh.shoaib.chupi

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.selects.select
import kotlin.math.abs

enum class Phase { Idle, Starting, Listening, Transcribing, Polishing, Cloud, Finished, Error }
data class Status(
    val phase: Phase = Phase.Idle, val overlay: Boolean = false, val seconds: Int = 0,
    val level: Float = 0f, val result: Dictation? = null, val error: String = ""
) {
    val busy get() = phase !in listOf(Phase.Idle, Phase.Finished, Phase.Error)
}

class Session(private val app: Chupi, private val cloud: Providers = Providers { app.prefs.value }) {
    val status = MutableStateFlow(Status())
    val busy get() = status.value.busy
    private var job: Job? = null
    private var stop = CompletableDeferred<Unit>()
    private var skip = CompletableDeferred<Unit>()
    private var config = Config()
    private var timeout: Job? = null
    fun start(overlay: Boolean) {
        if (busy || !app.ready.value || app.getSystemService(KeyguardManager::class.java).isDeviceLocked) return
        config = app.prefs.value
        status.value = Status(Phase.Starting, overlay)
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("Allow microphone access in Chupi.")
            return
        }
        if (!config.allowed(config.recognizer)) {
            fail("Check the speech provider key or switch to TinyASR.")
            return
        }
        stop = CompletableDeferred()
        skip = CompletableDeferred()
        timeout = app.scope.launch {
            delay(6000)
            if (status.value.phase == Phase.Starting) fail("Microphone unavailable. Try opening Chupi.")
        }
        runCatching {
            if (overlay) app.startActivity(Intent(app, MicGate::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))
            else app.startForegroundService(Intent(app, CaptureService::class.java))
        }.onFailure { fail("Open Chupi to start the microphone.") }
    }
    fun fail(message: String) {
        timeout?.cancel()
        status.update { it.copy(phase = Phase.Error, error = message) }
        app.stopService(Intent(app, CaptureService::class.java))
    }
    fun cancel() {
        timeout?.cancel()
        job?.cancel()
        stop.complete(Unit)
        status.value = Status()
        app.stopService(Intent(app, CaptureService::class.java))
    }
    fun finish() { stop.complete(Unit) }
    fun useRaw() { skip.complete(Unit) }

    fun beginCapture() {
        if (status.value.phase != Phase.Starting) return
        timeout?.cancel()
        val cfg = config
        app.models.warm(cfg)
        val end = stop
        job = app.scope.launch {
            try {
                val transcript = record(cfg, end)
                ensureActive()
                val seconds = status.value.seconds.coerceAtLeast(1)
                if (transcript.text.isBlank()) return@launch fail("No speech detected. Tap to retry.")
                complete(cfg, transcript, seconds, cfg.recognizer)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                fail(if (cfg.recognizer in speechCloud) "Transcription failed. Check your key, model access and connection."
                     else "Couldn't transcribe. Check the microphone and speech model.")
            }
        }
    }

    fun redo(old: Dictation, mode: String) {
        if (busy) return
        skip = CompletableDeferred()
        val cfg = app.prefs.value.copy(mode = mode)
        app.models.warm(cfg)
        status.value = Status(Phase.Polishing, seconds = old.seconds)
        job = app.scope.launch { complete(cfg, Transcript(old.raw, old.language), old.seconds, old.speech) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun record(cfg: Config, end: Deferred<Unit>): Transcript = coroutineScope {
        val audio = Channel<ShortArray>(8)
        val reader = launch(Dispatchers.IO) {
            val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,
                AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(min * 2,32000))
            try {
                mic.startRecording()
                check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                val buffer = ShortArray(16000 * 30)
                var used = 0
                var quiet = 0
                var total = 0L
                while (isActive && !end.isCompleted) {
                    val count = mic.read(buffer,used,minOf(800,buffer.size-used))
                    check(count > 0)
                    var peak = 0
                    for (i in used until used+count) peak = maxOf(peak,abs(buffer[i].toInt()))
                    used += count
                    total += count
                    quiet = if (peak < 800) quiet+count else 0
                    ensureActive()
                    status.update { it.copy(phase = Phase.Listening, seconds = (total/16000).toInt(),
                        level = (peak/8500f).coerceIn(0f,1f)) }
                    // Split on a pause when possible and cap every segment at 30 seconds.
                    if (used == buffer.size || (used >= 12*16000 && quiet >= 7200)) {
                        check(audio.trySend(buffer.copyOf(used)).isSuccess)
                        used = 0
                        quiet = 0
                    }
                }
                ensureActive()
                if (used > 0) check(audio.trySend(buffer.copyOf(used)).isSuccess)
                status.update { it.copy(phase = Phase.Transcribing) }
            } finally {
                mic.release()
                audio.close()
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    if (end === stop) app.stopService(Intent(app, CaptureService::class.java))
                }
            }
        }
        val parts = mutableListOf<Transcript>()
        for (chunk in audio) {
            try {
                val part = if (cfg.recognizer in speechCloud) cloud.speech(cfg,chunk) else app.models.recognize(cfg,chunk)
                if (part.text.isNotBlank()) parts += part
            } finally { chunk.fill(0) }
        }
        reader.join()
        Transcript(parts.joinToString(" ") { it.text },parts.map { it.language }.distinct().joinToString(" + "))
    }

    private suspend fun complete(cfg: Config, transcript: Transcript, seconds: Int, speech: String) {
        val raw = transcript.text
        val cleanup = withContext(Dispatchers.Default) { CleanupText(cfg, raw) }
        var used = RAW
        var reason = ""
        var output: String? = null
        val installed = app.models.installed.value
        val active = cfg.activeCleaner(installed)
        val local = active in cfg.localText
        val review = cleanup.review
        val reviewer = cfg.reviewModel(installed)
        if (review?.input != null && reviewer != null && reviewer in cfg.localText && !skip.isCompleted) {
            status.update { it.copy(phase = Phase.Polishing) }
            val answer = attempt(SPELLING_BUDGET_MS) { app.models.checkSpellings(reviewer, review) }
            cleanup.decide(answer)
        }
        if (local && !skip.isCompleted) {
            status.update { it.copy(phase = Phase.Polishing) }
            output = attempt(cleanupBudget(seconds)) {
                cleanup.checked(app.models.polish(cfg.cleaner, cfg.instructionsForCleanup(), cleanup.inputs(750)))
            }
            if (output != null) used = cfg.cleaner
        }
        val remote = cfg.cloudCleanup
        if (output == null && remote != null && !skip.isCompleted && app.prefs.value.allowed(remote)) {
            status.update { it.copy(phase = Phase.Cloud) }
            output = attempt(60_000L + seconds * 100L) {
                cloud.cleanupTranscript(cfg, remote, cleanup)
            }
            if (output != null) used = remote
        }
        currentCoroutineContext().ensureActive()
        if (active == DICTIONARY_ONLY && !skip.isCompleted) used = DICTIONARY_ONLY
        if (used == RAW && cfg.cleaner != RAW) reason = when {
            skip.isCompleted -> "Cleanup skipped"
            cleanup.changedContent -> "Kept the transcript because cleanup changed the wording"
            active == RAW -> "Download a text model for cleanup"
            remote != null -> "Cloud cleanup was unavailable or returned an invalid response."
            else -> "Cleanup unavailable"
        }
        val text = output ?: if (skip.isCompleted) raw else cleanup.transcript
        val result = Dictation(raw, text, cfg.mode, seconds, speechCloud[speech]?.id ?: speech,
            textCloud[used]?.id ?: used, transcript.language, reason)
        app.save(result)
        status.update { it.copy(phase = Phase.Finished, result = result) }
    }

    private suspend fun attempt(budget: Long, task: suspend () -> String?): String? = supervisorScope {
        val work = async(Dispatchers.Default) { task() }
        try {
            withTimeoutOrNull(budget) {
                select<String?> { skip.onAwait { null }; work.onAwait { it } }
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            null
        } finally { work.cancel() }
    }
}
