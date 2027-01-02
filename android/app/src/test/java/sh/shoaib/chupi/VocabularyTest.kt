package sh.shoaib.chupi

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class VocabularyTest {
    private val cfg = Config(dictionary = "শোয়াইব\nFarzana\nGitHub\nNew York\nরহমান\nKubernetes")

    private fun approved(text: String) = CleanupText(cfg, text).apply {
        decide(requireNotNull(review).choices.joinToString(" ") { "YES" })
    }

    @Test fun protectsAnActionWhileCorrectingAName() {
        val action = "ডান দিকে সোয়াইপ করো"
        val raw = "আমার নাম সোয়াইপ। $action"
        val expected = "আমার নাম শোয়াইব। $action"
        val cleanup = CleanupText(cfg, raw)
        assertEquals(expected, cleanup.transcript)
        assertEquals("$expected।", cleanup.checked("$raw।"))
        assertNull(cleanup.checked("আমার নাম শোয়াইব। ডান দিকে শোয়াইব করো।"))
    }

    @Test fun acceptsOnlyRetrievedChangesAtTheOriginalPosition() {
        val cleanup = approved("Call Farjana at 6 then open git hub")
        assertEquals("Call Farzana at 6, then open GitHub.",
            cleanup.checked("Call Farzana at 6, then open GitHub."))
        assertNull(cleanup.checked("Call Farzana at 7, then open GitHub."))
        assertNull(cleanup.checked("Call GitHub at 6, then open Farzana."))
        assertNull(cleanup.checked("Call Farzana at 6, open GitHub."))
        assertNull(cleanup.checked("Call Farzana at 6, then open Kubernetes."))
    }

    @Test fun transliterationSuffixesAndJoinedWords() {
        assertEquals("রহমানকে বলো।", approved("Rahmanকে বলো").checked("রহমানকে বলো।"))
        assertEquals("Farzana এলো।", approved("ফারজানা এলো").checked("Farzana এলো।"))
        assertEquals("শোয়াইবের বই", CleanupText(cfg, "সোয়াইবের বই").transcript)
        assertEquals("New York", approved("Newyork").checked("New York"))
        assertEquals("Use Kubernetes.", approved("use kubernets").checked("Use Kubernetes."))
    }

    @Test fun clippedEndingsRequireANameCueAndModelAgreement() {
        val introduced = CleanupText(cfg, "আমার নাম সোজাই")
        assertEquals("আমার নাম সোজাই", introduced.transcript)
        assertNull(introduced.checked("আমার নাম শোয়াইব।"))
        introduced.decide("YES")
        assertEquals("আমার নাম শোয়াইব।", introduced.checked("আমার নাম শোয়াইব।"))
        val movement = CleanupText(cfg, "আমি সোজাই চলে যাব")
        assertTrue(movement.plan.candidates.isEmpty())
        assertNull(movement.checked("আমি শোয়াইব চলে যাব।"))
    }

    @Test fun separatesAutomaticAndContextDependentChoices() {
        val cleanup = CleanupText(cfg, "Call Farjana and Rahmanকে")
        assertEquals("Call Farjana and Rahmanকে", cleanup.transcript)
        assertEquals("Call Farjana and Rahmanকে.", cleanup.checked("Call Farjana and Rahmanকে."))
        val choices = JSONArray(cleanup.review!!.input!!)
        assertEquals("Farzana", choices.getJSONObject(0).getString("saved"))
        assertEquals("রহমানকে", choices.getJSONObject(1).getString("saved"))
        cleanup.decide("YES YES")
        assertEquals("Call Farzana and রহমানকে.", cleanup.checked("Call farzana and রহমানকে."))
        assertNull(cleanup.checked("Call Farzana and রহমান."))
    }

    @Test fun skipsUnrelatedWordsAndInflections() {
        val dictionary = Config(dictionary = "Android\nTypeScript\nOpenAI\nSabrina\nশাকিল")
        val raw = "Open it. Androids. Typescripted. সাবিনা সকাল"
        val cleanup = CleanupText(dictionary, raw)
        assertTrue(cleanup.plan.candidates.isEmpty())
        assertNull(cleanup.checked("OpenAI. Android. TypeScript. Sabrina শাকিল"))
    }

    @Test fun ambiguityIsIndependentOfDictionaryOrder() {
        for (dictionary in listOf("Kareem\nKarim", "Karim\nKareem")) {
            val cleanup = CleanupText(Config(dictionary = dictionary), "করিম এলো")
            assertTrue(cleanup.plan.candidates.isEmpty())
            assertNull(cleanup.checked("Karim এলো"))
            assertNull(cleanup.checked("Kareem এলো"))
        }
    }

    @Test fun splittingNeverCrossesPunctuationOrLineBreaks() {
        val raw = "git, hub. git\nhub"
        assertTrue(CleanupText(cfg, raw).plan.candidates.isEmpty())
        assertNull(CleanupText(cfg, raw).checked("GitHub GitHub"))
        assertEquals("শোয়াইব!", approved("শো আইব").checked("শোয়াইব!"))
        assertEquals("git hub", CleanupText(cfg, "git hub").transcript)
    }

    @Test fun reviewIsBoundedAndGrammarGetsOnlyTheSettledText() {
        val raw = "Call Farjana. Use kubernets. Plain text."
        val cleanup = approved(raw)
        assertEquals(listOf("Call Farzana.", "Use Kubernetes.", "Plain text."), cleanup.inputs(16))
        val many = approved("Call Farjana. ".repeat(30))
        assertEquals(3, JSONArray(many.review!!.input!!).length())
        assertEquals(3, Regex("Farzana").findAll(many.transcript).count())
        assertEquals(listOf("git", "hub"), CleanupText(cfg, "git hub").inputs(4))
    }

    @Test fun repeatedAndFillerWordsCanShiftApprovedSpans() {
        val cleanup = approved("um we we use git hub in newyork for 5.20")
        assertEquals("We use GitHub in New York for 5.20.",
            cleanup.checked("We use GitHub in New York for 5.20."))
        assertNull(cleanup.checked("We use GitHub in New York for 5 20."))
        assertNull(cleanup.checked("We use New York in GitHub for 5.20."))
        assertNull(cleanup.checked("We use GitHub in New York."))
    }

    @Test fun neverLosesNumbersOrChangesShortWords() {
        val raw = "বিষ আসা শোনা git2hub ০১৭ Farjana8"
        val cleanup = CleanupText(cfg.copy(dictionary = cfg.dictionary + "\nবিশ\nআশা\nসোনা"), raw)
        assertEquals(raw, cleanup.transcript)
        assertTrue(cleanup.plan.candidates.isEmpty())
        assertNull(cleanup.checked("বিষ আসা শোনা git2hub ০১৭ Farzana8"))
    }

    @Test fun exactAndTaughtSpellingsTakePrecedenceAndDoNotLeak() {
        val raw = "Send far jan to git hub"
        val learned = cfg.addSpelling("far jan", "Farzana")
        val cleanup = CleanupText(learned, raw)
        assertEquals(raw, cleanup.inputs(750, share = false).single())
        assertEquals("Send Farzana to git hub", cleanup.inputs(750).single())
        assertFalse(learned.instructionsForCleanup(false).contains("vocabulary_candidates"))
        assertFalse(learned.instructionsForCleanup().contains("Farzana"))
        for (bypass in listOf(learned.copy(text = RAW), learned.copy(mode = "Verbatim"))) {
            val skipped = CleanupText(bypass, raw)
            assertNull(skipped.checked("Send Farzana to GitHub"))
            assertEquals(raw, skipped.transcript)
            assertEquals(raw, skipped.inputs(750).single())
        }
    }
}
