package sh.shoaib.chupi

import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CloudModelTest {
    private val keys = mapOf(OPEN to "open-placeholder", ELEVEN to "scribe-placeholder", CLAUDE to "claude-placeholder")
    private var live = Config(keys = keys)
    private val requests = mutableListOf<Request>()
    private var speechText = "Ready"
    private var cleanupText = "Done."

    // Stop requests before the network so tests need neither credentials nor a provider account.
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        requests += request
        val body = when (request.url.encodedPath) {
            "/v1/responses" -> """{"status":"completed","output":[{"content":[{"type":"output_text","text":"$cleanupText"}]}]}"""
            "/v1/messages" -> """{"stop_reason":"end_turn","content":[{"type":"text","text":"Done."}]}"""
            "/v1/audio/transcriptions" -> """{"text":"$speechText","languages":[{"code":"bn"}]}"""
            else -> """{"text":"Ready","language_code":"bn"}"""
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(200).message("OK").body(body.toResponseBody()).build()
    }.build()
    private val api = Providers(client) { live }
    private fun RequestBody.content() = Buffer().also { writeTo(it) }.readUtf8()

    @Test fun whisperAndLunaUseDictionaryOnDevice() = runBlocking {
        live = live.copy(speech = "whisper-1", text = "gpt-6-luna", dictionary = "শোয়াইব\nPrivateTerm")
        speechText = "আমি সোয়াইব"
        cleanupText = "আমি সোয়াইব।"
        val raw = api.speech(live, shortArrayOf(1, 2)).text
        val proposal = api.cleanup(live.cleaner, live.instructionsForCleanup(), raw)
        assertEquals("আমি শোয়াইব।", CleanupText(live, raw).checked(proposal))
        assertEquals("আমি সোয়াইব", raw)
        assertEquals(raw, JSONObject(requests.last().body!!.content()).getString("input"))
        for (request in requests) {
            val payload = request.body!!.content()
            assertFalse(payload.contains("শোয়াইব"))
            assertFalse(payload.contains("PrivateTerm"))
        }
    }

    @Test fun oldDefaultsSurviveUpdates() {
        val cfg = Config.decode("""{"speech":"ElevenLabs","text":"OpenAI","fallback":"Anthropic",
            "modes":[{"name":"Work","prompt":"Edit","speech":"OpenAI","text":"Anthropic"}]}""")
        assertEquals("scribe_v2", speechCloud[cfg.recognizer]?.id)
        assertEquals("gpt-4.1-mini", textCloud[cfg.cleaner]?.id)
        val custom = cfg.copy(mode = "Work")
        assertEquals("gpt-4o-mini-transcribe", speechCloud[custom.recognizer]?.id)
        assertEquals("claude-haiku-4-5", textCloud[custom.cleaner]?.id)
        val old = Dictation.decode("""["a","A","Natural",1,"OpenAI","Anthropic","en"]""")
        assertTrue(old.cloud)
        assertEquals("OpenAI · GPT-4o mini Transcribe", speechCloud.label(old.speech))
    }

    @Test fun selectorsRespectKeysTaskAndOfflineMode() {
        val cfg = Config(keys = keys - CLAUDE)
        assertEquals(setOf(OPEN, ELEVEN), speechCloud.available(cfg).keys)
        assertEquals(setOf(OPEN), textCloud.available(cfg).keys)
        assertEquals(setOf(OPEN, CLAUDE), textCloud.available(live).keys)
        assertTrue(speechCloud.available(Config()).isEmpty())
        assertTrue(textCloud.available(live.copy(offline = true)).isEmpty())
        assertTrue(speechCloud.available(live.copy(offline = true)).isEmpty())
        for (catalog in listOf(speechCloud, textCloud)) {
            for (model in catalog.models) {
                assertEquals(model, catalog[model.id])
                assertTrue(live.allowed(model.id))
                assertFalse(live.withoutKey(model.provider).allowed(model.id))
                assertFalse(live.copy(offline = true).allowed(model.id))
            }
        }
    }

    @Test fun perModeSelectionFallbackAndKeyRemoval() {
        val mode = Mode("Work", "Edit", "gpt-transcribe", "claude-sonnet-4-6")
        val cfg = live.copy(speech = "scribe_v3", text = SMALL, fallback = "gpt-5.4-mini", modes = listOf(mode))
        val restored = Config.decode(cfg.encode())
        assertEquals(cfg, restored)
        assertEquals("gpt-5.4-mini", restored.cloudBackup)
        assertNull(restored.copy(offline = true).cloudBackup)
        assertNull(restored.copy(mode = "Verbatim").cloudBackup)
        val work = restored.copy(mode = "Work")
        assertEquals("gpt-transcribe", work.recognizer)
        assertEquals("claude-sonnet-4-6", work.cleaner)
        assertNull(work.cloudBackup)
        val removed = work.withoutKey(OPEN)
        assertEquals("", removed.fallback)
        assertEquals(DEFAULT, removed.current.speech)
        assertEquals("scribe_v3", removed.recognizer)
        assertEquals(work.cleaner, removed.cleaner)
        assertEquals(TINY, removed.withoutKey(ELEVEN).speech)
        assertEquals(RAW, cfg.copy(text = "gpt-5.4-mini").withoutKey(OPEN).text)
        assertEquals(TINY, cfg.copy(speech = OPEN).withoutKey(OPEN).speech)
        val entry = Dictation("a","A","Work",1,work.recognizer,work.cleaner,"en")
        assertTrue(entry.cloud)
        assertEquals(entry, Dictation.decode(entry.encode()))
    }

    @Test fun sendsSelectedSpeechIdAndOnlyTheMatchingProviderKey() = runBlocking {
        for (model in speechCloud.models) {
            val cfg = live.copy(speech = model.id, language = "bn")
            val transcript = api.speech(cfg, shortArrayOf(1, 2))
            val req = requests.last()
            val form = (req.body as MultipartBody).parts.filter { !it.headers!!["Content-Disposition"]!!.contains("filename=") }
                .associate { it.headers!!["Content-Disposition"]!!.substringAfter("name=\"").substringBefore('"') to it.body.content() }
            assertEquals(Transcript("Ready","bn"),transcript)
            if (model.provider == OPEN) {
                assertEquals("https://api.openai.com/v1/audio/transcriptions", req.url.toString())
                assertEquals("Bearer open-placeholder", req.header("Authorization"))
                assertNull(req.header("xi-api-key"))
                val field = if (model.id == "gpt-transcribe") "languages[]" else "language"
                assertEquals(mapOf("model" to model.id, field to "bn"), form)
            } else {
                assertEquals("https://api.elevenlabs.io/v1/speech-to-text", req.url.toString())
                assertEquals("scribe-placeholder", req.header("xi-api-key"))
                assertNull(req.header("Authorization"))
                assertEquals(mapOf("model_id" to model.id, "language_code" to "bn"), form)
            }
        }
    }

    @Test fun sendsSelectedCleanupIdToResponsesOrMessages() = runBlocking {
        for (model in textCloud.models) {
            val result = api.cleanup(model.id, "Edit", "done")
            assertEquals("Done.", result)
            val req = requests.last()
            val payload = JSONObject(req.body!!.content())
            assertEquals(model.id, payload.getString("model"))
            if (model.provider == OPEN) {
                assertEquals("https://api.openai.com/v1/responses",req.url.toString())
                assertEquals("Bearer open-placeholder", req.header("Authorization"))
                assertFalse(payload.getBoolean("store"))
                assertEquals("done", payload.getString("input"))
            } else {
                assertEquals("https://api.anthropic.com/v1/messages", req.url.toString())
                assertEquals("claude-placeholder", req.header("x-api-key"))
                assertNull(req.header("Authorization"))
                assertEquals("Edit", payload.getString("system"))
            }
        }
    }

    @Test fun rejectsCrossTaskModelsAndRechecksLivePermissions() = runBlocking {
        assertTrue(runCatching { api.cleanup("scribe_v3", "Edit", "a") }.isFailure)
        assertTrue(runCatching { api.speech(live.copy(speech = "gpt-5.4-mini"), shortArrayOf()) }.isFailure)
        val recording = live.copy(speech = "scribe_v3")
        live = live.withoutKey(ELEVEN)
        assertTrue(runCatching { api.speech(recording, shortArrayOf()) }.isFailure)
        live = live.copy(offline = true)
        assertTrue(runCatching { api.cleanup("gpt-5.4-mini","Edit","a") }.isFailure)
        assertTrue(requests.isEmpty())
    }
}
