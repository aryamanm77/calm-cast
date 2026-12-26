package app.calmcast

import android.app.Application
import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import app.calmcast.audio.ListeningService
import org.junit.Assume
import org.junit.rules.ExternalResource

/** Robolectric does not start bound MediaSessionService instances. Exercise the
 * unavailable-service branch in navigation tests. Physical playback needs a device. */
class FrameworkRule(private val requiresPlayer: Boolean) : ExternalResource() {
    override fun before() {
        val api = try {
            Class.forName("org.robolectric.shadow.api.Shadow")
        } catch (_: ClassNotFoundException) {
            return
        }
        Assume.assumeFalse("Android playback requires a real media service", requiresPlayer)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadow = api.getMethod("extract", Any::class.java).invoke(null, app)
        shadow.javaClass.getMethod("declareComponentUnbindable", ComponentName::class.java)
            .invoke(shadow, ComponentName(app, ListeningService::class.java))
    }
}
