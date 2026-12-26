package app.calmcast.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.util.Log
import android.widget.RemoteViews
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.calmcast.*
import app.calmcast.audio.*
import app.calmcast.ui.time
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

enum class Destination(val route: String) {
    PLAYER("player"),
    EXPLORE("Explore"),
    QUEUE("shelf/Queue"),
    DOWNLOADS("shelf/Downloads"),
    LIBRARY("Library"),
}

fun Intent.widgetDestination(): Destination? =
    Destination.entries.firstOrNull { action == "app.calmcast.widget.open.${it.name}" }

private fun Context.openWidget(destination: Destination) =
    PendingIntent.getActivity(
        this,
        destination.ordinal,
        Intent(this, MainActivity::class.java).apply {
            action = "app.calmcast.widget.open.${destination.name}"
            flags =
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
        },
        FLAGS,
    )

private fun Context.command(action: String) =
    PendingIntent.getBroadcast(
        this,
        0,
        Intent(this, WidgetControl::class.java).setAction(action),
        FLAGS,
    )

internal fun shortcuts(context: Context) =
    RemoteViews(context.packageName, R.layout.widget_shortcuts).apply {
        setOnClickPendingIntent(R.id.widget_explore, context.openWidget(Destination.EXPLORE))
        setOnClickPendingIntent(R.id.widget_queue, context.openWidget(Destination.QUEUE))
        setOnClickPendingIntent(R.id.widget_offline, context.openWidget(Destination.DOWNLOADS))
        setOnClickPendingIntent(R.id.widget_library, context.openWidget(Destination.LIBRARY))
    }

internal fun playerViews(
    context: Context,
    mini: Boolean,
    now: Now,
    prefs: Map<String, String>,
): RemoteViews {
    val e = now.episode
    val open = context.openWidget(if (e == null) Destination.EXPLORE else Destination.PLAYER)
    val play = e != null && (now.playing || now.buffering)
    return RemoteViews(
            context.packageName,
            if (mini) R.layout.widget_mini else R.layout.widget_player,
        )
        .apply {
            setOnClickPendingIntent(R.id.widget_body, open)
            setTextViewText(R.id.widget_title, e?.title ?: "Find a podcast")
            setTextViewText(R.id.widget_show, e?.show ?: "Explore CalmCast")
            setImageViewResource(
                R.id.widget_toggle,
                when {
                    mini && play -> R.drawable.widget_lightpause
                    mini -> R.drawable.widget_lightplay
                    play -> R.drawable.widget_pause
                    else -> R.drawable.widget_play
                },
            )
            setContentDescription(
                R.id.widget_toggle,
                when {
                    e == null -> "Explore podcasts"
                    play -> "Pause"
                    else -> "Play"
                },
            )
            setOnClickPendingIntent(
                R.id.widget_toggle,
                if (e == null) open else context.command("toggle"),
            )
            if (!mini) {
                val total = now.total.takeIf { it > 0 } ?: e?.duration ?: 0L
                val elapsed = now.position.coerceAtLeast(0)
                val value =
                    if (total > 0) (elapsed.coerceAtMost(total) * 1000 / total).toInt() else 0
                setProgressBar(R.id.widget_progress, 1000, value, false)
                setTextViewText(R.id.widget_elapsed, elapsed.time())
                setTextViewText(R.id.widget_total, if (total > 0) total.time() else "–:––")
                val back = prefs["Back"] ?: "10"
                val ahead = prefs["Forward"] ?: "30"
                setTextViewText(R.id.widget_back_text, back)
                setTextViewText(R.id.widget_fwd_text, ahead)
                setContentDescription(R.id.widget_prev, "Skip back $back seconds")
                setContentDescription(R.id.widget_next, "Skip ahead $ahead seconds")
                setOnClickPendingIntent(
                    R.id.widget_prev,
                    if (e == null) open else context.command("back"),
                )
                setOnClickPendingIntent(
                    R.id.widget_next,
                    if (e == null) open else context.command("ahead"),
                )
            }
        }
}

private suspend fun CalmCast.snapshot(prefs: Map<String, String>): Now {
    val live = sound.now.value
    if (live.episode != null) return live
    val episode = prefs["Current"]?.let { catalog.dao.episode(it) } ?: return Now()
    val saved = catalog.dao.progress(episode.id)
    val position = if (prefs["Resume"] == "Off" || saved?.completed != false) 0L else saved.position
    return Now(episode, position = position, total = saved?.total ?: episode.duration)
}

internal object PlayerWidgets {
    fun update(context: Context, now: Now, prefs: Map<String, String>, compact: Boolean = true) {
        val manager = AppWidgetManager.getInstance(context)
        fun send(provider: Class<*>, mini: Boolean) {
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            if (ids.isNotEmpty())
                manager.updateAppWidget(ids, playerViews(context, mini, now, prefs))
        }
        send(PlayerWidget::class.java, false)
        if (compact) send(MiniWidget::class.java, true)
    }
}

private fun BroadcastReceiver.runWidget(task: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Main.immediate).launch {
        try {
            withTimeout(8000) { task() }
        } catch (e: Exception) {
            Log.w("CalmCast", "Widget request failed", e)
        } finally {
            pending?.finish()
        }
    }
}

abstract class PlaybackWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = runWidget {
        val app = context.applicationContext as CalmCast
        val prefs = app.prefs.values.first()
        val now = app.snapshot(prefs)
        manager.updateAppWidget(ids, playerViews(app, this is MiniWidget, now, prefs))
    }
}

class MiniWidget : PlaybackWidget()

class PlayerWidget : PlaybackWidget()

class ShortcutsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, shortcuts(context))
    }
}

internal fun skipTarget(now: Now, back: Boolean, prefs: Map<String, String>): Long {
    val seconds =
        if (back) -(prefs["Back"]?.toLongOrNull() ?: 10) else prefs["Forward"]?.toLongOrNull() ?: 30
    return (now.position + 1000L * seconds).coerceIn(
        0L,
        now.total.takeIf { it > 0 } ?: Long.MAX_VALUE,
    )
}

// An explicit user tap can reconnect to the Media3 session after process death.
class WidgetControl : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf("toggle", "ahead", "back")) return
        val app = context.applicationContext as CalmCast
        runWidget {
            val sound = app.sound
            val prefs = app.prefs.values.first()
            val connection =
                if (sound.service == null)
                    MediaController.Builder(
                            app,
                            SessionToken(app, ComponentName(app, ListeningService::class.java)),
                        )
                        .buildAsync()
                else null
            try {
                if (connection != null)
                    withContext(Dispatchers.IO) { connection.get(4, TimeUnit.SECONDS) }
                val state =
                    withTimeoutOrNull(2200) {
                        sound.now.first {
                            it.episode != null &&
                                sound.service?.player?.currentMediaItem?.mediaId == it.episode.id
                        }
                    } ?: return@runWidget
                if (action == "toggle") sound.toggle()
                else sound.seek(skipTarget(state, action == "back", prefs))
                if (connection != null) delay(400)
            } finally {
                if (connection != null) MediaController.releaseFuture(connection)
            }
        }
    }
}
