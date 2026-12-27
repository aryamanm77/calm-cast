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
        await("Play all 1000")
        text("Shadowing Practice").assertIsDisplayed()
        text("Start listening").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    @Test
    fun shadowingSettingsAndPreviousEntry(){
        enter()
        val vm=compose.runOnUiThread { ViewModelProvider(compose.activity)[ListeningModel::class.java] }
        val rows=vm.wordIndex.value!!.rows
        compose.runOnUiThread{
            vm.sound.narration.value=Narration(rows,index=1,phase=Phase.Paused)
        }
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
        text("I can make a choice today.").assertIsDisplayed()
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
        compose.onNode(hasSetTextAction()).performTextInput("I can make a choice")
        text("make a choice").assertIsDisplayed()
        val vm =
            compose.runOnUiThread {
                ViewModelProvider(compose.activity)[ListeningModel::class.java]
            }
        val rows = vm.wordIndex.value!!.rows
        compose.runOnUiThread {
            vm.sound.narration.value = Narration(
                rows, phase = Phase.Phrase, highlight = 2..4,
                training = PracticeMode.Guided, round = 0,
            )
            vm.sound.wordsSelected.value = true
        }
        compose.onNode(hasText("Collocation") and hasText("make a choice")).performClick()
        val word = rows.first()
        text("Listen").assertIsDisplayed()
        text("Statement").assertDoesNotExist()
        text(word.phrase).assertIsDisplayed()
        text(word.example).assertIsDisplayed().assertHasClickAction()
        text("Can you make a choice today?").assertDoesNotExist()
        val title = text(word.phrase).fetchSemanticsNode().boundsInRoot
        val sentence = text(word.example).fetchSemanticsNode().boundsInRoot
        Assert.assertTrue(title.bottom < sentence.top)
        compose.runOnUiThread {
            vm.sound.narration.value = vm.sound.narration.value.copy(
                example = true, phase = Phase.Example, stage = Stage.Sentence, highlight = null,
            )
        }
        text(word.phrase).assertIsDisplayed()
        text("Can you make a choice today?").assertDoesNotExist()
        text(word.example).assertIsDisplayed().assertHasClickAction()
        compose.runOnUiThread {
            vm.sound.narration.value = vm.sound.narration.value.copy(
                phase = Phase.Responding, stage = Stage.Response,
            )
        }
        text("Your turn").assertIsDisplayed()
        text(word.example).assertIsDisplayed()
        compose.onNodeWithContentDescription("Practice controls").performClick()
        text("Play statement").assertHasClickAction()
        text("Play phrase").assertHasClickAction()
        text("Play question").assertDoesNotExist()
        compose.onNodeWithContentDescription("Close practice controls").performClick()
        compose.onNodeWithContentDescription("Hide subtitles").performClick()
        await("Audio only")
        compose.onNodeWithContentDescription("Show subtitles").performClick()
        await(rows.first().example)
        compose.onNodeWithContentDescription("Listening preferences").performClick()
        text("Repeat").performScrollTo().assertIsDisplayed()
        text("Line spacing").performScrollTo().assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class WordStoreTest {
    @Test
    fun upgradeFromBuild21RemovesQuestionsAndKeepsSavedEntries() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<CalmCast>()
        val repo = CollocationRepository(app)
        val rows = repo.load().rows
        repo.dao.seed(rows.map { it.copy(question = "Shall we make a decision?") })
        repo.dao.toggle("make-002", FAV)
        val checkpoint = WordResume("make-001,make-002", 1, true, 1, round = 0,
            stage = "Sentence", practice = "sq:Guided Shadowing")
        repo.dao.save(checkpoint)
        val updated = repo.load()
        Assert.assertEquals(rows, updated.rows)
        Assert.assertTrue(updated.search("Shall we make a decision?").isEmpty())
        Assert.assertTrue(repo.dao.members(FAV).any { it.entry == "make-002" })
        Assert.assertEquals(checkpoint, repo.dao.resume().first())
        val previous = app.prefs.values.first()[READ_FORMAT]
        try {
            for (legacy in listOf("Question & answer", "Statement & question")) {
                app.prefs.set(READ_FORMAT, legacy)
                Assert.assertEquals(PHRASE_STATEMENT, app.prefs.values.first()[READ_FORMAT])
            }
        } finally {
            app.prefs.set(READ_FORMAT, previous ?: PHRASE_STATEMENT)
        }
    }

    @Test
    fun upgradeFromBuild13PreservesLinksAndResume() = runBlocking {
        val repo = CollocationRepository(ApplicationProvider.getApplicationContext())
        val dao = repo.dao
        val previous = kotlinx.serialization.json.Json.decodeFromString<List<Collocation>>(
            java.io.File("src/androidHost/fixtures/build13-collocations.json").readText()
        )
        Assert.assertEquals(990, previous.size)
        dao.seed(previous)
        dao.add(WordCollection("Practice later"))
        val links = listOf(
            Membership(FAV, "make-090", 10), Membership(MARK, "do-001", 15),
            Membership(QUEUE, "come-100", 20), Membership(QUEUE, "make-002", 21),
            Membership("Practice later", "go-077", 42)
        )
        dao.put(links)
        val history = RecentWord("do-001", 123456L)
        dao.heard(history)
        val saved = WordResume(previous.joinToString(",") { it.id }, 90, true, 2,
            round = 0, stage = "Sentence", practice = "Guided Shadowing")
        dao.save(saved)
        val updated = repo.load()
        Assert.assertEquals(1000, updated.rows.size)
        previous.forEach { old ->
            val current = updated.byId.getValue(old.id)
            Assert.assertEquals(old.verb, current.verb)
            Assert.assertEquals(old.id, current.id)
            Assert.assertTrue(current.question.isEmpty() && current.example.endsWith("."))
        }
        Assert.assertEquals("I would like to make a request.", updated.byId.getValue("make-091").example)
        Assert.assertEquals("It is time to make a move.", updated.byId.getValue("make-100").example)
        Assert.assertEquals(links.toSet(), dao.memberships().first().toSet())
        Assert.assertEquals(listOf(history), dao.history().first())
        Assert.assertEquals(saved, dao.resume().first())
        val resumed = saved.resolve(updated.rows)
        Assert.assertEquals(previous.map { it.id }, resumed.map { it.id })
        Assert.assertEquals(updated.byId.getValue("do-001"), resumed[saved.offset])
        Assert.assertEquals(updated.rows, repo.load().rows)
    }

    @Test
    fun roomImportLinksHistoryAndResume() = runBlocking {
        val repo = CollocationRepository(ApplicationProvider.getApplicationContext())
        val index = repo.load()
        val dao = repo.dao
        val rows = index.rows
        Assert.assertEquals(1000, rows.size)
        Assert.assertEquals(99, index.categories.size)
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
        Assert.assertTrue(session.mediaMetadata.artist.toString().startsWith("1 of ${rows.size} · "))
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
