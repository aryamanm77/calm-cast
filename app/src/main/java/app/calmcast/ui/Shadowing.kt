package app.calmcast.ui

import app.calmcast.codes.*

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.calmcast.audio.*
import app.calmcast.data.*

internal const val SHADOW = "Shadowing Practice"

@Composable
internal fun PracticeOptions() {
    val vm = VM.current
    val p = Pref.current
    val coaching = Coaching.from(p)
    var custom by rememberSaveable { mutableStateOf(false) }
    Pick("Practice mode", PracticeMode.entries.map { it.title }, coaching.mode.title, "Practice mode")
    if (coaching.enabled) {
        Text(
            if ((p[READ_FORMAT] ?: PHRASE_STATEMENT) == PHRASE_STATEMENT)
                when (coaching.mode) {
                    PracticeMode.Guided, PracticeMode.Continuous ->
                        "Listen to the phrase and statement. Speak during your turn. Each selected round repeats the pair."
                    PracticeMode.Together -> "Speak along with the phrase and statement."
                    else -> "Repeat the phrase during the first pause and the statement during the second."
                }
            else when (coaching.mode) {
                PracticeMode.Together ->
                    "Speak along with the voice. The next line follows without a response cue."
                PracticeMode.Echo -> "Repeat the phrase, then repeat the example."
                PracticeMode.Continuous ->
                    "Repeat each round aloud. Your group starts again after the last entry."
                PracticeMode.Guided ->
                    "Listen to the phrase and example. Repeat the example in each selected round."
                else -> "Listen, then repeat aloud during your turn."
            },
            style = style.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        if (coaching.mode in listOf(PracticeMode.Guided, PracticeMode.Continuous)) {
            Section("Speaking rounds")
            roundNames.forEachIndexed { i, title ->
                val on = i in coaching.rounds
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            if (on && coaching.rounds.size == 1)
                                vm.message("Keep one round selected or choose Listening.")
                            else vm.set("Round $i", if (on) "Off" else "On")
                        }
                        .heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, Modifier.weight(1f))
                    Small(listOf("0.75×", "1.0×", "1.10×")[i], Modifier.padding(end = 12.dp))
                    Checkbox(on, null)
                }
            }
        }
        Toggle("Spoken guidance", true)
        if (coaching.mode != PracticeMode.Together) {
            Pick(
                "Response time",
                listOf("Automatic", "3", "5", "8", "10", "15", "Custom", "Manual continue"),
                "Automatic",
                "Response time (s)",
            )
            if (coaching.response == "Custom")
                ItemAction("Custom seconds", value = coaching.custom.toString()) { custom = true }
            if (coaching.response == "Automatic")
                Small("Longer lines give you more time to speak.", lines = 3)
        }
        Pick(
            "Practice speed",
            listOf(
                "By round",
                "0.50",
                "0.65",
                "0.75",
                "0.85",
                "0.90",
                "1.0",
                "1.10",
                "1.25",
                "1.50",
                "2.0",
            ),
            "By round",
            "Practice speed",
        )
    }
    Section("Player")
    Pick("Studio", listOf("Off", "Warm studio", "Still studio"), "Off", "Background")
    if (p["Studio"] in listOf("Warm studio", "Still studio"))
        Pick("Studio dim", listOf("35", "50", "65", "80", "90"), "65", "Dimming (%)")
    Toggle("Sentence context")
    Toggle("Distraction-free view")
    if (custom) {
        var value by rememberSaveable { mutableStateOf(coaching.custom.toString()) }
        CalmDialog(
            { custom = false },
            { Text("Response time") },
            {
                OutlinedTextField(
                    value,
                    { value = it.filter(Char::isDigit).take(3) },
                    colors = fieldInk(),
                    label = { Text("Seconds (1–120)") },
                    singleLine = true,
                )
            },
            {
                TextButton(
                    {
                        vm.set("Custom seconds", value)
                        custom = false
                    },
                    enabled = (value.toIntOrNull() ?: 0) in 1..120,
                ) {
                    Text("Save")
                }
            },
            { TextButton({ custom = false }) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun PracticeStart(index: WordIndex, open: () -> Unit) {
    val vm = VM.current
    val nav = Nav.current
    val n by vm.sound.narration.collectAsStateWithLifecycle()
    val resume = watch(vm.words.dao, null as WordResume?) { vm.words.dao.resume() }
    val saved = remember(resume) { resume?.resolve(index.rows).orEmpty() }
    val rows = if (n.item != null) n.list else saved
    val at = if (n.item != null) n.index else resume?.offset ?: 0
    val config = Coaching.from(Pref.current)
    Surface(color = colors.surfaceContainerHigh, shape = Finish.panel) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ItemAction(
                config.mode.title,
                Symbols.Headphones,
                detail = if ((Pref.current[READ_FORMAT] ?: PHRASE_STATEMENT) == PHRASE_STATEMENT)
                    when {
                        !config.allowsResponse -> "Phrase & statement · 2 seconds to repeat"
                        config.response == "Automatic" -> "Phrase & statement · Automatic pauses"
                        config.response == "Manual continue" -> "Phrase & statement · Manual continue"
                        else -> "Phrase & statement · ${config.interval(0) / 1000} seconds to repeat"
                    } else "Rounds, response time and studio",
            ) {
                open()
            }
            rows.getOrNull(at)?.let { word ->
                ItemAction("Resume practice", Symbols.PlayArrow, detail = word.phrase) {
                    vm.controlWords {
                        if (n.item != null) {
                            if (!n.active && n.phase != Phase.Waiting) toggle()
                        } else restore(rows, resume!!)
                        nav.go("wordPlayer")
                    }
                }
            }
            rows.getOrNull(at - 1)?.let { previous ->
                ItemAction(
                    "Practise previous collocation",
                    Symbols.SkipPrevious,
                    detail = previous.phrase,
                ) {
                    vm.controlWords {
                        play(rows, at - 1)
                        nav.go("wordPlayer")
                    }
                }
            }
            PrimaryButton(
                {
                    vm.controlWords {
                        play(index.rows)
                        nav.go("wordPlayer")
                    }
                },
                Modifier.fillMaxWidth().heightIn(min = 60.dp),
            ) {
                Text("Play all ${index.rows.size}")
            }
        }
    }
}

@Composable
internal fun RoundBar(n: Narration, open: () -> Unit) {
    val vm = VM.current
    val message =
        when {
            n.phase == Phase.Finished -> "Finished"
            n.phase == Phase.Paused -> "Paused"
            n.paired && (n.stage == Stage.Cue || n.phase in listOf(Phase.PhrasePause, Phase.Responding, Phase.Waiting)) -> "Your turn"
            n.phase == Phase.Waiting ||
                n.phase == Phase.Responding && n.training != PracticeMode.Together -> "Your turn"
            n.training == PracticeMode.Together -> "Speak along"
            n.round > 0 && n.training in listOf(PracticeMode.Guided, PracticeMode.Continuous) ->
                "Listen again"
            else -> "Listen"
        }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).clickable(onClick = open)) {
            val response = n.phase == Phase.Waiting || n.phase == Phase.Responding
            Text(message, color = tone(if (response) colors.onSurface else colors.primary),
                style = style.titleMedium)
            Small(roundNames[n.round], lines = 1)
        }
        if (n.phase == Phase.Waiting || n.phase == Phase.Responding || (n.paired && n.phase == Phase.PhrasePause))
            TextButton({ vm.controlWords { proceed() } }) { Text("Continue") }
        Action(Symbols.MoreHoriz, "Practice controls", onClick = open)
    }
}

@Composable
internal fun RoundControls(n: Narration, dismiss: () -> Unit) {
    val vm = VM.current
    fun act(action: CollocationPlaybackController.() -> Unit) {
        vm.controlWords(action)
        dismiss()
    }
    if (n.index > 0)
        ItemAction(
            "Practise previous collocation",
            Symbols.SkipPrevious,
            detail = n.list[n.index - 1].phrase,
        ) {
            act { previousPractice() }
        }
    if (n.paired) {
        ItemAction("Play phrase", Symbols.Replay) { act { repeatLine(false) } }
        ItemAction("Play statement", Symbols.Replay) { act { repeatLine(true) } }
        ItemAction("Repeat both lines", Symbols.Replay) { act { repeatRound() } }
        ItemAction("Repeat this pair on a loop", Symbols.Replay) {
            vm.set("Words Repeat", "One")
            act { repeatRound() }
        }
        ItemAction("Turn off pair looping", Symbols.RepeatOne) {
            vm.set("Words Repeat", "Off")
            dismiss()
        }
    } else {
        ItemAction("Repeat phrase", Symbols.Replay) { act { repeatLine(false) } }
        ItemAction("Repeat sentence", Symbols.Replay) { act { repeatLine(true) } }
        ItemAction("Repeat round", Symbols.RepeatOne) { act { repeatRound() } }
    }
    ItemAction("Share Code", Symbols.GraphicEq, detail = "Share this practice list") {
        dismiss()
        vm.shareCode { practiceCard(n.list) }
    }
    ItemAction("Skip round", Symbols.SkipNext) { act { skipRound() } }
    ItemAction("Stop practice", Symbols.Close) {
        act { pause() }
        vm.sound.service?.usePodcast()
    }
    PracticeOptions()
}
