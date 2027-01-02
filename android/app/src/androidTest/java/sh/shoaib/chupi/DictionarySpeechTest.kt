package sh.shoaib.chupi

import android.util.Log
import org.json.JSONArray
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
class DictionarySpeechTest {
    @Test fun synthesizedNames() = runBlocking {
        val runner = InstrumentationRegistry.getInstrumentation()
        val app = runner.targetContext.chupi
        val assets = runner.context.assets
        assumeTrue("Run scripts/test-speech.sh to generate name samples",
            "name-alone.raw" in assets.list("").orEmpty())
        withTimeout(15_000) { app.ready.first { it } }
        val word = "শোয়াইব" // decomposed য়, as entered by many keyboards
        val cfg = Config(language = "bn", dictionary = word)
        val cases = listOf("alone", "sentence", "taught", "negative")
        val mismatches = mutableListOf<String>()
        for (case in cases) {
            val bytes = assets.open("name-$case.raw").use { it.readBytes() }
            val samples = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
            val settings = if (case == "taught") cfg.addSpelling("সোজাই", word) else cfg
            val baseline = app.models.recognize(Config(language = "bn"), samples).text
            val raw = app.models.recognize(settings, samples).text
            val result = CleanupText(settings, raw).transcript
            if (result.contains(word) != (case != "negative") || result.isBlank()) {
                mismatches += "$case without hints [$baseline], with hints [$raw], corrected [$result]"
            }
        }
        assertEquals(mismatches.joinToString("\n"), 0, mismatches.size)
    }

    @Test fun vocabularyReplay() = runBlocking {
        val runner = InstrumentationRegistry.getInstrumentation()
        val app = runner.targetContext.chupi
        val assets = runner.context.assets
        assumeTrue("Run scripts/evaluate-speech.py to generate vocabulary audio",
            "vocab-0.raw" in assets.list("").orEmpty())
        withTimeout(15_000) { app.ready.first { it } }
        val cases = JSONArray(assets.open("vocabulary-speech.json").bufferedReader().use { it.readText() })
        for (i in 0 until cases.length()) {
            val row = cases.getJSONObject(i)
            val language = row.getString("language")
            val cfg = Config(language = language, dictionary = if (language == "bn")
                "শোয়াইব\nফারজানা\nরহমান" else "Farzana\nGitHub\nKubernetes")
            val bytes = assets.open("vocab-$i.raw").use { it.readBytes() }
            val samples = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
            val baseline = app.models.recognize(Config(language = language), samples).text
            val raw = app.models.recognize(cfg, samples).text
            // Only synthetic samples from the test APK. The harness reads Gradle's per-test log.
            Log.i("ChupiVocabulary", row.put("index", i).put("speaker", row.getString("voice"))
                .put("dictionary", cfg.dictionary).put("baseline", baseline).put("raw", raw)
                .put("deviceResult", CleanupText(cfg, raw).transcript).toString())
        }
    }
}
