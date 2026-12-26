package app.calmcast

import android.view.WindowInsets
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import app.calmcast.audio.Now
import app.calmcast.data.Episode
import app.calmcast.ui.darkIcons
import org.junit.*
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exercise Android's window inset dispatch, including the separate Material dialog window. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36], qualifiers = "w320dp-h480dp-mdpi")
class InsetTest {
    @get:Rule(order = 0) val framework = FrameworkRule(false)

    @get:Rule(order = 1)
    val bars =
        object : TestWatcher() {
            override fun starting(description: Description) {
                // Robolectric 4.16.1's SystemUi class remains package-private.
                val type = Class.forName("org.robolectric.shadows.SystemUi")
                val ui =
                    type
                        .getDeclaredMethod("systemUiForDefaultDisplay")
                        .apply { isAccessible = true }
                        .invoke(null)
                fun preset(name: String) =
                    type.getDeclaredField(name).apply { isAccessible = true }.get(null)
                val nav =
                    if ("gesture" in description.methodName) "GESTURAL_NAVIGATION"
                    else "THREE_BUTTON_NAVIGATION"
                type.declaredMethods
                    .single { it.name == "setBehavior" && it.parameterCount == 2 }
                    .apply { isAccessible = true }
                    .invoke(ui, preset("STANDARD_STATUS_BAR"), preset(nav))
            }
        }

    @get:Rule(order = 2) val compose = createAndroidComposeRule<MainActivity>()

    private fun tag(name: String) = compose.onNodeWithTag(name, useUnmergedTree = true)

    private fun bounds(name: String) = tag(name).fetchSemanticsNode().boundsInRoot

    private fun button(name: String) = compose.onNodeWithContentDescription(name)

    private fun text(name: String) = compose.onNodeWithText(name)

    @Test fun gesturePlayer() = player(24)

    @Test fun threeButtonPlayer() = player(48)

    private fun start(bottom: Int) {
        compose.waitUntil(60000) {
            compose.onAllNodesWithTag("App viewport").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty())
            text("Skip").performClick()
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val system = view.rootWindowInsets.getInsets(WindowInsets.Type.systemBars())
        val frame = bounds("App viewport")
        println(
            "API ${android.os.Build.VERSION.SDK_INT} Device ${view.width}x${view.height}, bars $system, safe viewport $frame"
        )
        Assert.assertEquals(24, system.top)
        if (view.width > view.height && bottom == 48 && system.bottom == 0) {
            Assert.assertEquals(42, system.left + system.right)
        } else Assert.assertEquals(bottom, system.bottom)
        Assert.assertEquals(system.left.toFloat(), frame.left, 1f)
        Assert.assertEquals(view.width.toFloat() - system.right, frame.right, 1f)
        Assert.assertEquals(24f, frame.top, 1f)
        Assert.assertEquals(view.height.toFloat() - system.bottom, frame.bottom, 1f)
        Assert.assertTrue(text("Home").fetchSemanticsNode().boundsInRoot.bottom <= frame.bottom)
        Assert.assertFalse(darkIcons(Color.Black))
        Assert.assertTrue(darkIcons(Color.White))
    }

    private fun checkSheet(last: String, close: String) {
        compose.waitForIdle()
        val frame = bounds("App viewport")
        val header = bounds("Sheet header")
        val handle = bounds("Sheet handle")
        val body = bounds("Sheet body")
        val closeRect = button(close).fetchSemanticsNode().boundsInRoot
        println("$close before drag: $frame, $handle, $header, $body, $closeRect")
        Assert.assertTrue(handle.top >= frame.top && handle.height > 0)
        Assert.assertTrue(header.top >= handle.bottom && header.height >= 48)
        Assert.assertTrue(body.top >= header.bottom && body.bottom <= frame.bottom + 1)
        Assert.assertTrue(header.left >= frame.left && header.right <= frame.right)
        Assert.assertTrue(closeRect.left >= frame.left && closeRect.right <= frame.right)
        Assert.assertTrue(closeRect.top >= frame.top && closeRect.height >= 48)
        // Pull slightly away from the expanded anchor, then drag back up.
        tag("Sheet header").performTouchInput {
            down(center)
            moveBy(Offset(0f, 36f), 160)
            moveBy(Offset(0f, -96f), 160)
            up()
        }
        compose.waitForIdle()
        val lastInSheet = compose.onNode(hasText(last) and hasAnyAncestor(hasTestTag("Sheet body")))
        lastInSheet.performScrollTo().assertIsDisplayed()
        compose.waitForIdle()
        val item = lastInSheet.fetchSemanticsNode().boundsInRoot
        println("$last after scroll: $item")
        Assert.assertEquals(header, bounds("Sheet header"))
        Assert.assertEquals(handle, bounds("Sheet handle"))
        Assert.assertTrue(
            item.bottom <= frame.bottom + 1 && item.top >= header.bottom && item.height > 0
        )
        button(close).assertIsDisplayed()
    }

    private fun player(bottom: Int) {
        start(bottom)
        val vm =
            compose.runOnUiThread {
                ViewModelProvider(compose.activity)[ListeningModel::class.java]
            }
        val episode =
            Episode(
                "insets",
                "radio",
                "1",
                "Room for captions",
                "Radio",
                "Station",
                "https://example.org/a.mp3",
            )
        vm.sound.now.value = Now(episode, total = 90000)
        compose.waitUntil(15000) {
            compose.onAllNodesWithText(episode.title).fetchSemanticsNodes().isNotEmpty()
        }
        text(episode.title).performClick()
        button("Player options").performClick()
        checkSheet("Episode options", "Close player options")
        text("Episode options").performClick()
        checkSheet("New collection", "Close episode options")
        text("New collection").performClick()
        val dialog = bounds("Dialog card")
        val frame = bounds("App viewport")
        Assert.assertTrue(dialog.top >= frame.top && dialog.bottom <= frame.bottom)
        text("Cancel").performClick()
        button("Close episode options").performClick()
        button("Player options").performClick()
        text("Subtitle settings").performScrollTo().performClick()
        checkSheet("On-device subtitles", "Close player options")
        button("Close player options").performClick()
        button("Player options").assertIsDisplayed()
        button("Player options").performClick()
        compose
            .onNode(hasText("Generate subtitles") and hasAnyAncestor(hasTestTag("Sheet body")))
            .performScrollTo()
            .performClick()
        text("English is built in").assertExists()
        text("Generate on device").performScrollTo().assertIsDisplayed()
        vm.sound.now.value = Now()
    }

    @Test fun threeButtonFilters() = filters(48)

    @Test fun gestureFilters() = filters(24)

    @Test @Config(qualifiers = "w480dp-h320dp-land-mdpi") fun gestureLandscape() = player(24)

    @Test @Config(qualifiers = "w480dp-h320dp-land-mdpi") fun threeButtonLandscape() = player(48)

    private fun filters(bottom: Int) {
        start(bottom)
        text("Explore").performClick()
        text("Sort & filter").performScrollTo().performClick()
        checkSheet("Reset filters", "Close sort & filter")
        button("Close sort & filter").performClick()
        button("Close sort & filter").assertDoesNotExist()
        text("Sort & filter").assertIsDisplayed()
    }
}
