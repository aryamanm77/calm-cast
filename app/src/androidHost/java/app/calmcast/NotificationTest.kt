package app.calmcast

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class NotificationTest {
    @get:Rule val framework = FrameworkRule(false)
    // The permission check runs in onPostResume. Avoid idling animated Compose frames in visible().

    @Test
    fun firstOpenAndReopen() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val first = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
        val request = shadowOf(first.get()).lastRequestedPermission
        if (android.os.Build.VERSION.SDK_INT >= 33)
            assertArrayEquals(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                request?.requestedPermissions,
            )
        else assertNull(request)
        first.pause().stop().destroy()
        val second = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
        assertNull(shadowOf(second.get()).lastRequestedPermission)
        second.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [36])
    fun grantedDoesNotPrompt() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val activity = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
        assertNull(shadowOf(activity.get()).lastRequestedPermission)
        activity.pause().stop().destroy()
    }
}
