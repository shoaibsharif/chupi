package sh.shoaib.chupi

import org.junit.Assert.*
import org.junit.Test

class DictionaryTest {
    @Test fun reportedSpellings() {
        val cfg = Config.decode("""{"dictionary":"শোয়াইব","speech":"whisper-1","text":"gpt-6-luna"}""")
        val heard = listOf("সোয়াইপ", "শোয়াইভ", "সোয়াইব", "শোয়াইব")
        val expected = List(heard.size) { "আমি শোয়াইব।" }
        assertEquals(expected, heard.map { CleanupText(cfg, "আমি $it").checked("আমি $it।") })
        assertEquals(expected, heard.map { CleanupText(cfg, "আমি $it").checked("আমি শোয়াইভ।") })
        assertEquals(expected, heard.map { CleanupText(cfg, "আমি শোয়াইব").checked("আমি $it।") })
    }

    @Test fun existingWordsSurviveAndMishearingsCanBeTaughtAndForgotten() {
        val original = Config.decode("""{"dictionary":"  শোয়াইব\r\n\nChupi  "}""")
        assertFalse(original.cloudDictionary)
        assertEquals(listOf("শোয়াইব", "Chupi"), original.dictionaryWords)
        assertEquals("শোয়াইব\nChupi", original.speechHints())
        val cfg = original.addSpelling("  TinyASR  ").addSpelling("শো আইব", "শোয়াইব")
            .addSpelling("tiny a s r", "TinyASR").copy(cloudDictionary = true)
        assertEquals(cfg, Config.decode(cfg.encode()))
        assertEquals("TinyASR\nশোয়াইব\nChupi", cfg.speechHints())
        assertEquals("শোয়াইব, TinyASR!", PersonalDictionary(cfg).applyTo("শো আইব, tiny A S R!"))
        val withoutAlias = cfg.deleteSpelling("শো আইব")
        assertEquals(cfg.dictionaryWords, withoutAlias.dictionaryWords)
        assertEquals("শো আইব", PersonalDictionary(withoutAlias).applyTo("শো আইব"))
        val withoutWord = cfg.deleteSpelling("TinyASR")
        assertEquals(original.dictionaryWords, withoutWord.dictionaryWords)
        assertEquals(mapOf("শো আইব" to "শোয়াইব"), withoutWord.heardAs)
    }

    @Test fun rejectsConflictsAndUnsafeEdits() {
        val cfg = Config(dictionary = "শোয়াইব\nChupi").addSpelling("শো আইব", "শোয়াইব")
        for (value in listOf(" ", "শোয়াইব", "ChUpi", "শো  আইব", "a\nb", "a".repeat(121))) {
            assertEquals(cfg, cfg.addSpelling(value))
        }
        assertEquals(cfg, cfg.addSpelling("শো আইব", "Chupi"))
        assertEquals(cfg, cfg.addSpelling("১২", "Chupi"))
        assertEquals(cfg, cfg.addSpelling("word", "missing"))
        assertEquals(cfg, cfg.addSpelling("item5", "Chupi"))
        assertNotNull(Config(dictionary = "x".repeat(2999)).dictionaryError("a"))
    }

    @Test fun replayDictionaryExamples() {
        val fixture = requireNotNull(javaClass.getResource("/dictionary-cases.json")).readText()
        val examples = org.json.JSONArray(fixture)
        repeat(examples.length()) { i ->
            val row = examples.getJSONObject(i)
            val cfg = Config.decode(row.toString())
            val cleanup = CleanupText(cfg, row.getString("raw"))
            val proposal = if (row.has("proposal")) row.getString("proposal") else null
            val output = cleanup.checked(proposal)
            assertEquals("case $i guard", row.optBoolean("rejected"), cleanup.changedContent)
            assertEquals("case $i", row.getString("expected"), output ?: cleanup.transcript)
        }
    }
}
