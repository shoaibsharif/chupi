package sh.shoaib.chupi

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
class OfflineTest {
    private val runner get() = InstrumentationRegistry.getInstrumentation()
    private val a get() = runner.targetContext.chupi

    @Test fun keystoreRejectsTampering() {
        val vault = Vault()
        val blob = vault.seal("কলম","test")
        assertEquals("কলম",vault.open(blob,"test"))
        assertTrue(runCatching { vault.open(blob,"wrong") }.isFailure)
        blob[14] = (blob[14].toInt() xor 1).toByte()
        assertTrue(runCatching { vault.open(blob,"test") }.isFailure)
    }

    @Test fun bundledSpeechModels() = runBlocking {
        withTimeout(15000) { a.ready.first { it } }
        val silence = ShortArray(32000)
        for (language in listOf("en","bn",AUTO)) {
            assertTrue(a.models.recognize(Config(language = language),silence).text.isBlank())
        }
    }

    @Test fun synthesizedEnglish() = runBlocking {
        org.junit.Assume.assumeTrue("Generate test audio with scripts/test-speech.sh",
            "speech.raw" in runner.context.assets.list("").orEmpty())
        val bytes = runner.context.assets.open("speech.raw").use { it.readBytes() }
        val samples = ShortArray(bytes.size/2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        val transcript = a.models.recognize(Config(),samples)
        assertEquals("en",transcript.language)
        assertTrue(transcript.text.contains("tomorrow",true))
        assertTrue(transcript.text.contains("coffee",true))
    }

    @Test fun synthesizedBangla() = runBlocking {
        org.junit.Assume.assumeTrue("Generate test audio with scripts/test-speech.sh",
            "bangla.raw" in runner.context.assets.list("").orEmpty())
        val bytes = runner.context.assets.open("bangla.raw").use { it.readBytes() }
        val samples = ShortArray(bytes.size/2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        val transcript = a.models.recognize(Config(),samples)
        assertEquals("bn",transcript.language)
        assertTrue(transcript.text.contains("আমি"))
        assertTrue(transcript.text.contains("বাজার"))
    }
}
