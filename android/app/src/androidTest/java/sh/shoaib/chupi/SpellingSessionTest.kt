package sh.shoaib.chupi

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpellingSessionTest {
    @Test fun reprocessWithoutWritingModel() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.chupi
        withTimeout(15_000) { app.ready.first { it } }
        val original = app.prefs.value
        assumeTrue("Use a clean test install", original == Config() && app.models.installed.value.isEmpty())
        val requests = mutableListOf<String>()
        var answer = ""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += JSONObject(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).getString("input")
            val body = """{"status":"completed","output":[{"content":[{"type":"output_text","text":${JSONObject.quote(answer)}}]}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val session = Session(app, Providers(client) { app.prefs.value })
        val cfg = Config(days = 0, text = "gpt-6-luna", cloudDictionary = true,
            dictionary = "শোয়াইব", keys = mapOf(OPEN to "test"))
        val raw = "আমার নাম সোজাই। ডান দিকে সোয়াইপ করো"
        suspend fun reprocess(settings: Config, transcript: String = raw): Dictation {
            val old = Dictation(transcript, transcript, "Natural", 3, "whisper-1", RAW, "bn")
            withContext(Dispatchers.Main) {
                app.prefs.value = settings
                session.redo(old, settings.mode)
            }
            return withTimeout(10_000) { session.status.first { !it.busy }.result!! }
        }
        try {
            answer = """{"decisions":[true],"text":"$raw।"}"""
            val corrected = reprocess(cfg)
            assertEquals("আমার নাম শোয়াইব। ডান দিকে সোয়াইপ করো।", corrected.text)
            assertEquals(raw, corrected.raw)
            assertEquals(cfg.cleaner, corrected.cleanup)
            assertEquals(1, JSONObject(requests.single()).getJSONArray("candidates").length())
            answer = "$raw।"
            assertEquals(answer, reprocess(cfg.copy(cloudDictionary = false)).text)
            assertEquals(raw, requests.last())
            answer = """{"decisions":[true,false],"text":"$raw।"}"""
            assertEquals(raw, reprocess(cfg).text)
            val only = reprocess(cfg.copy(text = DICTIONARY_ONLY), "আমার নাম সোয়াইপ")
            assertEquals("আমার নাম শোয়াইব", only.text)
            assertEquals(DICTIONARY_ONLY, only.cleanup)
            assertEquals("", only.reason)
            assertEquals("আমার নাম সোয়াইপ", reprocess(cfg.copy(mode = "Verbatim"), "আমার নাম সোয়াইপ").text)
            assertEquals(3, requests.size)
            assertTrue(app.models.installed.value.isEmpty())
        } finally {
            app.prefs.value = original
        }
    }
}
