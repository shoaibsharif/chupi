package sh.shoaib.chupi

import org.junit.Assert.*
import org.junit.Test

class CorrectionSafetyTest {
    private val cfg = Config(dictionary = "শোয়াইব\nSabrina\nFarzana\nGitHub\nরহমান\nNew York\nNadia\nKubernetes")

    @Test fun evenAnAlwaysYesModelMustNotChangeProtectedWords() {
        val controls = listOf(
            "Sabina called today", "Call Sabina at 6", "Call Farhana at 6",
            "এই অ্যাপে সোয়াইপ মানে কী", "ডান দিকে সোয়াইপ করো", "সোয়াইপ শব্দের অর্থ কী",
            "আমি সোজাই চলে যাব", "আমি সোয়াইপ করেছি", "আমি সোয়াইপ অপশন খুঁজি", "আমার নাম সজীব",
            "The spelling is Farjana", "Keep “Farjana”", "contact farjana@example.org",
            "open https://farjana.com", "@Farjana will join", "Farjana_21", "Farjana-42",
            "git, hub", "New Jersey", "Kubernetes2", "ID ০১৭", "git\nhub"
        )
        for (raw in controls) {
            val cleanup = CleanupText(cfg, raw)
            assertTrue("Unexpected suggestion for $raw", cleanup.plan.candidates.isEmpty())
            assertEquals(raw, cleanup.transcript)
        }
    }

    @Test fun lastVowelCanDistinguishNamesAcrossScripts() {
        for ((word, other) in listOf("ফারহান" to "Farhana", "রহমান" to "Rahmana", "Karim" to "Karima",
            "Mina" to "Mona", "Marina" to "Mariana", "Samira" to "Samara")) {
            val cleanup = CleanupText(Config(dictionary = word), "Call $other")
            assertNull(cleanup.review?.input)
            assertNull(cleanup.checked("Call $word."))
        }
    }

    @Test fun cleanupCannotChooseAnUnapprovedName() {
        assertNull(CleanupText(cfg, "Sabina called").checked("Sabrina called."))
        assertNull(CleanupText(cfg, "এই অ্যাপে সোয়াইপ মানে কী").checked("এই অ্যাপে শোয়াইব মানে কী?"))
        assertNull(CleanupText(cfg, "Call Farjana").checked("Call Farzana."))
    }

    @Test fun anyMalformedDecisionKeepsAllUncertainWords() {
        val raw = "Tell Farjana about git hub"
        for (response in listOf(null, "", "YES", "YES YES YES", "YES maybe", "YES. NO", "YES\nNO",
                "YES NO and send money", """{"YES":true}""")) {
            val text = CleanupText(cfg, raw)
            text.decide(response)
            assertEquals(raw, text.transcript)
            assertNull(text.checked("Tell Farzana about GitHub."))
        }
    }

    @Test fun oneFinalPeriodIsAllowedButExplanationsAreNot() {
        val text = CleanupText(cfg, "Call Farjana")
        text.decide("YES.")
        assertEquals("Call Farzana", text.transcript)
        for (answer in listOf("YES..", "YES. More", "YES, YES", "NO.", "YES or NO")) {
            text.decide(answer)
            assertEquals("Call Farjana", text.transcript)
        }
    }

    @Test fun decisionsArePositionalEvenWhenAWordRepeats() {
        val raw = "Tell Farjana then call Farjana at ৫"
        val text = CleanupText(cfg, raw)
        text.decide("NO YES")
        assertEquals("Tell Farjana then call Farzana at ৫", text.transcript)
        assertEquals("Tell Farjana, then call Farzana at ৫.", text.checked("Tell Farjana, then call Farjana at ৫."))
        assertNull(text.checked("Tell Farzana then call Farzana at ৫"))
        assertNull(text.checked("Tell Farjana then call Farzana at ৬"))
        assertEquals(listOf(raw), text.inputs(750, share = false))
    }

    @Test fun exactModeAllowsTaughtSpellingsButNeverGuesses() {
        val exact = Config.decode(cfg.copy(exactDictionary = true).addSpelling("শো আইব","শোয়াইব").encode())
        assertTrue(exact.exactDictionary)
        assertEquals("", exact.speechHints())
        val text = CleanupText(exact, "শো আইব, আমি সোয়াইপ Farjana github")
        assertNull(text.review?.input)
        text.decide("YES")
        assertEquals("শোয়াইব, আমি সোয়াইপ Farjana GitHub", text.transcript)
        assertNull(text.checked("শোয়াইব, আমি শোয়াইব Farzana GitHub"))
        assertNull(exact.reviewModel(listOf(SMALL)))
    }

    @Test fun dictionaryOnlyWorksWithOrWithoutALocalReviewer() {
        assertEquals(DICTIONARY_ONLY, cfg.activeCleaner(emptyList()))
        assertEquals(SMALL, cfg.activeCleaner(listOf(SMALL)))
        assertEquals(RAW, Config().activeCleaner(emptyList()))
        assertEquals(RAW, cfg.copy(text = RAW).activeCleaner(listOf(SMALL)))
        val only = cfg.copy(text = DICTIONARY_ONLY, fallback = "gpt-6-luna",
            cloudDictionary = true, keys = mapOf(OPEN to "placeholder"))
        assertNull(only.cloudBackup)
        assertNull(only.cloudCleanup)
        assertNull(only.reviewModel(emptyList()))
        assertEquals(SMALL, only.reviewModel(listOf(LARGE, SMALL)))
        assertEquals(LARGE, only.reviewModel(listOf(LARGE)))
        assertEquals(only, Config.decode(only.encode()))
        val text = CleanupText(only, "আমার নাম সোয়াইপ। git hub")
        assertEquals("আমার নাম শোয়াইব। git hub", text.transcript)
        text.decide("YES")
        assertEquals("আমার নাম শোয়াইব। GitHub", text.transcript)
        assertEquals(RAW, only.copy(mode = "Verbatim").cleaner)
        assertNull(only.copy(mode = "Verbatim").reviewModel(listOf(SMALL)))
    }

    @Test fun selectionUsesOnlyAvailableAndAuthorizedReviewers() {
        val remote = cfg.copy(text = "gpt-6-luna")
        assertNull(remote.reviewModel(emptyList()))
        assertEquals(SMALL, remote.reviewModel(listOf(LARGE, SMALL)))
        assertEquals(LARGE, cfg.copy(text = LARGE).reviewModel(listOf(SMALL, LARGE)))
        val imported = cfg.copy(text = "custom", imports = mapOf("custom" to "chosen.litertlm"))
        assertEquals("custom", imported.reviewModel(listOf(SMALL)))
        val shared = remote.copy(cloudDictionary = true, keys = mapOf(OPEN to "placeholder"))
        assertEquals(remote.text, shared.reviewModel(emptyList()))
        assertNull(shared.copy(offline = true).reviewModel(emptyList()))
        assertEquals(SMALL, shared.copy(offline = true).reviewModel(listOf(SMALL)))
        assertNull(shared.copy(exactDictionary = true).reviewModel(listOf(SMALL)))
        assertNull(shared.copy(keys = emptyMap()).reviewModel(emptyList()))
        assertNull(cfg.copy(mode = "Verbatim").reviewModel(listOf(SMALL)))
        assertNull(cfg.copy(text = RAW).reviewModel(listOf(SMALL)))
        assertNull(cfg.copy(mode = "English").reviewModel(listOf(SMALL)))
        assertNull(Config().reviewModel(listOf(SMALL)))
    }
}
