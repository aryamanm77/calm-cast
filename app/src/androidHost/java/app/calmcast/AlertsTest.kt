package app.calmcast

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import app.calmcast.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class AlertsTest {
    private val app get() = ApplicationProvider.getApplicationContext<CalmCast>()

    @Test fun progressAndResults() {
        val context = app
        val manager = context.getSystemService(NotificationManager::class.java)
        val cancel = PendingIntent.getBroadcast(context, 71, Intent("cancel"), PendingIntent.FLAG_IMMUTABLE)
        val progress = Alerts.progress(context, "Generating subtitles", "My episode", "item", 47, cancel)
        assertEquals(47, progress.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(100, progress.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertFalse(progress.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
        assertEquals(cancel, progress.actions.single().actionIntent)
        assertEquals("item", Alerts.episodeId(shadowOf(progress.contentIntent).savedIntent))
        val unknown = Alerts.progress(context, "Saving episode", "My episode", "other", null, cancel)
        assertTrue(unknown.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
        assertNotEquals(progress.contentIntent, unknown.contentIntent)
        if (Build.VERSION.SDK_INT >= 33) {
            shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
            Alerts.post(context, Alerts.RESULTS, "test", "Ready", "My episode", "item")
            assertTrue(manager.activeNotifications.isEmpty())
            shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
        Alerts.post(context, Alerts.RESULTS, "test", "Ready", "My episode", "item")
        Alerts.post(context, Alerts.EPISODES, "show", "New episode", "My show", "other")
        assertEquals(setOf(Alerts.EPISODES, Alerts.RESULTS),
            manager.activeNotifications.map { it.notification.channelId }.toSet())
    }

    @Test fun noBackfillOrDuplicates() = runBlocking {
        val dao = app.catalog.dao
        dao.put(Podcast("a", "Podcast"))
        dao.put(Podcast("b", "Another podcast"))
        dao.subscribe(Subscription("a"))
        val first = Episode("a1", "a", "first", "Title", "Podcast", "Publisher", "url", published = 100L)
        dao.episodes(listOf(first, first.copy(id = "b1", showId = "b")))
        val before = dao.latestFollowed()
        assertEquals(listOf(first), before)
        assertTrue(newReleases(emptyList(), before).isEmpty())
        assertTrue(newReleases(before, before).isEmpty())
        val second = first.copy(id = "a2", guid = "next", published = 200L)
        dao.episodes(listOf(second, first.copy(id = "a0", guid = "past", published = 50L)))
        val after = dao.latestFollowed()
        assertEquals(listOf(second), newReleases(before, after))
        assertTrue(newReleases(after, before).isEmpty())
        dao.unsubscribe(Subscription("a"))
        assertTrue(dao.latestFollowed().isEmpty())
    }
}
