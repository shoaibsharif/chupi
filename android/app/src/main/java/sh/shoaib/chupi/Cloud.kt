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
