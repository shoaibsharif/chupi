package sh.shoaib.chupi

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.text.Normalizer
import kotlin.math.ceil

// The default corpus is synthetic. A private replay can supply actual raw speech,
// recorded cleanup responses, usage and elapsed times without contacting a model.
class VocabularyEvaluationTest {
    private fun words(text: String) = wordPattern.findAll(Normalizer.normalize(text, Normalizer.Form.NFC))
        .map { it.value }.toList()

    private fun edits(reference: List<String>, result: List<String>): Int {
        val costs = IntArray(result.size + 1) { it }
        for ((i, word) in reference.withIndex()) {
            var diagonal = costs[0]
            costs[0] = i + 1
            for ((j, other) in result.withIndex()) {
                val previous = costs[j + 1]
                costs[j + 1] = if (word.equals(other, ignoreCase = true)) diagonal
                    else 1 + minOf(diagonal, costs[j], previous)
                diagonal = previous
            }
        }
        return costs.last()
    }

    private fun contains(text: String, term: String): Boolean {
        val target = words(term)
        return words(text).windowed(target.size).any { it == target }
    }

    private inner class Metrics {
        var hits = 0
        var targets = 0
        var controls = 0
        var changes = 0
        var errors = 0
        var count = 0
        fun record(row: JSONObject, output: String, source: String = row.getString("raw")) {
            val expected = words(row.getString("expected"))
            val distance = edits(expected, words(output))
            count += expected.size
            errors += distance
            if (row.has("term")) {
                val term = row.getString("term")
                require(contains(row.getString("expected"), term))
                targets++
                if (contains(output, term)) hits++
            } else {
                val original = words(source)
                controls++
                if (edits(original, words(output)) > 0) changes++
            }
        }
        fun json() = JSONObject().put("termHits", hits).put("targets", targets)
            .put("changedControls", changes).put("controls", controls).put("wordErrors", errors)
            .put("referenceWords", count).put("wer", if (count == 0) JSONObject.NULL else errors.toDouble() / count)
    }

    private fun expand(data: JSONObject): List<JSONObject> = buildList {
        val groups = data.optJSONArray("groups") ?: JSONArray()
        repeat(groups.length()) { i ->
            val group = groups.getJSONObject(i)
            val frames = group.getJSONArray("frames")
            val pairs = group.optJSONArray("pairs") ?: JSONArray()
            val controls = group.optJSONArray("controls") ?: JSONArray()
            repeat(frames.length()) { j ->
                fun example(raw: String, expected: String) = JSONObject().put("group", group.getString("group"))
                    .put("raw", frames.getString(j).replace("@", raw))
                    .put("expected", frames.getString(j).replace("@", expected))
                repeat(pairs.length()) { k ->
                    val pair = pairs.getJSONArray(k)
                    add(example(pair.getString(0), pair.getString(1)).put("term", pair.getString(1)))
                }
                repeat(controls.length()) { k ->
                    val text = controls.getString(k)
                    add(example(text, text))
                }
            }
        }
        val examples = data.getJSONArray("examples")
        repeat(examples.length()) { add(examples.getJSONObject(it)) }
    }

    private fun distribution(values: List<Double>): Any {
        if (values.isEmpty()) return JSONObject.NULL
        val sorted = values.sorted()
        fun percentile(p: Double) = sorted[ceil(p * values.size).toInt() - 1]
        return JSONObject().put("samples", values.size).put("p50", percentile(.50)).put("p95", percentile(.95))
    }

    // Export only the public synthetic fixtures. Keep expected answers out of the prompt.
    @Test fun exportLocalInputs() {
        val target = System.getenv("CHUPI_LOCAL_INPUTS")
        val data = JSONObject(requireNotNull(javaClass.getResource("/local-cleanup.json")).readText())
        val cfg = Config(dictionary = data.getString("dictionary"))
        val cases = JSONArray()
        for (row in expand(data)) {
            val cleanup = CleanupText(cfg, row.getString("raw"))
            val optional = cleanup.review!!.choices
            require(optional.size <= 1)
            val entry = JSONObject().put("input", cleanup.inputs(750).single())
                .put("automatic", cleanup.transcript)
            optional.singleOrNull()?.let { candidate ->
                cleanup.decide("YES")
                entry.put("reviewInput", cleanup.review.input)
                    .put("alternative", cleanup.transcript).put("recognized", candidate.recognized)
                    .put("preferred", candidate.preferred)
            }
            cases.put(entry)
        }
        assertEquals(32, cases.length())
        if (target != null) File(target).writeText(JSONObject().put("system", cfg.instructionsForCleanup())
            .put("reviewPrompt", REVIEW_PROMPT).put("cases", cases).toString())
    }

    @Test fun evaluate() {
        val file = System.getenv("CHUPI_EVAL_FILE")
        val data = JSONObject(if (file != null) File(file).readText() else
            requireNotNull(javaClass.getResource("/vocabulary.json")).readText())
        val limit = System.getenv("CHUPI_EVAL_LUNA_LIMIT")?.toInt()
        val luna = limit?.let {
            require(file != null && it in 1..50)
            LunaEvaluation(requireNotNull(System.getenv("OPENAI_API_KEY")).also { key -> require(key.isNotBlank()) })
        }
        val rows = expand(data).take(limit ?: Int.MAX_VALUE)
        require(rows.isNotEmpty())
        val baseline = Metrics()
        val raw = Metrics()
        val local = Metrics()
        val replay = Metrics()
        val unconditional = Metrics()
        val simulated = if (file == null) LunaEvaluation.alwaysApprove() else null
        val simulatedMetrics = Metrics()
        val replayBaseline = Metrics()
        val replaySlices = mutableMapOf<String, Metrics>()
        val slices = mutableMapOf<String, Metrics>()
        val elapsed = mutableListOf<Double>()
        val cleanupMs = mutableListOf<Double>()
        val missed = mutableListOf<Int>()
        val changes = mutableListOf<Int>()
        var rejected = 0
        val suggestedControls = mutableListOf<Int>()
        var eligible = 0
        var usageSamples = 0
        var inputTokens = 0L
        var outputTokens = 0L
        for ((i, row) in rows.withIndex()) {
            val cfg = Config(dictionary = row.optString("dictionary", data.optString("dictionary")),
                heardAs = Config.decode(row.toString()).heardAs)
            val text = row.getString("raw")
            val start = System.nanoTime()
            val cleanup = CleanupText(cfg, text)
            val choices = cleanup.review!!.choices
            elapsed += (System.nanoTime() - start) / 1e6
            if (row.has("baseline")) baseline.record(row, row.getString("baseline"), row.getString("baseline"))
            if (row.has("deviceResult")) assertEquals("Device and JVM differ on row $i",
                row.getString("deviceResult"), cleanup.transcript)
            raw.record(row, text)
            val before = local.changes
            local.record(row, cleanup.transcript)
            if (local.changes > before) changes += i + 1
            for (key in listOf("group", "speaker", "accent")) {
                if (row.has(key)) slices.getOrPut("$key/${row.getString(key)}") { Metrics() }
                    .record(row, cleanup.transcript)
            }
            if (row.has("term") && !contains(cleanup.transcript, row.getString("term"))) {
                eligible++
                if (choices.none { words(it.preferred) == words(row.getString("term")) }) missed += i + 1
            }
            if (!row.has("term") && choices.isNotEmpty()) suggestedControls += i + 1
            val automatic = cleanup.transcript
            // Stress test the gate independently of any model agreeing or abstaining.
            cleanup.decide(choices.joinToString(" ") { "YES" })
            unconditional.record(row, cleanup.transcript)
            if (simulated != null) {
                val result = simulated.measure(cfg, JSONObject().put("raw", text))
                assertEquals("Cloud and local decisions differ on row ${i + 1}", cleanup.transcript, result)
                simulatedMetrics.record(row, requireNotNull(result))
            }
            if (luna != null || row.has("proposal")) {
                val checked = if (luna != null) luna.measure(cfg, row) else {
                    cleanup.decide(row.optString("review"))
                    cleanup.checked(row.getString("proposal"))
                }
                if (checked == null) rejected++
                val output = checked ?: if (luna != null) automatic else cleanup.transcript
                replayBaseline.record(row, automatic)
                replay.record(row, output)
                if (row.has("group")) replaySlices.getOrPut(row.getString("group")) { Metrics() }.record(row, output)
                if (row.has("cleanupMs")) cleanupMs += row.getDouble("cleanupMs")
                if (row.has("inputTokens") && row.has("outputTokens")) {
                    inputTokens += row.getLong("inputTokens")
                    outputTokens += row.getLong("outputTokens")
                    usageSamples++
                }
            }
        }
        val report = JSONObject().put("corpus", if (file == null) "synthetic" else "external")
            .put("cleanupSource", if (luna != null) "gpt-6-luna" else if (replay.count == 0) "none" else "fixtures")
            .put("suggestedControlRows", JSONArray(suggestedControls))
            .put("unhintedSpeech", if (baseline.count > 0) baseline.json() else JSONObject.NULL)
            .put("cases", rows.size).put("raw", raw.json()).put("automatic", local.json())
            .put("alwaysYes", unconditional.json())
            .put("simulatedCloudAlwaysYes", if (simulated != null) simulatedMetrics.json() else JSONObject.NULL)
            .put("candidateHits", eligible - missed.size).put("candidateTargets", eligible)
            .put("missedCandidateRows", JSONArray(missed)).put("changedControlRows", JSONArray(changes))
            .put("automaticSlices", JSONObject(slices.mapValues { it.value.json() }))
            .put("replaySlices", JSONObject(replaySlices.mapValues { it.value.json() }))
            .put("replayBaseline", replayBaseline.json()).put("replay", replay.json()).put("rejected", rejected)
            .put("jvmPreparationMs", distribution(elapsed)).put("recordedCleanupMs", distribution(cleanupMs))
            .put("recordedTokens", if (usageSamples == 0) JSONObject.NULL else JSONObject().put("samples", usageSamples)
                .put("input", inputTokens).put("output", outputTokens))
        val target = File("build/reports/" + when {
            luna != null -> "vocabulary-luna.json"
            file != null -> "vocabulary-replay.json"
            else -> "vocabulary.json"
        })
        target.parentFile?.mkdirs()
        target.writeText(report.toString(2) + "\n")
        if (file == null) {
            assertTrue(rows.size >= 300)
            assertEquals("Unintended automatic edits on rows $changes", 0, local.changes)
            assertEquals(0, replay.changes)
            assertTrue(local.errors < raw.errors)
            assertEquals("Always-YES edits on controls $suggestedControls", 0, unconditional.changes)
            assertTrue("Automatic corrections regressed", local.hits >= 100)
            assertTrue("Missed candidates on rows $missed", eligible >= 150 && missed.size * 10 <= eligible)
            assertTrue(replay.hits > replayBaseline.hits)
        }
    }

    @Test fun metricsCountSubstitutionsInsertionsDeletionsAndWholeTerms() {
        assertEquals(3, edits(words("a b c d e"), words("a X c e f")))
        assertEquals(0, edits(words("শোয়াইব, GitHub"), words("শোয়াইব github.")))
        assertTrue(contains("in New York.", "New York"))
        assertFalse(contains("in New Yorkshire.", "New York"))
        assertFalse(contains("github", "GitHub"))
    }
}
