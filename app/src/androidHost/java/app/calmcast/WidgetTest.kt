package app.calmcast

import android.app.Application
import android.graphics.*
import android.view.View
import android.widget.*
import androidx.test.core.app.ApplicationProvider
import app.calmcast.audio.Now
import app.calmcast.data.Episode
import app.calmcast.widgets.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val sample =
        Now(
            Episode(
                "g",
                "s",
                "m",
                "What makes a good gift?",
                "6 Minute English",
                "Radio",
                "https://example.org/test.mp3",
            ),
            position = 144000,
            total = 365000,
        )
    private val scale = app.resources.displayMetrics.density

    private fun render(rv: RemoteViews, w: Int, h: Int, name: String, radius: Int): View {
        val v = rv.apply(app, FrameLayout(app))
        val width = (w * scale).toInt()
        val height = (h * scale).toInt()
        v.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        v.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val mask =
            Path().apply {
                addRoundRect(
                    0f,
                    0f,
                    width.toFloat(),
                    height.toFloat(),
                    radius * scale,
                    radius * scale,
                    Path.Direction.CW,
                )
            }
        canvas.clipPath(mask)
        v.draw(canvas)
        val dir = File("build/widget-previews").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        return v
    }

    @Test
    fun fullPlayerAndProgress() {
        val rv = playerViews(app, false, sample, emptyMap())
        val v = render(rv, 340, 160, "player", 25)
        assertEquals(394, v.findViewById<ProgressBar>(R.id.widget_progress).progress)
        assertEquals("2:24", v.findViewById<TextView>(R.id.widget_elapsed).text.toString())
        assertEquals("6:05", v.findViewById<TextView>(R.id.widget_total).text.toString())
        val small =
            render(
                playerViews(app, false, sample.copy(playing = true), mapOf("Back" to "15")),
                248,
                128,
                "small",
                25,
            )
        assertEquals("Pause", small.findViewById<View>(R.id.widget_toggle).contentDescription)
        assertEquals("15", small.findViewById<TextView>(R.id.widget_back_text).text.toString())
        assertTrue(small.findViewById<View>(R.id.widget_toggle).isClickable)
        assertTrue(small.findViewById<View>(R.id.widget_next).isClickable)
        assertTrue(small.findViewById<View>(R.id.widget_prev).isClickable)
        assertTrue(small.findViewById<TextView>(R.id.widget_show).height >= 12 * scale)
    }

    @Test
    fun miniAndEmptyState() {
        val v = render(playerViews(app, true, sample, emptyMap()), 340, 68, "mini", 30)
        assertEquals(
            sample.episode!!.title,
            v.findViewById<TextView>(R.id.widget_title).text.toString(),
        )
        assertTrue(v.findViewById<View>(R.id.widget_toggle).isClickable)
        val empty = render(playerViews(app, true, Now(), emptyMap()), 228, 52, "empty", 26)
        empty.findViewById<View>(R.id.widget_toggle).performClick()
        assertEquals(Destination.EXPLORE, shadowOf(app).nextStartedActivity.widgetDestination())
    }

    @Test
    fun fourDeepLinks() {
        val v = render(shortcuts(app), 160, 160, "shortcuts", 28)
        render(shortcuts(app), 118, 118, "compact", 28)
        for ((id, target) in
            mapOf(
                R.id.widget_library to Destination.LIBRARY,
                R.id.widget_queue to Destination.QUEUE,
                R.id.widget_offline to Destination.DOWNLOADS,
                R.id.widget_explore to Destination.EXPLORE,
            )) {
            assertTrue(v.findViewById<View>(id).performClick())
            assertEquals(target, shadowOf(app).nextStartedActivity.widgetDestination())
        }
    }

    @Test
    fun transportRespectsSettingsAndBounds() {
        assertEquals(134000L, skipTarget(sample, true, emptyMap()))
        assertEquals(159000L, skipTarget(sample, false, mapOf("Forward" to "15")))
        assertEquals(0L, skipTarget(sample.copy(position = 2000), true, emptyMap()))
        assertEquals(365000L, skipTarget(sample.copy(position = 364000), false, emptyMap()))
    }
}
