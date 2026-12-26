package app.calmcast

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.*
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.calmcast.data.*
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    @get:Rule(order = 0) val framework = FrameworkRule(false)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun navigationAndAccessibility() {
        compose.waitUntil(90000) {
            compose.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Explore").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithText("Skip").performClick()
        compose.onNodeWithText("Explore").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("conversation")
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Favourite episodes").assertExists()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Appearance").performClick()
        compose.onNodeWithText("Theme").performClick()
        compose.onNodeWithText("Forest Calm").performClick()
        compose.waitUntil(10000) {
            compose.onAllNodesWithText("Forest Calm", useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText("Forest Calm", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithContentDescription("Breathing exercise").performClick()
        compose.onNodeWithText("Start").performClick()
        compose.onNodeWithText("Pause").performClick()
    }
    @Test
    fun focusedPlayerAndNamedOptions() {
        compose.waitUntil(90000) {
            compose.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Explore").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithText("Skip").performClick()
        val vm = compose.runOnUiThread {
            androidx.lifecycle.ViewModelProvider(compose.activity)[ListeningModel::class.java]
        }
        val episode = Episode("reader-test", "p", "read", "Subtitle layout test", "Nature",
            "Radio", "https://example.org/test.mp3")
        val original = vm.sound.now.value
        val current = "A quiet walk in the garden"
        runBlocking {
            vm.dao.transcript(Transcript(episode.id, "publisher"))
            vm.dao.lines(listOf(
                TranscriptSegment(episode.id, 0, 1000, "A new morning"),
                TranscriptSegment(episode.id, 1000, 5200, current),
                TranscriptSegment(episode.id, 5200, 8000, "Look at the trees")
            ))
        }
        try {
            vm.sound.now.value = app.calmcast.audio.Now(episode, position = 1250, total = 60000)
            compose.waitUntil(15000) { compose.onAllNodesWithText(episode.title, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(episode.title).performClick()
            compose.waitUntil(15000) { compose.onAllNodesWithText(current).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(current).assertIsDisplayed()
            val subtitles = compose.onNodeWithTag("Subtitle area").fetchSemanticsNode().boundsInRoot
            val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
            Assert.assertTrue("Subtitle area $subtitles in $root", subtitles.height > root.height * .30f)
            compose.onNodeWithText("Playback speed").assertDoesNotExist()
            compose.onNodeWithContentDescription("Player options").performClick()
            compose.onNodeWithText("Full transcript").assertExists()
            compose.onNodeWithText("Generate subtitles").assertExists()
            compose.onNodeWithText("Queue & chapters").performScrollTo().performClick()
            compose.onNodeWithText("Repeat episode").assertExists()
            compose.onNodeWithContentDescription("Back to player options").performClick()
            compose.onNodeWithText("Subtitle settings").performClick()
            compose.onNodeWithText("Subtitle size").assertExists()
            compose.onNodeWithContentDescription("Close player options").performClick()
            compose.onNodeWithText(current).assertIsDisplayed()
        } finally {
            vm.sound.now.value = original
            runBlocking { vm.dao.dropTranscript(episode.id) }
        }
    }

}

@RunWith(AndroidJUnit4::class)
class StorageTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    private fun open() =
        Room.databaseBuilder(app, LibraryDb::class.java, "test-library.db")
            .addMigrations(LibraryDb.migration)
            .build()

    @Test
    fun persistenceAndFts() = runBlocking {
        app.deleteDatabase("test-library.db")
        var db = open()
        val e =
            Episode(
                "one",
                "p",
                "1",
                "Gardens",
                "Nature",
                "Radio",
                "https://example.org/1.mp3",
                topics = "Nature",
            )
        db.store().apply {
            put(Podcast("p", "Nature"))
            episodes(listOf(e))
            episodes(listOf(e))
            save(PlaybackProgress(e.id, 2250, 120000))
            star(Favourite(e.id))
            transcript(Transcript(e.id, "publisher"))
            lines(listOf(TranscriptSegment(e.id, 100, 3400, "listen gently")))
        }
        db.close()
        db = open()
        val dao = db.store()
        Assert.assertEquals(2250L, dao.progress(e.id)!!.position)
        Assert.assertEquals(1, dao.stars().first().size)
        Assert.assertEquals(
            e,
            dao.browse(Filter(text = "gent", topic = "Nature", subtitles = true).sql())
                .first()
                .single(),
        )
        Assert.assertEquals(
            e,
            dao.browse(Filter(text = "gard", shelf = "For you").sql(mapOf("Topics" to "Nature")))
                .first()
                .single(),
        )
        Assert.assertEquals(1, dao.count("p").first())
        db.close()
        app.deleteDatabase("test-library.db")
        Unit
    }

    @Test
    fun migrationAndEviction() {
        val db = open()
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL("DROP TABLE Feedback")
        LibraryDb.migration.migrate(sqlite)
        sqlite.query("SELECT * FROM Feedback").use { Assert.assertEquals(0, it.count) }
        db.close()
        app.deleteDatabase("test-library.db")
        val cache =
            SimpleCache(
                File(app.cacheDir, "eviction-test"),
                LeastRecentlyUsedCacheEvictor(1024),
                StandaloneDatabaseProvider(app),
            )
        try {
            for (key in listOf("old", "new")) {
                val span = cache.startReadWrite(key, 0, 800)
                val f = cache.startFile(key, 0, 800)
                f.writeBytes(ByteArray(800))
                cache.commitFile(f, 800)
                cache.releaseHoleSpan(span)
            }
            Assert.assertTrue(cache.cacheSpace <= 1024)
            Assert.assertTrue(cache.isCached("new", 0, 800))
        } finally {
            cache.release()
        }
    }
}
