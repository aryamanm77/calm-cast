package app.calmcast

import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.media3.session.MediaNotification
import androidx.test.core.app.ApplicationProvider
import app.calmcast.audio.*
import app.calmcast.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private val sample = Episode("swipe-id","swipe-show","1","Swipe episode","Swipe show","Studio",
    "https://example.org/audio", duration = 180000L)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-mdpi")
class SwipeTest {
    @get:Rule(order = 0) val framework = FrameworkRule(false)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()
    private fun text(s: String) = ui.onNodeWithText(s)
    private fun await(s: String) = ui.waitUntil(60000) {
        ui.onAllNodesWithText(s).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun miniPlayersAndHeaders() {
        ui.waitUntil(60000) { ui.onAllNodesWithTag("App viewport").fetchSemanticsNodes().isNotEmpty() }
        if (ui.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty()) text("Skip").performClick()
        await("Collocation")
        val vm = ui.runOnUiThread { ViewModelProvider(ui.activity)[ListeningModel::class.java] }
        val sound = vm.sound
        fun podcast() {
            ui.runOnUiThread { sound.now.value = Now(sample, position=32000, total=sample.duration) }
            await(sample.title)
        }
        podcast()
        text(sample.title).performTouchInput { swipe(center, center + Offset(36f,0f)) }
        text(sample.title).assertIsDisplayed().performClick()
        await("Now playing")
        ui.onNodeWithContentDescription("Minimize player").performClick()
        text(sample.title).assertIsDisplayed().performTouchInput { swipeLeft() }
        text(sample.title).assertDoesNotExist()
        assertNull(sound.now.value.episode)
        podcast()
        text(sample.title).performTouchInput { swipeRight() }
        text(sample.title).assertDoesNotExist()
        podcast()
        text(sample.title).performClick()
        await("Now playing")
        text("Now playing").performTouchInput { swipe(center, center + Offset(0f,165f)) }
        text("Now playing").assertDoesNotExist()
        text(sample.title).assertDoesNotExist()
        val rows = decodeWords(vm.app.assets.open("collocation/v1.json").bufferedReader().use { it.readText() })
        fun practice() {
            ui.runOnUiThread {
                sound.narration.value = Narration(rows, phase=Phase.Paused)
                sound.wordsSelected.value = true
            }
            await(rows.first().phrase)
        }
        practice()
        text(rows.first().phrase).performTouchInput { swipeRight() }
        text(rows.first().phrase).assertDoesNotExist()
        assertFalse(sound.wordsSelected.value)
        practice()
        text(rows.first().phrase).performClick()
        await(rows.first().category)
        text(rows.first().category).performTouchInput { swipe(center, center + Offset(0f,165f)) }
        text(rows.first().category).assertDoesNotExist()
        text(rows.first().phrase).assertDoesNotExist()
        text("Collocation").assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class SwipeServiceTest {
    @Test fun notificationAndRecentsKeepProgress() {
        val app = ApplicationProvider.getApplicationContext<CalmCast>()
        if (android.os.Build.VERSION.SDK_INT < 33)
            shadowOf(app).grantPermissions(app.packageName + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        val dao = app.catalog.dao
        val main = shadowOf(Looper.getMainLooper())
        fun waitFor(condition: suspend () -> Boolean) {
            val until = System.nanoTime() + 30_000_000_000L
            do {
                main.idle()
                if (runBlocking(Dispatchers.IO) { condition() }) return
                Thread.sleep(30)
            } while (System.nanoTime() < until)
            fail("Timed out waiting for playback state")
        }
        runBlocking(Dispatchers.IO) {
            dao.put(Podcast(sample.showId, sample.show))
            dao.episodes(listOf(sample))
            app.prefs.set("Fetch transcripts","Manual")
            app.prefs.set("Listening history","On")
        }
        val controller = Robolectric.buildService(ListeningService::class.java).create()
        val service = controller.get()
        val sound = service.sound
        try {
            service.open(sample, 32000L, false)
            waitFor { app.prefs.values.first()["Current"] == sample.id }
            assertEquals(sample, sound.now.value.episode)
            val notificationSwipe = Intent(app, ListeningService::class.java)
                .setAction(Intent.ACTION_MEDIA_BUTTON)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP))
                .putExtra(MediaNotification.NOTIFICATION_DISMISSED_EVENT_KEY, true)
            service.onStartCommand(notificationSwipe, 0, 1)
            waitFor { app.prefs.values.first()["Current"] == null && dao.progress(sample.id)?.position == 32000L }
            assertNull(sound.now.value.episode)
            assertEquals(0, service.player.mediaItemCount)
            service.open(sample, null, false)
            waitFor { sound.now.value.episode == sample }
            assertEquals(32000L, service.player.currentPosition)
            service.onTaskRemoved(Intent(app, MainActivity::class.java))
            assertNull(sound.now.value.episode)
            assertEquals(0, service.player.mediaItemCount)
            waitFor { app.prefs.values.first()["Current"] == null }
        } finally {
            controller.destroy()
        }
    }
}
