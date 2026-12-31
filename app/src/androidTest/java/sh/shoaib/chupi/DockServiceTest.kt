package sh.shoaib.chupi

import android.app.AppComponentFactory
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DockServiceTest {
    @Test fun serviceCanBeCreatedBeforeAndroidAttachesItsContext() = runBlocking(Dispatchers.Main) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val type = DockService::class.java
        val service = AppComponentFactory().instantiateService(
            context.classLoader, type.name, Intent(context, type)
        )
        assertTrue(service is DockService)
    }
}
