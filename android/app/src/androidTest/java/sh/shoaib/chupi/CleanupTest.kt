package sh.shoaib.chupi

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CleanupTest {
    @Test fun qwenOnDevice() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("testQwen") == "yes")
        val a = prepare(catalog.first())
        val cleaned = withTimeout(120_000) {
            a.models.polish(SMALL,Config().instructionsForCleanup(),listOf("we should meet for coffee tomorrow"))
        }
        assertTrue("Missing coffee",cleaned.contains("coffee",ignoreCase = true))
        assertTrue("Missing tomorrow",cleaned.contains("tomorrow",ignoreCase = true))
    }

    @Test fun localVocabulary() = runBlocking {
        val name = InstrumentationRegistry.getArguments().getString("vocabularyModel")
        assumeTrue("Pass vocabularyModel to opt in to the model download", name != null)
        val model = catalog.single { it.name.replace(" ", "-") == name }
        val app = prepare(model)
        val cfg = Config(text = model.name, dictionary = "শোয়াইব\nFarzana\nGitHub\nSabrina")
        val cases = listOf("আমার নাম সোয়াইপ", "আমার নাম সোজাই", "শো আইব আজ আসবে",
            "ডান দিকে সোয়াইপ করো", "Call Farjana at 5.20", "push it to git hub", "Sabina called today",
            "এই অ্যাপে সোয়াইপ মানে কী", "Tell Farjana about git hub")
        for (raw in cases) {
            val cleanup = CleanupText(cfg, raw)
            val start = System.nanoTime()
            val review = cleanup.review
            val answer = if (review?.input != null) withTimeout(30_000) {
                app.models.checkSpellings(cfg.cleaner, review)
            } else null
            val reviewMs = (System.nanoTime() - start) / 1_000_000
            cleanup.decide(if (reviewMs <= SPELLING_BUDGET_MS) answer else null)
            val proposal = withTimeout(120_000) {
                app.models.polish(cfg.cleaner, cfg.instructionsForCleanup(), cleanup.inputs(750))
            }
            val elapsed = (System.nanoTime() - start) / 1_000_000
            val result = cleanup.checked(proposal) ?: cleanup.transcript
            // Only these synthetic sentences are logged. Include untimed and budgeted outcomes.
            Log.i("ChupiLocalModel", JSONObject().put("raw", raw).put("model", name)
                .put("reviewMs", reviewMs).put("decision", answer)
                .put("cleanupMs", elapsed).put("rejected", cleanup.changedContent)
                .put("result", result).put("shortDictation", if (elapsed - reviewMs > cleanupBudget(5))
                    cleanup.transcript else result).toString())
            assertTrue(result.isNotBlank())
            if (raw in listOf("Sabina called today", "ডান দিকে সোয়াইপ করো", "এই অ্যাপে সোয়াইপ মানে কী")) {
                assertNull(answer)
                assertTrue(faithfulTranscript(raw, result))
            }
        }
    }

    private suspend fun prepare(model: Download): Chupi {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.chupi
        withTimeout(15_000) { app.ready.first { it } }
        if (model.name !in app.models.installed.value) {
            withContext(Dispatchers.Main) { app.models.download(model) }
            withTimeout(360_000) { app.models.progress.first { it.isBlank() } }
        }
        assertTrue(app.problem.value, model.name in app.models.installed.value)
        return app
    }
}
