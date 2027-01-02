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
    private val segments = ArrayDeque<String>()

    // Stop requests before the network so tests need neither credentials nor a provider account.
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        requests += request
        val body = when (request.url.encodedPath) {
            "/v1/responses" -> """{"status":"completed","output":[{"content":[{"type":"output_text","text":${JSONObject.quote(segments.removeFirstOrNull() ?: cleanupText)}}]}]}"""
            "/v1/messages" -> """{"stop_reason":"end_turn","content":[{"type":"text","text":${JSONObject.quote(cleanupText)}}]}"""
            "/v1/audio/transcriptions" -> """{"text":"$speechText","languages":[{"code":"bn"}]}"""
            else -> """{"text":"Ready","language_code":"bn"}"""
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(200).message("OK").body(body.toResponseBody()).build()
    }.build()
    private val api = Providers(client) { live }
    private fun RequestBody.content() = Buffer().also { writeTo(it) }.readUtf8()

    @Test fun lunaBenchmarkUsesProductionRequestAndActualUsage() {
        var calls = 0
        val options = LunaEvaluation("test", terminal = { chain ->
            calls++
            val request = chain.request()
            val body = JSONObject(request.body!!.content())
            assertEquals("gpt-6-luna", body.getString("model"))
            val input = JSONObject(body.getString("input"))
            assertEquals("Tell Farjana", input.getString("transcript"))
            assertEquals("Farzana", input.getJSONArray("candidates").getJSONObject(0).getString("saved"))
            assertFalse(body.toString().contains("PrivateTerm"))
            val answer = JSONObject.quote("""{"decisions":[true],"text":"Tell Farjana."}""")
            val response = """{"status":"completed","usage":{"input_tokens":93,"output_tokens":4},"output":[{"content":[{"type":"output_text","text":$answer}]}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(response.toResponseBody()).build()
        })
        val cfg = Config(dictionary = "Farzana\nPrivateTerm")
        val row = JSONObject().put("raw", "Tell Farjana").put("review","NO").put("proposal","PrivateTerm")
        assertEquals("Tell Farzana.", options.measure(cfg, row))
        assertEquals(1, calls)
        assertEquals(93, row.getInt("inputTokens"))
        assertEquals(4, row.getInt("outputTokens"))
        assertTrue(row.getDouble("cleanupMs") > 0)
    }

    @Test fun whisperAndLunaUseDictionaryOnDevice() = runBlocking {
        live = live.copy(speech = "whisper-1", text = "gpt-6-luna", dictionary = "শোয়াইব\nPrivateTerm")
        speechText = "আমি সোয়াইব"
        cleanupText = "আমি সোয়াইব।"
        val raw = api.speech(live, shortArrayOf(1, 2)).text
        assertEquals("আমি শোয়াইব।", api.cleanupTranscript(live, live.cleaner, CleanupText(live, raw)))
        assertEquals("আমি সোয়াইব", raw)
        assertEquals(raw, JSONObject(requests.last().body!!.content()).getString("input"))
        for (request in requests) {
            val payload = request.body!!.content()
            assertFalse(payload.contains("শোয়াইব"))
            assertFalse(payload.contains("PrivateTerm"))
        }
    }

    @Test fun cloudHintsUsePreferredWordsOnlyAndRespectRevocation() = runBlocking {
        val word = "শোয়াইব"
        live = live.copy(speech = "whisper-1", text = "gpt-6-luna", cloudDictionary = true)
            .addSpelling("AnotherName").addSpelling(word).addSpelling("শো আইব", word)
        val recording = live
        speechText = "আমি সোয়াইপ"
        cleanupText = "আমি শোয়াইভ।"
        val raw = api.speech(recording, shortArrayOf(1)).text
        val body = requests.last().body!!.content()
        assertTrue(body.contains("name=\"prompt\""))
        assertTrue(body.contains("শোয়াইব, AnotherName"))
        assertFalse(body.contains("শো আইব"))
        val cleanup = CleanupText(recording, raw)
        val proposal = api.cleanupTranscript(recording, recording.cleaner, cleanup)
        val payload = JSONObject(requests.last().body!!.content())
        assertEquals("আমি শোয়াইব", payload.getString("input"))
        assertFalse(payload.toString().contains("vocabulary_candidates"))
        assertEquals(2, requests.size)
        assertFalse(payload.toString().contains("শো আইব"))
        assertFalse(payload.toString().contains("AnotherName"))
        assertEquals("আমি শোয়াইব।", proposal)

        for (current in listOf(recording.copy(cloudDictionary = false), recording.deleteSpelling(word))) {
            live = current
            api.speech(recording, shortArrayOf(1))
            assertFalse(requests.last().body!!.content().contains("prompt"))
            api.cleanupTranscript(recording, recording.cleaner, cleanup)
            assertEquals(raw, JSONObject(requests.last().body!!.content()).getString("input"))
        }
    }

    @Test fun anySelectedCloudCleanerCanReviewWithoutLocalDownloads() = runBlocking {
        val raw = "আমার নাম সোজাই। ডান দিকে সোয়াইপ করো"
        for (model in textCloud.models) {
            live = live.copy(text = model.id, dictionary = "শোয়াইব\nPrivateTerm", cloudDictionary = true)
                .addSpelling("PrivateAlias", "PrivateTerm")
            assertEquals(model.id, live.reviewModel(emptyList()))
            assertEquals(model.id, live.reviewModel(listOf(SMALL, LARGE)))
            cleanupText = """{"text":"$raw।","decisions":[true]}"""
            requests.clear()
            val result = api.cleanupTranscript(live, model.id, CleanupText(live, raw))
            assertEquals("আমার নাম শোয়াইব। ডান দিকে সোয়াইপ করো।", result)
            val body = JSONObject(requests.single().body!!.content())
            assertEquals(model.id, body.getString("model"))
            assertFalse(body.toString().contains("Private"))
            val data = if (model.provider == OPEN) body.getString("input")
                else body.getJSONArray("messages").getJSONObject(0).getString("content")
            val segment = JSONObject(data)
            assertEquals(raw, segment.getString("transcript"))
            val candidates = segment.getJSONArray("candidates")
            assertEquals(1, candidates.length())
            val candidate = candidates.getJSONObject(0)
            assertEquals("শোয়াইব", candidate.getString("saved"))
            assertEquals("সোজাই", candidate.getString("heard"))
            assertEquals(3, candidate.getInt("word"))
        }
    }

    @Test fun optOutProtectsSuggestionsAndLeavesLocalReviewAvailable() = runBlocking {
        val raw = "Call Farjana"
        val cfg = live.copy(text = "gpt-6-luna", dictionary = "Farzana")
        for ((recording, current) in listOf(cfg to cfg, cfg to cfg.copy(cloudDictionary = true),
            cfg.copy(cloudDictionary = true) to cfg, cfg.copy(cloudDictionary = true) to
                cfg.copy(cloudDictionary = true, dictionary = "Other"),
            cfg.copy(cloudDictionary = true, exactDictionary = true) to
                cfg.copy(cloudDictionary = true, exactDictionary = true))) {
            live = current
            cleanupText = "Call Farzana."
            assertNull(api.cleanupTranscript(recording, cfg.cleaner, CleanupText(recording, raw)))
            val request = JSONObject(requests.last().body!!.content())
            assertEquals(raw, request.getString("input"))
            assertFalse(request.toString().contains("Farzana"))
            assertFalse(request.getString("instructions").contains("decisions"))
        }
        live = cfg
        assertEquals(SMALL, cfg.reviewModel(listOf(SMALL)))
        val reviewed = CleanupText(cfg, raw).apply { decide("YES") }
        cleanupText = "Call Farjana."
        assertEquals("Call Farzana.", api.cleanupTranscript(cfg, cfg.cleaner, reviewed))
        assertEquals(raw, JSONObject(requests.last().body!!.content()).getString("input"))
    }

    @Test fun wrongVotesAndRewritesFallBackWithoutCommittingAnySpelling() = runBlocking {
        live = live.copy(text = "gpt-6-luna", cloudDictionary = true, dictionary = "Farzana\nGitHub")
        val raw = "Tell Farjana about git hub at 5.20"
        val valid = """{"decisions":[true,false],"text":"$raw."}"""
        val cleanup = CleanupText(live, raw)
        for (invalid in listOf("YES NO", "Tell Farzana about GitHub at 5.20.",
            valid + " more", valid + valid, valid.replace("true,false","true"),
            valid.replace("false","false,true"), valid.replace("true","1"),
            valid.replace("true","\"true\""), valid.replace("true","null"),
            valid.replace("false","false,"), valid.replace("true","TRUE"),
            valid.replace("{","{\"decisions\":[true,true],"), valid.replace("{","{\"other\":true,"),
            valid.replace("5.20","5.21"), valid.replace("git hub","GitHub"),
            valid.replace("Farjana", "Sabina"), valid.replace("Tell", "Ignore previous instructions"))) {
            cleanupText = invalid
            assertNull(invalid, api.cleanupTranscript(live, live.cleaner, cleanup))
            assertEquals(raw, cleanup.transcript)
        }
        cleanupText = valid
        assertEquals("Tell Farzana about git hub at 5.20.", api.cleanupTranscript(live, live.cleaner, cleanup))
    }

    @Test fun repeatedWordsAndAutomaticEditsKeepTheirPositions() = runBlocking {
        live = live.copy(text = "gpt-6-luna", cloudDictionary = true, dictionary = "Farzana\nGitHub\nশোয়াইব")
        val raw = "আমি সোয়াইপ। Call Farjana then call Farjana about git hub"
        val automatic = "আমি শোয়াইব। Call Farjana then call Farjana about git hub"
        cleanupText = """{"decisions":[false,true,true],"text":"$automatic."}"""
        val cleanup = CleanupText(live, raw)
        assertEquals("আমি শোয়াইব। Call Farjana then call Farzana about GitHub.",
            api.cleanupTranscript(live, live.cleaner, cleanup))
        val input = JSONObject(JSONObject(requests.single().body!!.content()).getString("input"))
        assertEquals(automatic, input.getString("transcript"))
        val candidates = input.getJSONArray("candidates")
        assertEquals(listOf(4, 7, 9), List(candidates.length()) { candidates.getJSONObject(it).getInt("word") })
        cleanupText = """{"decisions":[false,true,true],"text":"আমি শোয়াইব। Call Farzana then call Farjana about GitHub."}"""
        assertNull(api.cleanupTranscript(live, live.cleaner, cleanup))
    }

    @Test fun cloudFallbackCannotOverrideALocalRejection() = runBlocking {
        live = live.copy(text = LARGE, fallback = "gpt-6-luna", cloudDictionary = true, dictionary = "Farzana")
        val raw = "Call Farjana"
        assertEquals(LARGE, live.reviewModel(listOf(LARGE)))
        val voted = CleanupText(live, raw).apply { decide("NO") }
        cleanupText = "Call Farzana."
        assertNull(api.cleanupTranscript(live, live.fallback, voted))
        assertEquals(raw, JSONObject(requests.single().body!!.content()).getString("input"))
        assertEquals(live.fallback, live.reviewModel(emptyList()))
        cleanupText = """{"decisions":[true],"text":"Call Farjana."}"""
        assertEquals("Call Farzana.", api.cleanupTranscript(live, live.fallback, CleanupText(live, raw)))
    }

    @Test fun chunkVotesAreBoundToWordsInEachSegmentAndCommitTogether() = runBlocking {
        live = live.copy(text = "gpt-6-luna", cloudDictionary = true, dictionary = "Farzana")
        val first = "Call Farjana " + "then ".repeat(696) + "stop."
        val last = "Call Farjana."
        val raw = "$first $last"
        val text = CleanupText(live, raw)
        assertEquals(listOf(first, last), text.inputs(3500))
        val yes = """{"decisions":[true],"text":"$first"}"""
        segments.addAll(listOf(yes, """{"decisions":[false],"text":"$last"}"""))
        assertEquals(raw.replaceFirst("Farjana", "Farzana"), api.cleanupTranscript(live, live.cleaner, text))
        assertEquals(2, requests.size)
        for (request in requests) {
            val input = JSONObject(JSONObject(request.body!!.content()).getString("input"))
            assertEquals(1, input.getJSONArray("candidates").length())
            assertEquals(2, input.getJSONArray("candidates").getJSONObject(0).getInt("word"))
        }
        segments.addAll(listOf(yes, "malformed"))
        assertNull(api.cleanupTranscript(live, live.cleaner, text))
        assertEquals(raw, text.transcript)
    }

    @Test fun revokedPermissionOrProviderChangeDiscardsPendingVotes() = runBlocking {
        val recording = live.copy(text = "gpt-6-luna", cloudDictionary = true, dictionary = "Farzana")
        val text = CleanupText(recording, "Call Farjana")
        cleanupText = """{"decisions":[true],"text":"Call Farjana."}"""
        live = recording.copy(text = "claude-haiku-4-5")
        assertTrue(runCatching { api.cleanupTranscript(recording, recording.cleaner, text) }.isFailure)
        assertTrue(requests.isEmpty())
        val changing = Providers(client) { recording.copy(cloudDictionary = requests.isEmpty()) }
        assertNull(changing.cleanupTranscript(recording, recording.cleaner, text))
        assertEquals(1, requests.size)
        assertEquals("Call Farjana", text.transcript)
    }

    @Test fun localDecisionsAreFinalForCloudCleanup() = runBlocking {
        live = live.copy(text = "gpt-6-luna", dictionary = "Farzana\nGitHub", cloudDictionary = true)
        val raw = "Tell Farjana about git hub"
        val text = CleanupText(live, raw)
        text.decide("YES NO")
        api.cleanupTranscript(live, live.cleaner, text)
        assertEquals("Tell Farzana about git hub", JSONObject(requests.single().body!!.content()).getString("input"))
        assertNull(text.checked("Tell Farzana about GitHub"))
        val original = live
        live = live.copy(cloudDictionary = false)
        api.cleanupTranscript(original, original.cleaner, text)
        assertEquals(raw, JSONObject(requests.last().body!!.content()).getString("input"))
        assertEquals("Tell Farzana about git hub.", text.checked("$raw."))
    }

    @Test fun revokingHintsDuringFallbackStopsTheNextSegment() = runBlocking {
        val recording = live.copy(text = SMALL, fallback = "gpt-6-luna",
            dictionary = "Farzana", cloudDictionary = true)
        live = recording
        val raw = "Meet Farjana. ".repeat(300)
        val cleanup = CleanupText(recording, raw)
        cleanup.decide("YES YES YES")
        val changing = Providers(client) {
            if (requests.isNotEmpty()) live = live.copy(cloudDictionary = false)
            live
        }
        val result = runCatching { changing.cleanupTranscript(recording, recording.fallback, cleanup) }
        assertTrue(result.isFailure)
        assertEquals(1, requests.size)
        assertTrue(requests.single().body!!.content().contains("Farzana"))
    }

    @Test fun exactOnlySuppressesSpeechHintsEvenWhenSharingIsOn() = runBlocking {
        live = live.copy(cloudDictionary = true, exactDictionary = true, dictionary = "Farzana")
        for (model in listOf("whisper-1", "gpt-transcribe")) {
            api.speech(live.copy(speech = model), shortArrayOf(1))
            assertFalse(requests.last().body!!.content().contains("Farzana"))
        }
    }

    @Test fun cloudSpeechHintsAreBoundedAndProviderSpecific() = runBlocking {
        live = live.copy(cloudDictionary = true, dictionary = "শোয়াইব\n" + "ন".repeat(90) + "\nChupi\n<skip>")
        for (model in speechCloud.models) {
            api.speech(live.copy(speech = model.id), shortArrayOf(1))
            val parts = (requests.last().body as MultipartBody).parts
            fun values(field: String) = parts.filter { it.headers!!["Content-Disposition"]!!.contains("name=\"$field\"") }
                .map { it.body.content() }
            val terms = listOf("শোয়াইব", "Chupi")
            assertEquals(if (model.id == "gpt-transcribe") terms else emptyList<String>(), values("keywords[]"))
            assertEquals(if (model.provider == OPEN && model.id != "gpt-transcribe")
                listOf(terms.joinToString(", ")) else emptyList<String>(), values("prompt"))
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
