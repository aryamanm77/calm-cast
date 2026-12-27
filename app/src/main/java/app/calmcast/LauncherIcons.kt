package app.calmcast

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class LauncherIcon(val title: String, val artwork: Int) {
    Original("Original", R.mipmap.ic_launcher),
    Daybreak("Daybreak", R.mipmap.ic_daybreak),
    Studio("Studio", R.mipmap.ic_studio),
    Tide("Tide", R.mipmap.ic_tide),
    Vinyl("Vinyl", R.mipmap.ic_vinyl),
    Sprout("Sprout", R.mipmap.ic_sprout),
    Ember("Ember", R.mipmap.ic_ember),
    Bloom("Bloom", R.mipmap.ic_bloom),
    Moonrise("Moonrise", R.mipmap.ic_moonrise),
    Orbit("Orbit", R.mipmap.ic_orbit),
    Mocha("Mocha", R.mipmap.ic_mocha),
    Mixtape("Mixtape", R.mipmap.ic_mixtape),
    Pulse("Pulse", R.mipmap.ic_pulse),
    Frost("Frost", R.mipmap.ic_frost),
    Summit("Summit", R.mipmap.ic_summit),
    Idea("Idea", R.mipmap.ic_idea),
    Drift("Drift", R.mipmap.ic_drift),
    Pages("Pages", R.mipmap.ic_pages),
    Honey("Honey", R.mipmap.ic_honey),
    Oasis("Oasis", R.mipmap.ic_oasis);

    fun alias(context: Context) = ComponentName(context, context.packageName + ".launcher." + title)
}

private val ICON_INTERVAL_MS = TimeUnit.HOURS.toMillis(3)

internal data class IconState(val active: LauncherIcon, val automatic: Boolean)

/**
 * The launcher alias belongs only to this transient task. Always start the real task with
 * the same explicit component, including when the previous alias has since been disabled.
 * No data, extras or flags from the caller are forwarded.
 */
class LauncherEntry : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        (application as CalmCast).launcherIcons.launching()
        super.onCreate(savedInstanceState)
        try {
            startActivity(Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            })
        } finally {
            finish()
        }
    }
}

/** One shared writer for the foreground, settings and the offline rotation worker. */
internal class LauncherIcons(private val app: Context) {
    private val lock = Mutex()
    private val pinned = stringPreferencesKey("Launcher icon")
    private val start = longPreferencesKey("Launcher rotation epoch ms")
    private val current = MutableStateFlow(IconState(LauncherIcon.Original, true))
    val state = current.asStateFlow()

    // Activity callbacks run on the main thread. The worker checks this again immediately
    // before the package-manager operation, including during a wake while isInteractive lags.
    @Volatile private var visibleWindows = 0
    @Volatile private var safeAfter = 0L
    @Volatile private var nextSlot = Long.MAX_VALUE

    fun launching() { safeAfter = SystemClock.elapsedRealtime() + 30_000L }
    fun windowStarted() { visibleWindows++ }
    fun windowStopped() {
        launching()
        visibleWindows = (visibleWindows - 1).coerceAtLeast(0)
    }

    // If a tick was deferred while the display was on, a screen-off event can bring
    // its retry forward. The persistent, offline periodic job also runs after process death.
    fun observeScreenOff(work: WorkManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF && System.currentTimeMillis() >= nextSlot) {
                    DailyIconWorker.defer(work, screenOff = true)
                }
            }
        }
        // SCREEN_OFF is a system-only protected broadcast. Registration is optional.
        // Older Android releases do not require an app-defined broadcast permission here.
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                app.registerReceiver(receiver, filter)
            }
        } catch (_: RuntimeException) {
            // Leave the periodic and deferred WorkManager checks in charge.
        }
    }

    private enum class Source { Opening, Worker, Selection }

    // Never retire the alias that Android is using to launch this activity.
    suspend fun onOpen(nowMs: Long = System.currentTimeMillis()) {
        if (!update(nowMs, Source.Opening)) {
            DailyIconWorker.defer(WorkManager.getInstance(app))
        }
    }

    /** False means the launcher may still receive a tap, so retry in the background. */
    suspend fun refresh(nowMs: Long = System.currentTimeMillis()): Boolean =
        update(nowMs, Source.Worker)

    suspend fun choose(icon: LauncherIcon?) {
        update(System.currentTimeMillis(), Source.Selection, icon)
    }

    private suspend fun update(nowMs: Long, source: Source, selection: LauncherIcon? = null): Boolean =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val before = app.settings.data.first()
                val selecting = source == Source.Selection
                val fixed = if (selecting) selection
                    else LauncherIcon.entries.find { it.title == before[pinned] }
                // Keep the visible icon on upgrade. A fresh install starts with Original.
                // The old "Launcher first day" preference is in days, not milliseconds.
                val visible = LauncherIcon.entries.firstOrNull { isEnabled(it) }
                val first = before[start] ?: (nowMs - (visible?.ordinal ?: 0) * ICON_INTERVAL_MS)
                val periods = (nowMs - first).coerceAtLeast(0L) / ICON_INTERVAL_MS
                val offset = (periods % LauncherIcon.entries.size).toInt()
                val target = fixed ?: LauncherIcon.entries[offset]
                try {
                    // If no entry is enabled, repair it immediately. Otherwise auto changes
                    // must wait until the launcher is off screen, even for late workers.
                    if (visible != null && !selecting && source == Source.Opening) {
                        nextSlot = when {
                            fixed != null -> Long.MAX_VALUE
                            visible != target -> 0L
                            else -> first + (periods + 1) * ICON_INTERVAL_MS
                        }
                        current.value = IconState(visible, fixed == null)
                        if (before[start] == null) app.settings.edit { it[start] = first }
                        return@withLock visible == target
                    }
                    if (!activate(target, requireScreenOff = !selecting && visible != null)) {
                        nextSlot = 0L
                        current.value = IconState(requireNotNull(visible), fixed == null)
                        return@withLock false
                    }
                    if (selecting || before[start] == null) {
                        app.settings.edit {
                            it[start] = first
                            if (fixed == null) it.remove(pinned) else it[pinned] = fixed.title
                        }
                    }
                } catch (failure: Exception) {
                    if (selecting && visible != null) runCatching { activate(visible) }
                    throw failure
                }
                nextSlot = if (fixed == null) first + (periods + 1) * ICON_INTERVAL_MS else Long.MAX_VALUE
                current.value = IconState(target, fixed == null)
                true
            }
        }

    private fun isEnabled(icon: LauncherIcon): Boolean =
        when (app.packageManager.getComponentEnabledSetting(icon.alias(app))) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == LauncherIcon.Original
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }

    private fun activate(target: LauncherIcon, requireScreenOff: Boolean = false): Boolean {
        val manager = app.packageManager
        val changes = buildList {
            // On older Android releases, ensure the replacement is available first.
            for (icon in listOf(target) + (LauncherIcon.entries - target)) {
                val component = icon.alias(app)
                if (isEnabled(icon) == (icon == target)) continue
                val setting = when {
                    icon == target -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                add(component to setting)
            }
        }
        if (changes.isEmpty()) return true
        // Check at the point of mutation, after the potentially slow PackageManager reads.
        if (requireScreenOff && (app.getSystemService(PowerManager::class.java)?.isInteractive != false ||
                visibleWindows != 0 || SystemClock.elapsedRealtime() < safeAfter)) return false
        val flags = PackageManager.DONT_KILL_APP
        if (Build.VERSION.SDK_INT >= 33) {
            manager.setComponentEnabledSettings(changes.map { (component, setting) ->
                PackageManager.ComponentEnabledSetting(component, setting, flags)
            })
        } else {
            for ((component, setting) in changes)
                manager.setComponentEnabledSetting(component, setting, flags)
        }
        return true
    }
}

/** Start scheduling on upgrade, even when no activity is launched. */
class IconUpgradeReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: android.content.Intent) {
        if (intent.action != android.content.Intent.ACTION_MY_PACKAGE_REPLACED) return
        val work = WorkManager.getInstance(context)
        // Align the first background tick with the upgrade, even for an old eight-hour job.
        DailyIconWorker.schedule(work, replacingPackage = true)
    }
}

// Keep the worker class and unique work name compatible with existing installations.
class DailyIconWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            val applied = (applicationContext as CalmCast).launcherIcons.refresh()
            if (!applied && DEFERRED in tags) {
                // Back off while the display stays on. The periodic job remains independent.
                if (runAttemptCount < 8) Result.retry() else Result.success()
            } else {
                if (!applied) defer(WorkManager.getInstance(applicationContext)).await()
                Result.success()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val DEFERRED = "launcher-icon-screen-off"

        internal fun defer(work: WorkManager, screenOff: Boolean = false): Operation {
            val request = OneTimeWorkRequestBuilder<DailyIconWorker>()
                .addTag(DEFERRED)
                .setInitialDelay(if (screenOff) 60L else 300L, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 5, TimeUnit.MINUTES)
                .build()
            val policy = if (screenOff) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            return work.enqueueUniqueWork(DEFERRED, policy, request)
        }

        fun schedule(work: WorkManager, replacingPackage: Boolean = false) {
            // Run once immediately to establish the epoch, then every three hours.
            val request = PeriodicWorkRequestBuilder<DailyIconWorker>(ICON_INTERVAL_MS, TimeUnit.MILLISECONDS)
                .build()
            val policy = if (replacingPackage) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
                else ExistingPeriodicWorkPolicy.UPDATE
            work.enqueueUniquePeriodicWork("daily-launcher-icon", policy, request)
        }
    }
}
