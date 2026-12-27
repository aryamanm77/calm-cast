package app.calmcast

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import app.calmcast.data.Episode
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal object Alerts {
    const val PROGRESS = "tasks"
    const val RESULTS = "offline-results"
    const val EPISODES = "followed-episodes"
    private const val OPEN = "app.calmcast.OPEN_EPISODE"

    fun register(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(PROGRESS, "Download and subtitle progress", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(RESULTS, "Completed and failed tasks", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(EPISODES, "New episodes from followed shows", NotificationManager.IMPORTANCE_DEFAULT),
            )
        )
    }

    fun episodeId(intent: Intent): String? =
        if (intent.action == OPEN) intent.getStringExtra("episode")?.takeIf { it.length in 1..256 } else null

    private fun base(context: Context, channel: String, title: String, detail: String, episode: String): NotificationCompat.Builder {
        val open = Intent(context, MainActivity::class.java).apply {
            action = OPEN
            identifier = episode
            putExtra("episode", episode)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.widget_wave)
            .setColor(0xFF53836D.toInt())
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setOnlyAlertOnce(true)
    }

    fun progress(context: Context, title: String, detail: String, episode: String,
                 percent: Int?, cancel: PendingIntent): Notification =
        base(context, PROGRESS, title, detail, episode)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(100, percent ?: 0, percent == null)
            .setSubText(percent?.let { "$it%" })
            .addAction(0, "Cancel", cancel)
            .build()

    fun post(context: Context, channel: String, tag: String, title: String, detail: String, episode: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return
        try {
            val note = base(context, channel, title, detail, episode)
                .setAutoCancel(true)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                .setTimeoutAfter(86400000L)
                .build()
            manager.notify("$channel:$tag", 1, note)
        } catch (_: SecurityException) {
            // Android notification access can be withdrawn while work is running.
        }
    }
}

internal fun newReleases(before: List<Episode>, after: List<Episode>): List<Episode> {
    val previous = before.associateBy { it.showId }
    return after.filter { latest ->
        val old = previous[latest.showId]
        old != null && old.id != latest.id && old.published > 0 && latest.published > old.published
    }
}

private val feedRefresh = Mutex()

/** Compare only followed feeds with a known baseline. Never announce initial imports. */
internal suspend fun CalmCast.refreshWithAlerts(force: Boolean = false) = feedRefresh.withLock {
    val before = catalog.dao.latestFollowed()
    val success = catalog.refresh(force)
    if (before.isNotEmpty()) {
        for (episode in newReleases(before, catalog.dao.latestFollowed())) {
            Alerts.post(this, Alerts.EPISODES, episode.showId, "New episode · " + episode.show,
                episode.title, episode.id)
        }
    }
    success
}
