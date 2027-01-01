package sh.shoaib.chupi

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CleanupTest {
    @Test fun qwenOnDevice() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("testQwen") == "yes")
        val a = InstrumentationRegistry.getInstrumentation().targetContext.chupi
        withTimeout(15_000) { a.ready.first { it } }
        if (SMALL !in a.models.installed.value) {
            withContext(Dispatchers.Main) { a.models.download(catalog.first()) }
            withTimeout(360_000) {
                a.models.progress.first { it.isBlank() }
            }
        }
        assertTrue(a.problem.value,SMALL in a.models.installed.value)
        val cleaned = withTimeout(120_000) {
            a.models.polish(SMALL,Config().instructionsForCleanup(),"we should meet for coffee tomorrow")
        }
        assertTrue("Missing coffee",cleaned.contains("coffee",ignoreCase = true))
        assertTrue("Missing tomorrow",cleaned.contains("tomorrow",ignoreCase = true))
    }
}
