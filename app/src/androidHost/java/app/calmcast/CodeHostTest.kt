package app.calmcast

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import app.calmcast.codes.*
import app.calmcast.data.*
import java.io.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],qualifiers="w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CodeHostTest {
    @get:Rule(order=0) val framework=FrameworkRule(false)
    @get:Rule(order=1) val ui=createAndroidComposeRule<MainActivity>()
    private fun await(s:String) {
        try {
            ui.waitUntil(60000){ ui.onAllNodesWithText(s).fetchSemanticsNodes().isNotEmpty() }
        } catch (timeout: Throwable) {
            screen("failed-code-route")
            throw AssertionError("Missing $s\n" + ui.onRoot().printToString(), timeout)
        }
    }
    private fun text(s:String)=ui.onNodeWithText(s)
    private fun icon(s:String)=ui.onNodeWithContentDescription(s)
    private fun enter():ListeningModel {
        ui.waitUntil(60000){ ui.onAllNodesWithTag("App viewport").fetchSemanticsNodes().isNotEmpty() }
        if(ui.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty()) text("Skip").performClick()
        await("Collocation")
        return ui.runOnUiThread { ViewModelProvider(ui.activity)[ListeningModel::class.java] }
    }
    private fun capture(name:String, bitmap:Bitmap) {
        val dir=System.getenv("CALMCAST_SHOTS") ?: return
        File(dir,"$name.png").outputStream().use{ bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
    }

    private fun screen(name:String) {
        ui.waitForIdle()
        val bmp=ui.runOnUiThread {
            val root=ui.activity.window.decorView
            Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888).apply {
                val canvas=Canvas(this)
                root.draw(canvas)
                android.view.inspector.WindowInspector.getGlobalWindowViews().filter { it!==root && it.isShown }
                    .forEach { it.draw(canvas) }
            }
        }
        capture(name,bmp)
    }

    @Test fun offlineExportGalleryAndCompression() {
        val app=ApplicationProvider.getApplicationContext<CalmCast>()
        val rows=decodeWords(app.assets.open("collocation/v1.json").bufferedReader().use{it.readText()})
        val cards=listOf(wordCard(rows[1]),practiceCard(rows.take(18).reversed()),
            Card(Code(Kind.Moment,listOf("a123456789abcd99","ef834d75341ac4ad"),120000),"A quiet morning","Two minutes"))
        cards.forEachIndexed { i,card ->
            val image=runBlocking { exportCard(app,card,waveBitmap(card.code.packet())) }
            capture("wave-$i",image)
            assertEquals(card.code,readBitmap(image))
            val uri=writeImage(app,image,false)
            assertEquals("content",uri.scheme)
            assertEquals(card.code,readImage(app,uri))
            val compressed=ByteArrayOutputStream()
            Bitmap.createScaledBitmap(image,900,image.height*900/image.width,true)
                .compress(Bitmap.CompressFormat.JPEG,48,compressed)
            val decoded=BitmapFactory.decodeByteArray(compressed.toByteArray(),0,compressed.size())
            assertEquals(card.code,readBitmap(decoded))
        }
        assertThrows(IllegalArgumentException::class.java){readImage(app,Uri.parse("https://example.org/photo"))}
    }

    @Test fun permissionFallbackBackgroundAndShare() {
        val vm=enter()
        org.robolectric.Shadows.shadowOf(ui.activity.application).denyPermissions(android.Manifest.permission.CAMERA)
        icon("Scan CalmCast Code").performClick()
        await("Allow camera")
        screen("scanner")
        text("Import image").performScrollTo().assertIsDisplayed()
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        await("Allow camera")
        icon("Back").performClick()
        text("Collocation").performClick()
        await("Play all 1000")
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("MAKE"))
        text("MAKE").performClick()
        text("MAKE + Decisions and Plans").performClick()
        icon("Options for make a decision").performClick()
        text("Share Code").performScrollTo().performClick()
        await("Share image")
        ui.waitUntil(30000){vm.sharedCards.value!=null}
        assertEquals(listOf("make-002"),vm.sharedCards.value!!.code.ids)
        ui.waitUntil(30000){ui.onAllNodes(hasText("Share image") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        screen("share")
        text("Copy link").performScrollTo().performClick()
        await("CalmCast link copied")
        val link = ui.runOnUiThread {
            requireNotNull(ui.activity.getSystemService(android.content.ClipboardManager::class.java))
                .primaryClip!!.getItemAt(0).text.toString()
        }
        assertEquals(vm.sharedCards.value!!.code, Code.fromLink(link))
        icon("Close share code").performClick()
        ui.waitForIdle()
    }

    @Test fun linksRouteWithoutPlayback() {
        val vm=enter()
        val show=Podcast(hash("fixture"),"Offline show")
        val ep=Episode(hash("test"),show.id,"1","Offline episode",show.title,"Studio","https://example.org/audio",duration=125000L)
        val ep2=ep.copy(id=hash("test-2"),guid="2",title="Second episode")
        runBlocking(Dispatchers.IO){vm.dao.put(show);vm.dao.episodes(listOf(ep,ep2))}
        fun open(code:Code) {
            ui.waitForIdle()
            ui.runOnUiThread { vm.acceptIntent(Intent(Intent.ACTION_VIEW,Uri.parse(code.link()))) }
        }
        open(Code(Kind.Word,listOf("make-002")))
        await("We will make a decision.")
        text("Start practice").assertHasClickAction()
        assertFalse(vm.sound.narration.value.active)
        open(Code(Kind.Practice,listOf("make-003","make-001")))
        await("2 phrases  ·  Shadowing practice")
        text("We made a plan for Saturday.").assertExists()
        open(Code(Kind.Verb,listOf("make-001")))
        await("MAKE")
        open(Code(Kind.Category,listOf("make-001")))
        await("MAKE + Decisions and Plans")
        await("I can make a choice today.")
        open(Code(Kind.Episode,listOf(show.id.take(16),ep.id.take(16))))
        await("Play episode")
        open(Code(Kind.Moment,listOf(show.id.take(16),ep.id.take(16)),62000))
        await("Play from 1:02")
        text("Offline episode").assertIsDisplayed()
        assertFalse(vm.sound.now.value.playing)
        open(Code(Kind.Playlist,listOf(ep.id.take(16),ep2.id.take(16))))
        await("Shared episodes")
        text("Second episode").assertExists()
        open(Code(Kind.Show,listOf(show.id.take(16))))
        await("Offline show")
        ui.runOnUiThread {vm.acceptIntent(Intent(Intent.ACTION_VIEW,Uri.parse("calmcast://code/v1/invalid")))}
        await("Scan another code")
        assertFalse(vm.sound.now.value.playing)
    }
}
