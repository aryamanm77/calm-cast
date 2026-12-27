package app.calmcast

import android.content.Intent
import android.os.PowerManager
import org.robolectric.Shadows.shadowOf
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class LauncherIconTest {
    @Test fun launchUsesStableTaskAndGuardsLateWorker() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<CalmCast>()
        val display = shadowOf(requireNotNull(app.getSystemService(PowerManager::class.java)))
        val epoch = longPreferencesKey("Launcher rotation epoch ms")
        val start = System.currentTimeMillis()
        val due = start + TimeUnit.HOURS.toMillis(3)
        app.settings.edit { it[epoch] = start }
        val icons = app.launcherIcons
        display.setIsInteractive(false)
        fun advance() = org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(35))
        fun tap() {
            val entry = org.robolectric.Robolectric.buildActivity(LauncherEntry::class.java).create()
            assertTrue(entry.get().isFinishing)
            val launch = shadowOf(app).nextStartedActivity
            assertEquals(MainActivity::class.java.name, launch.component!!.className)
            assertEquals(Intent.ACTION_MAIN, launch.action)
            assertTrue(launch.hasCategory(Intent.CATEGORY_LAUNCHER))
            assertTrue(launch.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            assertTrue(launch.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK == 0)
            entry.destroy()
        }
        tap()
        assertFalse(icons.refresh(due))
        icons.windowStarted()
        advance()
        assertFalse(icons.refresh(due))
        icons.windowStopped()
        assertFalse(icons.refresh(due))
        advance()
        assertTrue(icons.refresh(due))
        assertEquals(LauncherIcon.Daybreak, icons.state.value.active)
        tap()
        assertFalse(icons.refresh(due + TimeUnit.HOURS.toMillis(3)))
        display.setIsInteractive(true)
    }

    @Test fun openingAtBoundaryDoesNotRetireTappedIcon() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<CalmCast>()
        val display = shadowOf(requireNotNull(app.getSystemService(PowerManager::class.java)))
        val work = WorkManager.getInstance(app)
        val start = System.currentTimeMillis()
        val interval = TimeUnit.HOURS.toMillis(3)
        val epoch = longPreferencesKey("Launcher rotation epoch ms")
        app.settings.edit { it[epoch] = start }
        val icons = app.launcherIcons
        val pm = app.packageManager
        fun enabled() = LauncherIcon.entries.filter {
            when (pm.getComponentEnabledSetting(it.alias(app))) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> it == LauncherIcon.Original
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                else -> false
            }
        }
        display.setIsInteractive(true)
        icons.onOpen(start)
        val tapped = enabled().single()
        assertEquals(LauncherIcon.Original, tapped)
        val due = start + interval
        icons.onOpen(due)
        assertFalse(icons.refresh(due))
        repeat(3) { icons.onOpen(due + it) }
        assertEquals(listOf(tapped), enabled())
        assertEquals(IconState(tapped, true), icons.state.value)
        val name = "launcher-icon-screen-off"
        fun pending() = work.getWorkInfosForUniqueWork(name).get().single { !it.state.isFinished }
        val retry = pending()
        assertTrue(name in retry.tags)
        assertEquals(TimeUnit.MINUTES.toMillis(5), retry.initialDelayMillis)
        DailyIconWorker.defer(work).result.get()
        assertEquals(retry.id, pending().id)

        display.setIsInteractive(false)
        // Even if display state is stale on wake, the activity never rotates an icon.
        icons.onOpen(due)
        assertEquals(listOf(tapped), enabled())
        assertTrue(icons.refresh(due))
        assertEquals(listOf(LauncherIcon.Daybreak), enabled())
        display.setIsInteractive(true)
        val reopened = LauncherIcons(app)
        reopened.onOpen(start + 3 * interval)
        assertEquals(IconState(LauncherIcon.Daybreak, true), reopened.state.value)
        assertFalse(reopened.refresh(start + 3 * interval))
        display.setIsInteractive(false)
        assertTrue(reopened.refresh(start + 3 * interval))
        assertEquals(listOf(LauncherIcon.Tide), enabled())
        // A manual choice must win over any already queued retry.
        display.setIsInteractive(true)
        reopened.choose(LauncherIcon.Studio)
        assertEquals(listOf(LauncherIcon.Studio), enabled())
        display.setIsInteractive(false)
        assertTrue(reopened.refresh(start + 4 * interval))
        assertEquals(IconState(LauncherIcon.Studio, false), reopened.state.value)
        reopened.choose(null)
        work.cancelUniqueWork(name).result.get()
        display.setIsInteractive(true)
    }

    @Test fun noLauncherEntryIsRepairedOnOpen() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<CalmCast>()
        val pm = app.packageManager
        val alias = LauncherIcon.Original.alias(app)
        pm.setComponentEnabledSetting(alias, PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP)
        app.launcherIcons.onOpen()
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(alias))
    }

    @Test fun threeHourRotationAndPinning() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<CalmCast>()
        val interval = TimeUnit.HOURS.toMillis(3)
        val epoch = longPreferencesKey("Launcher rotation epoch ms")
        shadowOf(requireNotNull(app.getSystemService(PowerManager::class.java))).setIsInteractive(false)
        val icons = app.launcherIcons
        val pm = app.packageManager
        val work = androidx.work.WorkManager.getInstance(app)
        val name = "daily-launcher-icon"
        val legacy = PeriodicWorkRequestBuilder<DailyIconWorker>(8, TimeUnit.HOURS)
            .setInitialDelay(8, TimeUnit.HOURS).build()
        work.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, legacy).result.get()
        DailyIconWorker.schedule(work)
        DailyIconWorker.schedule(work)
        fun verifySchedule() {
            val job = work.getWorkInfosForUniqueWork(name).get().single { !it.state.isFinished }
            assertEquals(interval, job.periodicityInfo!!.repeatIntervalMillis)
            assertEquals(NetworkType.NOT_REQUIRED, job.constraints.requiredNetworkType)
        }
        verifySchedule()
        IconUpgradeReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        verifySchedule()
        fun verify(expected: LauncherIcon) {
            val enabled = LauncherIcon.entries.filter {
                when (pm.getComponentEnabledSetting(it.alias(app))) {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> it == LauncherIcon.Original
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    else -> false
                }
            }
            assertEquals(listOf(expected), enabled)
            val info = pm.getActivityInfo(expected.alias(app), PackageManager.MATCH_DISABLED_COMPONENTS)
            assertEquals(LauncherEntry::class.java.name, info.targetActivity)
            assertTrue(info.exported)
            assertTrue(pm.getActivityInfo(Intent(app, MainActivity::class.java).component!!, 0).enabled)
        }
        verify(LauncherIcon.Original)
        assertEquals(20, LauncherIcon.entries.size)
        icons.refresh()
        val start = app.settings.data.first()[epoch]!!
        icons.refresh(start + interval - 1)
        verify(LauncherIcon.Original)
        for (i in 0..LauncherIcon.entries.size) {
            val date = start + i * interval
            icons.refresh(date)
            icons.refresh(date)
            val expected = LauncherIcon.entries[i % LauncherIcon.entries.size]
            assertEquals(IconState(expected, true), icons.state.value)
            verify(expected)
        }
        icons.choose(LauncherIcon.Vinyl)
        val reopened = LauncherIcons(app)
        reopened.refresh(start + 19 * interval)
        assertEquals(IconState(LauncherIcon.Vinyl, false), reopened.state.value)
        verify(LauncherIcon.Vinyl)
        reopened.choose(LauncherIcon.Original)
        reopened.refresh(start + 11 * interval)
        verify(LauncherIcon.Original)
        reopened.choose(null)
        reopened.refresh(start + interval)
        verify(LauncherIcon.Daybreak)
        // Upgrade from the daily schedule with Daybreak currently visible.
        app.settings.edit {
            it.remove(epoch)
            it[longPreferencesKey("Launcher first day")] = 18000L
        }
        val migrated = LauncherIcons(app)
        val now = System.currentTimeMillis()
        migrated.refresh(now)
        verify(LauncherIcon.Daybreak)
        migrated.refresh(now + interval - 1)
        verify(LauncherIcon.Daybreak)
        migrated.refresh(now + interval)
        verify(LauncherIcon.Studio)
        LauncherIcons(app).refresh(now + 6 * interval + 2000)
        verify(LauncherIcon.Bloom)
        app.settings.edit {
            it[epoch] = start
            it.remove(longPreferencesKey("Launcher first day"))
        }
        icons.refresh(start)
        verify(LauncherIcon.Original)
    }
}
