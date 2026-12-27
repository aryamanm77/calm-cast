package app.calmcast

import android.graphics.Bitmap
import androidx.compose.ui.graphics.luminance
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import app.calmcast.audio.*
import app.calmcast.data.*
import java.io.File
import kotlinx.coroutines.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Set CALMCAST_SHOTS to an existing output directory to export native Android renders. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderAudit {
    @get:Rule(order = 0) val framework = FrameworkRule(false)
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()
    private fun text(label: String) = ui.onNodeWithText(label)
    private fun icon(label: String) = ui.onNodeWithContentDescription(label)
    private fun await(label: String) = ui.waitUntil(30000) {
        ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    }
    private fun capture(name: String) {
        ui.waitForIdle()
        val dir = File(requireNotNull(System.getenv("CALMCAST_SHOTS")))
        val nodes = ui.onAllNodes(SemanticsMatcher("visible") { it.boundsInRoot.height > 0 }, true)
        File(dir, "$name.txt").writeText(nodes.fetchSemanticsNodes().joinToString("\n") {
            it.boundsInRoot.toString()
        })
        val bitmap = ui.runOnUiThread {
            val root = ui.activity.window.decorView
            Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).apply {
                val canvas = Canvas(this)
                root.draw(canvas)
                WindowInspector.getGlobalWindowViews().filter { it !== root && it.isShown }.forEach {
                    it.draw(canvas)
                }
            }
        }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun renderIcons() {
        val image = ui.runOnUiThread {
            Bitmap.createBitmap(920, 1200, Bitmap.Config.ARGB_8888).apply {
                val canvas = Canvas(this)
                canvas.drawColor(0xFF101715.toInt())
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFE1EEE7.toInt()
                    textSize = 27f
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                LauncherIcon.entries.forEachIndexed { i, icon ->
                    val x = 130 + 220 * (i % 4)
                    val y = 44 + 230 * (i / 4)
                    requireNotNull(ui.activity.getDrawable(icon.artwork)).apply {
                        setBounds(x - 79, y, x + 79, y + 158)
                        draw(canvas)
                    }
                    canvas.drawText(icon.title, x.toFloat(), y + 194f, paint)
                }
            }
        }
        File(requireNotNull(System.getenv("CALMCAST_SHOTS")), "all-icons.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun preview(name: String, layout: Int, width: Int, height: Int, radius: Float) {
        val image = ui.runOnUiThread {
            val view = ui.activity.layoutInflater.inflate(layout, null)
            fun exact(size: Int) = android.view.View.MeasureSpec.makeMeasureSpec(size, android.view.View.MeasureSpec.EXACTLY)
            view.measure(exact(width), exact(height))
            view.layout(0, 0, width, height)
            Bitmap.createBitmap(width * 3, height * 3, Bitmap.Config.ARGB_8888).apply {
                val canvas = Canvas(this)
                canvas.scale(3f, 3f)
                canvas.clipPath(android.graphics.Path().apply {
                    addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, android.graphics.Path.Direction.CW)
                })
                view.draw(canvas)
            }
        }
        File(requireNotNull(System.getenv("CALMCAST_SHOTS")), "widget_preview_$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun readableThemes() {
        fun ratio(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Float {
            val x = a.luminance()
            val y = b.luminance()
            return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
        }
        val report = StringBuilder("Theme,high contrast,minimum text contrast,primary button contrast\n")
        for (name in app.calmcast.ui.themes) for (high in listOf(false, true)) {
            val palette = app.calmcast.ui.staticPalette(name, high)
            val ink = listOf(palette.onSurface, palette.onSurfaceVariant, palette.primary, palette.error)
            val surfaces = listOf(palette.background, palette.surfaceContainerLow, palette.surfaceContainer,
                palette.surfaceContainerHigh, palette.surfaceContainerHighest)
            val minimum = surfaces.minOf { surface -> ink.minOf { ratio(it, surface) } }
            val button = ratio(palette.onPrimary, palette.primary)
            Assert.assertTrue("$name text $minimum button $button", minimum >= 4.5f && button >= 4.5f)
            Assert.assertTrue(ratio(palette.onPrimaryContainer, palette.primaryContainer) >= 4.5f)
            report.appendLine("$name,$high,$minimum,$button")
        }
        System.getenv("CALMCAST_SHOTS")?.let { File(it, "contrast.csv").writeText(report.toString()) }
    }

    @Test fun walkthrough() {
        Assume.assumeNotNull(System.getenv("CALMCAST_SHOTS"))
        await("Skip")
        capture("welcome")
        preview("mini", R.layout.widget_mini, 340, 68, 30f)
        preview("player", R.layout.widget_player, 340, 160, 25f)
        preview("shortcuts", R.layout.widget_shortcuts, 160, 160, 28f)

        val vm = ui.runOnUiThread { ViewModelProvider(ui.activity)[ListeningModel::class.java] }
        val episode = Episode("audit", "local", "1", "A quieter start to the day", "Everyday English", "Studio", "https://example.org/test.mp3", duration = 360000)
        runBlocking(Dispatchers.IO) {
            vm.dao.put(Podcast("local", episode.show, "Studio"))
            vm.dao.episodes(listOf(episode))
            vm.dao.transcript(Transcript("audit", "Publisher"))
            vm.dao.lines(listOf(
                TranscriptSegment("audit", 0, 62000, "Take a moment to listen."),
                TranscriptSegment("audit", 62000, 68000, "What can you hear outside your window?"),
                TranscriptSegment("audit", 68000, 74000, "Perhaps the first birds of the day."),
            ))
        }
        text("Skip").performClick()
        await("START LISTENING")
        capture("home")
        icon("Breathing exercise").performClick()
        capture("breathing")
        text("Skip").performClick()
        text("Explore").performClick()
        await("Episodes")
        await(episode.title)
        capture("explore")
        text("Sort & filter").performScrollTo().performClick()
        capture("filters")
        icon("Close sort & filter").performClick()
        text("Library").performClick()
        capture("library")
        text("Downloads").performClick()
        capture("shelf")
        text("Settings").performClick()
        capture("settings")
        text("Appearance").performClick()
        capture("appearance")
        text("App icon").performClick()
        await("Keep one icon")
        capture("app-icons")
        renderIcons()
        text("Vinyl").performClick()
        text("Apply").performClick()
        await("Vinyl")
        ui.waitUntil(15000) {
            ui.onAllNodesWithText("Keep one icon").fetchSemanticsNodes().isEmpty()
        }
        text("App icon").performClick()
        text("Automatic").performClick()
        text("Apply").performClick()
        ui.waitUntil(15000) {
            ui.onAllNodesWithText("Keep one icon").fetchSemanticsNodes().isEmpty()
        }
        await("Automatic · Original")
        text("Theme").performClick()
        capture("dialog")
        text("Cancel").performClick()
        for (theme in app.calmcast.ui.themes.drop(1) + "CalmCast") {
            ui.runOnUiThread { vm.set("Theme", theme) }
            await(theme)
            capture("theme-" + theme.replace(" ", "-"))
        }
        text("High contrast").performClick()
        capture("contrast")
        text("High contrast").performClick()
        text("Reduced motion").performClick()
        ui.runOnUiThread { vm.set("Text scale", "1.3") }
        await("1.3")
        capture("large-type")
        ui.runOnUiThread { vm.set("Text scale", "1.0") }
        await("1.0")
        text("Reduced motion").performClick()
        icon("Back").performClick()
        text("Privacy").performScrollTo().performClick()
        text("Private check-ins").performScrollTo().performClick()
        capture("moods")
        text("Collocation").performClick()
        await("Play all 1000")
        await("Guided Shadowing")
        capture("collocation")
        capture("practice")
        text("Guided Shadowing").performClick()
        capture("rounds")
        icon("Close shadowing practice").performClick()
        ui.waitForIdle()
        val rows = vm.wordIndex.value!!.rows
        val decision = rows.indexOfFirst { it.id == "make-002" }
        val row = rows[decision]
        val speaking = Narration(
            rows, index = decision, example = true, phase = Phase.Example,
            training = PracticeMode.Guided, stage = Stage.Sentence, round = 0,
        )
        vm.sound.narration.value = speaking
        vm.sound.wordsSelected.value = true
        await(row.phrase)
        ui.onNode(hasText("Collocation") and hasText(row.phrase)).performClick()
        await(row.example)
        capture("listening")
        vm.sound.narration.value = speaking.copy(highlight = 8..11)
        await(row.example)
        capture("statement")
        vm.sound.narration.value = speaking.copy(phase = Phase.Preparing)
        ui.waitForIdle()
        ui.onNodeWithText("Preparing voice", substring = true).assertDoesNotExist()
        capture("preparing")
        vm.sound.narration.value = speaking.copy(phase = Phase.Responding, stage = Stage.Response)
        capture("response")
        ui.runOnUiThread { vm.set("Studio", "Warm studio") }
        ui.waitUntil(10000) {
            ui.onAllNodesWithText("Collocation").fetchSemanticsNodes()
            vm.settings.value?.get("Studio") == "Warm studio"
        }
        capture("studio")
        ui.runOnUiThread { vm.set("Studio", "Off") }
        vm.sound.narration.value = speaking.copy(phase = Phase.Paused)
        capture("paused")
        icon("Listening preferences").performClick()
        capture("listening-preferences")
        icon("Close listening preferences").performClick()

        icon("Minimise player").performClick()
        vm.sound.wordsSelected.value = false
        vm.sound.now.value = Now(episode, position = 65000, total = 360000)
        await(episode.title)
        text(episode.title).performClick()
        await("What can you hear outside your window?")
        capture("player")
        icon("Player options").performClick()
        capture("sheet")
        text("Ambient sound").performScrollTo().performClick()
        capture("ambient")
        icon("Back to player options").performClick()
        text("Full transcript").performScrollTo().performClick()
        await("What can you hear outside your window?")
        capture("transcript")
        icon("Back").performClick()
        icon("Player options").performClick()
        text("Generate subtitles").performScrollTo().performClick()
        await("Timed text is already available.")
        capture("model")
        icon("Back").performClick()
        text(episode.title).performClick()
        await("Follow")
        ui.waitUntil(10000) { ui.onAllNodesWithText(episode.title).fetchSemanticsNodes().size == 2 }
        capture("show")
    }
}
