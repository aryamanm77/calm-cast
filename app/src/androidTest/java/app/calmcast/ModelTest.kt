package app.calmcast

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.calmcast.audio.BundledEnglish
import app.calmcast.audio.model
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModelTest {
    @Test
    fun unpackReuseAndRestoreOffline() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val root = File(app.cacheDir, "offline-model-test").apply { mkdirs() }
        val isolated = object : ContextWrapper(app) {
            override fun getFilesDir() = root
        }
        val weights = File(isolated.model(), "am/final.mdl")
        try {
            BundledEnglish.use(isolated) {
                assertEquals(15_962_575L, weights.length())
                assertFalse(BundledEnglish.remove(isolated))
            }
            val firstWrite = weights.lastModified()
            BundledEnglish.use(isolated) { assertEquals(firstWrite, weights.lastModified()) }
            assertTrue(BundledEnglish.remove(isolated))
            assertFalse(weights.exists())
            BundledEnglish.use(isolated) { assertTrue(weights.isFile) }
            assertFalse(File(root, "installing").exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
