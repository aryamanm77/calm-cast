package app.calmcast

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import app.calmcast.audio.*
import app.calmcast.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36], qualifiers = "w360dp-h640dp-mdpi")
class CollocationHostTest {
    @get:Rule(order = 0) val framework = FrameworkRule(false)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    private fun text(s: String) = compose.onNodeWithText(s)

    private fun await(s: String) =
        compose.waitUntil(60000) {
            compose.onAllNodesWithText(s).fetchSemanticsNodes().isNotEmpty()
        }

    private fun enter() {
        compose.waitUntil(60000) {
            compose.onAllNodesWithTag("App viewport").fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty())
            text("Skip").performClick()
        text("Collocation").performClick()
        await("Start listening")
    }

    @Test
    fun shadowingSettingsAndPreviousEntry(){
        enter()
        val vm=compose.runOnUiThread { ViewModelProvider(compose.activity)[ListeningModel::class.java] }
        val rows=vm.wordIndex.value!!.rows
        compose.runOnUiThread{
            vm.sound.narration.value=Narration(rows,index=1,phase=Phase.Paused)
        }
        text("Shadowing Practice").assertIsDisplayed().assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(96f)).assertWidthIsAtLeast(androidx.compose.ui.unit.Dp(300f)).performClick()
        await("Guided Shadowing")
        text("Practise previous collocation").assertExists()
        text("make a choice").assertExists()
        text("Guided Shadowing").performClick()
        text("Slow and clear").performScrollTo().performClick()
        compose.waitUntil(30000){
            compose.onAllNodesWithText("Slow and clear").fetchSemanticsNodes()
            vm.settings.value?.get("Round 0")=="Off"
        }
        text("Response time (s)").performScrollTo().performClick()
        text("Manual continue").performScrollTo().performClick()
        compose.waitUntil(30000){
            compose.onAllNodesWithText("Manual continue").fetchSemanticsNodes()
            vm.settings.value?.get("Response time")=="Manual continue"
        }
    }

    @Test
    fun landingVerbAndCategory() {
        enter()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("MAKE"))
        text("MAKE").performClick()
        text("Play all").assertIsDisplayed()
        text("MAKE + Decisions and Plans").performClick()
        text("make a choice").assertIsDisplayed()
        text("You have to make a choice between the two job offers.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Options for make a choice").performClick()
        text("Add to favourites").performScrollTo().performClick()
        await("Remove from favourites")
        text("Bookmark").performScrollTo().performClick()
        await("Remove bookmark")
        text("Add to queue").performScrollTo().performClick()
        await("Remove from queue")
    }

    @Test
    fun searchAndPlayer() {
        enter()
        compose.onNodeWithContentDescription("Search collocations").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("two job offers")
        text("make a choice").assertIsDisplayed()
        val vm =
            compose.runOnUiThread {
                ViewModelProvider(compose.activity)[ListeningModel::class.java]
            }
        val rows = vm.wordIndex.value!!.rows
        compose.runOnUiThread {
            vm.sound.narration.value = Narration(rows, phase = Phase.Phrase, highlight = 0..3)
            vm.sound.wordsSelected.value = true
        }
        compose.onNode(hasText("Collocation") and hasText("make a choice")).performClick()
        text(rows.first().phrase).assertIsDisplayed()
        compose.runOnUiThread {
            vm.sound.narration.value = Narration(rows, example = true, phase = Phase.Example)
        }
        text(rows.first().example).assertIsDisplayed()
        compose.onNodeWithContentDescription("Hide subtitles").performClick()
        await("Audio only")
        compose.onNodeWithContentDescription("Show subtitles").performClick()
        await(rows.first().phrase)
        compose.onNodeWithContentDescription("Listening preferences").performClick()
        text("Repeat").performScrollTo().assertIsDisplayed()
        text("Line spacing").performScrollTo().assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class WordStoreTest {
    @Test
    fun roomImportLinksHistoryAndResume() = runBlocking {
        val repo = CollocationRepository(ApplicationProvider.getApplicationContext())
        val index = repo.load()
        val dao = repo.dao
        val rows = index.rows
        Assert.assertEquals(990, rows.size)
        Assert.assertEquals(98, index.categories.size)
        val first = rows.first().id
        val second = rows[1].id
        val list = WordCollection("Evening")
        dao.add(list)
        for (key in fixedLists + list.name) dao.toggle(first, key)
        dao.put(listOf(Membership(QUEUE, second, Long.MAX_VALUE)))
        dao.swap(second, -1)
        val member = dao.members(QUEUE).first()
        Assert.assertEquals(second, member.entry)
        dao.remove(member)
        Assert.assertEquals(first, dao.members(QUEUE).single().entry)
        dao.put(listOf(member))
        dao.heard(RecentWord(first))
        dao.save(WordResume(rows.joinToString(",") { it.id }, 5, true, 2))
        Assert.assertEquals(rows, repo.load().rows)
        val resume = dao.resume().first()!!
        Assert.assertTrue(resume.example)
        Assert.assertEquals(rows, resume.resolve(rows))
        Assert.assertEquals(5, resume.offset)
        Assert.assertEquals(5, dao.memberships().first().size)
        dao.delete(list)
        Assert.assertEquals(4, dao.memberships().first().size)
        val heard = dao.history().first().single()
        dao.forget(heard)
        Assert.assertTrue(dao.history().first().isEmpty())
        dao.heard(heard)
        dao.clearHistory()
        Assert.assertTrue(dao.history().first().isEmpty())
    }

    @Test
    fun mediaCommandsAndLifecycle() {
        val state = MutableStateFlow(Narration())
        val voice = TestVoice()
        val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        var podcastPlaying = true
        val reader =
            CollocationReader(state, voice, scope, { 100L }, { podcastPlaying = false }, {}, {})
        val session = WordSession(state, reader)
        session.refresh()
        val rows =
            ApplicationProvider.getApplicationContext<CalmCast>()
                .assets
                .open("collocation/v1.json")
                .bufferedReader()
                .use { decodeWords(it.readText()) }
        reader.play(rows)
        voice.begin()
        session.refresh()
        Assert.assertFalse(podcastPlaying)
        Assert.assertTrue(session.isPlaying)
        Assert.assertEquals(rows[0].phrase, session.mediaMetadata.title)
        session.seekToNextMediaItem()
        Assert.assertEquals(1, state.value.index)
        session.seekToPreviousMediaItem()
        Assert.assertEquals(0, state.value.index)
        session.pause()
        Assert.assertEquals(Phase.Paused, state.value.phase)
        session.play()
        Assert.assertTrue(state.value.active)
        voice.lost()
        session.refresh()
        Assert.assertFalse(session.isPlaying)
        reader.close()
        session.refresh()
        session.release()
        scope.cancel()
        Assert.assertTrue(voice.released)
    }
}
