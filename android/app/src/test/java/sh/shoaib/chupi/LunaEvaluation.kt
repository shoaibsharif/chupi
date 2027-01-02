package sh.shoaib.chupi

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

// Test-only. Use the app's real adapter, request builder and privacy checks.
// One short row corresponds to one request. Never persist a response or key.
internal class LunaEvaluation(private val key: String, terminal: Interceptor? = null) {
    companion object {
        // Exercise the entire opt-in request and parser without contacting a provider.
        fun alwaysApprove() = LunaEvaluation("test", terminal = { chain ->
            val request = chain.request()
            val body = JSONObject(Buffer().also { request.body!!.writeTo(it) }.readUtf8())
            val input = body.getString("input")
            val answer = if (body.getString("instructions").contains(CLOUD_REVIEW_PROMPT)) {
                val segment = JSONObject(input)
                val votes = List(segment.getJSONArray("candidates").length()) { true }
                JSONObject().put("text", segment.getString("transcript")).put("decisions", JSONArray(votes)).toString()
            } else input
            val output = """{"status":"completed","output":[{"content":[{"type":"output_text","text":${JSONObject.quote(answer)}}]}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(output.toResponseBody()).build()
        })
    }

    private var usage: JSONObject? = null
    private val client = OkHttpClient.Builder().callTimeout(50, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .addInterceptor { chain ->
            chain.proceed(chain.request()).also { response ->
                if (response.isSuccessful) {
                    usage = JSONObject(response.peekBody(1_048_576).string()).optJSONObject("usage")
                }
            }
        }.apply { if (terminal != null) addInterceptor(terminal) }.build()

    fun measure(cfg: Config, row: JSONObject): String? {
        val selection = cfg.copy(text = "gpt-6-luna", cloudDictionary = true, keys = mapOf(OPEN to key))
        // Never seed a live decision with votes or proposals from a replay.
        val cleanup = CleanupText(selection, row.getString("raw"))
        val api = Providers(client) { selection }
        require(cleanup.inputs(3500).size == 1) { "Live evaluation requires a single nonempty chunk per row" }
        usage = null
        val start = System.nanoTime()
        val output = runBlocking { api.cleanupTranscript(selection, selection.cleaner, cleanup) }
        row.put("cleanupMs", (System.nanoTime() - start) / 1e6)
        row.remove("inputTokens")
        row.remove("outputTokens")
        usage?.let { row.put("inputTokens", it.opt("input_tokens")).put("outputTokens", it.opt("output_tokens")) }
        return output
    }
}
