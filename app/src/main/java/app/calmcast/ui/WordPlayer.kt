package app.calmcast.ui

import android.content.Intent
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.calmcast.*
import app.calmcast.audio.*
import app.calmcast.data.*
import kotlinx.coroutines.*

@Composable
internal fun WordMini() {
    val vm = VM.current
    val nav = Nav.current
    val n by vm.sound.narration.collectAsStateWithLifecycle()
    val item = n.item ?: return
    Row(
        Modifier.background(colors.surfaceContainerHigh)
            .fillMaxWidth()
            .clickable { nav.go("wordPlayer") }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Rounded.Headphones, null, tint = colors.primary)
        Column(Modifier.weight(1f)) {
            Text(item.phrase, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Small(if (n.problem == null) "Collocation" else "Check voice settings", lines = 1)
        }
        Action(
            if (n.active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (n.active) "Pause narration" else "Play narration",
        ) {
            vm.controlWords { toggle() }
        }
        Action(Icons.Rounded.SkipNext, "Next collocation", n.index < n.list.lastIndex) {
            vm.controlWords { skip(1) }
        }
    }
}

@Composable
internal fun WordDetail(word: Collocation, dismiss: () -> Unit, start: () -> Unit) {
    val vm = VM.current
    val dao = vm.words.dao
    val lists = watch(dao, emptyList()) { dao.lists() }
    val links =
        watch(dao, emptyList()) { dao.memberships() }.filter { it.entry == word.id }.map { it.name }
    var new by rememberSaveable { mutableStateOf(false) }
    CalmSheet("Phrase options", dismiss) {
        Small(word.category, color = colors.primary)
        Text(
            word.phrase,
            style = style.headlineSmall,
            modifier = Modifier.padding(vertical = 10.dp),
        )
        Text(word.example, style = style.bodyLarge)
        Button(
            {
                dismiss()
                start()
            },
            Modifier.padding(vertical = 12.dp).heightIn(min = 48.dp),
        ) {
            Text("Play from here")
        }
        ItemAction("Repeat this phrase & example", Icons.Rounded.RepeatOne) {
            vm.set("Words Repeat", "One")
            dismiss()
            start()
        }
        fixedLists.forEach { key ->
            val inList = key in links
            val label =
                when (key) {
                    FAV -> if (inList) "Remove from favourites" else "Add to favourites"
                    MARK -> if (inList) "Remove bookmark" else "Bookmark"
                    else -> if (inList) "Remove from queue" else "Add to queue"
                }
            ItemAction(
                label,
                when (key) {
                    FAV -> Icons.Rounded.FavoriteBorder
                    MARK -> Icons.Rounded.Bookmark
                    else -> Icons.Rounded.QueueMusic
                },
            ) {
                vm.launch { dao.toggle(word.id, key) }
            }
        }
        Section("Collections")
        lists
            .filterNot { it.name in fixedLists }
            .forEach { list ->
                ItemAction(
                    list.name,
                    if (list.name in links) Icons.Rounded.Check else Icons.Rounded.Add,
                ) {
                    vm.launch { dao.toggle(word.id, list.name) }
                }
            }
        ItemAction("New collection", Icons.Rounded.CreateNewFolder) { new = true }
    }
    if (new) NewCollection(lists, word.id) { new = false }
}

@Composable
private fun SpokenLine(n: Narration, example: Boolean, word: Collocation, focus: Boolean) {
    val p = Pref.current
    val vm = VM.current
    val current = word.id == n.item?.id && n.example == example
    val active = current && n.phase != Phase.Preparing && n.phase != Phase.Error
    val content = if (example) word.example else word.phrase
    val mark = n.highlight?.takeIf { active && it.last < content.length }
    val font = (p["Words Font"]?.toIntOrNull() ?: 24) + (if (!example || focus) 5 else 0)
    val spacing = p["Words Spacing"]?.toFloatOrNull() ?: 1.45f
    val line = buildAnnotatedString {
        append(content)
        val phrase = word.phrase.substringBefore(" (")
        val found = content.indexOf(phrase, ignoreCase = true)
        if (example && found >= 0)
            addStyle(
                SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.onSurface),
                found,
                found + phrase.length,
            )
        if (mark != null)
            addStyle(
                SpanStyle(
                    color = colors.onPrimary,
                    background = colors.primary,
                    fontWeight = FontWeight.SemiBold,
                ),
                mark.first,
                mark.last + 1,
            )
    }
    val tint by
        animateColorAsState(
            if (active) colors.primary
            else if (current) colors.onSurface else colors.onSurfaceVariant,
            animationSpec = tween(if (p["Reduced motion"] == "On") 0 else 160),
            label = "Spoken line",
        )
    Text(
        line,
        Modifier.fillMaxWidth().clickable(
            enabled = word.id == n.item?.id,
            onClickLabel = if (example) "Repeat sentence" else "Repeat phrase",
        ) {
            vm.controlWords { repeatLine(example) }
        },
        color = tint,
        fontSize = font.sp,
        lineHeight = (font * spacing).sp,
        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
        textAlign = if (p["Words Alignment"] == "Left") TextAlign.Start else TextAlign.Center,
    )
}

@Composable
private fun ColumnScope.WordLines(n: Narration, view: String) {
    val vm = VM.current
    val word = n.item ?: return
    val list = rememberLazyListState()
    if (view == "List") {
        LaunchedEffect(n.index, n.active) { if (n.active) list.scrollToItem(n.index) }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
            itemsIndexed(n.list, key = { _, row -> row.id }) { i, row ->
                Column(
                    Modifier.fillMaxWidth()
                        .clickable { vm.controlWords { play(n.list, i) } }
                        .padding(vertical = 16.dp)
                ) {
                    SpokenLine(n, false, row, false)
                    Spacer(Modifier.height(10.dp))
                    SpokenLine(n, true, row, false)
                }
                HorizontalDivider(color = colors.outlineVariant)
            }
        }
    } else {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val scroll = rememberScrollState()
            LaunchedEffect(n.index, n.example, n.active, scroll.maxValue) {
                if (n.active) scroll.scrollTo(if (n.example) scroll.maxValue else 0)
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (view) {
                    "Audio only" -> {
                        Icon(
                            Icons.Rounded.Headphones,
                            null,
                            Modifier.size(58.dp),
                            tint = colors.primary,
                        )
                        Text(
                            "Audio only",
                            Modifier.padding(top = 10.dp),
                            color = colors.onSurfaceVariant,
                        )
                    }
                    "Focus" -> SpokenLine(n, n.example, word, true)
                    else -> {
                        if (Pref.current["Sentence context"] == "On")
                            n.list.getOrNull(n.index - 1)?.let {
                                Small(it.example, Modifier.padding(bottom = 20.dp), lines = 6)
                            }
                        SpokenLine(n, false, word, false)
                        HorizontalDivider(
                            Modifier.padding(vertical = 22.dp).width(40.dp),
                            color = colors.outline,
                        )
                        SpokenLine(n, true, word, false)
                        if (Pref.current["Sentence context"] == "On")
                            n.list.getOrNull(n.index + 1)?.let {
                                Small(it.example, Modifier.padding(top = 20.dp), lines = 6)
                            }
                    }
                }
            }
        }
    }
}

@Composable
fun WordPlayer() {
    val vm = VM.current
    val nav = Nav.current
    val p = Pref.current
    val n by vm.sound.narration.collectAsStateWithLifecycle()
    val word = n.item
    if (word == null) {
        val index by vm.wordIndex.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) { vm.loadWords() }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
            Heading("Collocation", true)
            index?.let { library -> ListenCard(library) }
        }
        return
    }
    var panel by rememberSaveable { mutableStateOf("") }
    val view = if (p["Words Subtitles"] == "Off") "Audio only" else p["Words View"] ?: "Standard"
    val fav =
        watch(vm.words.dao, emptyList()) { vm.words.dao.memberships() }
            .any { it.name == FAV && it.entry == word.id }
    fun control(action: CollocationPlaybackController.() -> Unit) = vm.controlWords(action)
    val training = n.training != PracticeMode.Listening
    val quiet = p["Distraction-free view"] == "On"
    Box(Modifier.fillMaxSize()) {
        if (p["Studio"] in listOf("Warm studio", "Still studio")) {
            val light =
                if (p["Studio"] == "Warm studio" && p["Reduced motion"] != "On" && n.active) {
                    val ambience = rememberInfiniteTransition(label = "Studio lighting")
                    ambience
                        .animateFloat(
                            .93f,
                            1f,
                            infiniteRepeatable(tween(9000), RepeatMode.Reverse),
                            label = "Lamp",
                        )
                        .value
                } else 1f
            Image(
                painterResource(app.calmcast.R.drawable.studio),
                null,
                Modifier.fillMaxSize().alpha(light),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.fillMaxSize()
                    .background(
                        Color.Black.copy(
                            alpha =
                                if (p["High contrast"] == "On") .9f
                                else (p["Studio dim"]?.toFloatOrNull() ?: 65f) / 100f
                        )
                    )
            )
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Action(Icons.Rounded.KeyboardArrowDown, "Minimise player") { nav.popBackStack() }
                Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(
                        "Collocation",
                        style = style.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Small(word.category, lines = 1)
                }
                Action(
                    if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (fav) "Remove from favourites" else "Add to favourites",
                    tint = if (fav) colors.primary else colors.onSurface,
                ) {
                    vm.launch { vm.words.dao.toggle(word.id, FAV) }
                }
                if (quiet)
                    Action(Icons.Rounded.Tune, "Listening preferences") { panel = "Listening" }
                Action(Icons.Rounded.MoreVert, "Phrase options") { panel = "Detail" }
            }
            if (training) {
                HorizontalDivider(color = colors.outlineVariant)
                RoundBar(n) { panel = "Practice controls" }
            }
            val error = n.problem
            if (error != null) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Text(word.phrase, style = style.headlineSmall)
                    Text(word.example, Modifier.padding(vertical = 12.dp))
                    Text(error, color = colors.onSurfaceVariant)
                    Button({ panel = "Voice" }, Modifier.padding(top = 14.dp)) {
                        Text("Voice settings")
                    }
                }
            } else WordLines(n, view)
            if (n.phase == Phase.Preparing || n.phase == Phase.Finished)
                Small(
                    if (n.phase == Phase.Preparing) "Preparing voice…" else "End of group",
                    Modifier.align(Alignment.CenterHorizontally),
                )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Action(Icons.Rounded.Replay, "Replay entry") {
                    control {
                        skip(0)
                        if (!n.active) toggle()
                    }
                }
                Action(Icons.Rounded.SkipPrevious, "Previous collocation", n.index > 0) {
                    control { if (training) previousPractice() else skip(-1) }
                }
                PlayButton(
                    n.active,
                    large =
                        LocalWindowInfo.current.containerSize.height >
                            420 * LocalDensity.current.density &&
                            LocalWindowInfo.current.containerSize.width >=
                                310 * LocalDensity.current.density,
                ) {
                    control { toggle() }
                }
                Action(Icons.Rounded.SkipNext, "Next collocation", n.index < n.list.lastIndex) {
                    control { skip(1) }
                }
                Action(Icons.Rounded.QueueMusic, "Open queue") { nav.browse("list:" + QUEUE) }
            }
            if (!quiet)
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        { panel = "Speed" },
                        Modifier.widthIn(min = 48.dp),
                        contentPadding = PaddingValues(4.dp),
                    ) {
                        Text(
                            (if (training) Coaching.from(p).speed(n.round).toString()
                            else p["Words Speed"] ?: "0.85") + "×"
                        )
                    }
                    Action(
                        Icons.Rounded.Subtitles,
                        if (view == "Audio only") "Show subtitles" else "Hide subtitles",
                        tint = if (view == "Audio only") colors.outline else colors.primary,
                    ) {
                        vm.set("Words Subtitles", if (view == "Audio only") "On" else "Off")
                        if (p["Words View"] == "Audio only") vm.set("Words View", "Standard")
                    }
                    Action(Icons.Rounded.Headphones, "Voice") { panel = "Voice" }
                    Action(
                        Icons.Rounded.Timer,
                        "Sleep timer",
                        tint = if (n.sleepUntil != 0L) colors.primary else colors.onSurface,
                    ) {
                        panel = "Timer"
                    }
                    Action(Icons.Rounded.Tune, "Listening preferences") { panel = "Listening" }
                }
        }
    }
    if (panel == "Practice controls")
        CalmSheet(panel, { panel = "" }) { RoundControls(n) { panel = "" } }
    else if (panel == "Detail")
        WordDetail(word, { panel = "" }) { control { play(n.list, n.index) } }
    else if (panel.isNotEmpty()) WordSettings(panel) { panel = "" }
}

private val rates =
    listOf("0.50", "0.65", "0.75", "0.85", "0.90", "1.0", "1.10", "1.25", "1.50", "2.0")
private val minutes = listOf("Unlimited", "5", "8", "10", "15", "20", "30")

@Composable
internal fun WordSettings(initial: String, dismiss: () -> Unit) {
    val vm = VM.current
    val p = Pref.current
    val n by vm.sound.narration.collectAsStateWithLifecycle()
    var panel by rememberSaveable { mutableStateOf(initial) }
    val back: (() -> Unit)? =
        if (panel == initial) null
        else {
            { panel = initial }
        }
    CalmSheet(
        when (panel) {
            "Listening" -> "Listening preferences"
            "Timer" -> "Sessions & sleep"
            else -> panel
        },
        dismiss,
        onBack = back,
    ) {
        when (panel) {
            SHADOW -> PracticeOptions()
            "Speed" ->
                (if (Coaching.from(p).enabled) listOf("By round") + rates else rates).forEach { rate
                    ->
                    ItemAction(
                        if (rate == "By round") rate else rate + "×",
                        if (
                            rate ==
                                (if (Coaching.from(p).enabled) p["Practice speed"] ?: "By round"
                                else p["Words Speed"] ?: "0.85")
                        )
                            Icons.Rounded.Check
                        else null,
                    ) {
                        vm.set(
                            if (Coaching.from(p).enabled) "Practice speed" else "Words Speed",
                            rate,
                        )
                        dismiss()
                    }
                }
            "Voice" -> Voices(n)
            "Timer" -> {
                Pick("Words Minutes", minutes, "Unlimited", "Session minutes")
                Pick(
                    "Words Entries",
                    listOf("Unlimited", "5", "10", "15", "20", "30", "50"),
                    "Unlimited",
                    "Entries per session",
                )
                Section("Sleep timer")
                Small("Finish the current entry before stopping.", lines = 3)
                if (n.sleepUntil > 0L) {
                    var time by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
                    LaunchedEffect(n.sleepUntil) {
                        while (true) {
                            delay(1000)
                            time = SystemClock.elapsedRealtime()
                        }
                    }
                    Text(
                        if (time >= n.sleepUntil) "Finishing this entry"
                        else (n.sleepUntil - time).time() + " left",
                        color = colors.primary,
                    )
                }
                minutes.forEach { v ->
                    ItemAction(
                        if (v == "Unlimited") "Turn off" else v + " minutes",
                        Icons.Rounded.Timer,
                    ) {
                        vm.controlWords { sleep(v.toIntOrNull() ?: 0) }
                        dismiss()
                    }
                }
            }
            else -> {
                ItemAction(SHADOW, Icons.Rounded.GraphicEq) { panel = SHADOW }
                ItemAction("Voice", Icons.Rounded.Headphones) { panel = "Voice" }
                ItemAction("Speed", Icons.Rounded.GraphicEq, (p["Words Speed"] ?: "0.85") + "×") {
                    panel = "Speed"
                }
                ItemAction("Sessions & sleep", Icons.Rounded.Timer) { panel = "Timer" }
                if (n.item != null)
                    ItemAction("Shuffle remaining entries", Icons.Rounded.QueueMusic) {
                        vm.controlWords { shuffle() }
                        dismiss()
                    }
                Pick("Words Repeat", listOf("Off", "One", "Group"), "Off", "Repeat")
                Pick(
                    "Words Repetitions",
                    listOf("1", "2", "3", "5", "Unlimited"),
                    "1",
                    "Repetitions",
                )
                Pick(
                    "Words Read",
                    listOf("Both", "Phrase only", "Example only"),
                    "Both",
                    "Read aloud",
                )
                val gaps = listOf("0", "0.5", "1", "1.5", "2", "3", "4", "5", "8", "10")
                Pick("Words Phrase pause", gaps, "1.5", "Phrase pause (s)")
                Pick("Words Example pause", gaps, "2", "Example pause (s)")
                Pick("Words Pitch", listOf("0.8", "0.9", "1.0", "1.1", "1.2"), "1.0", "Pitch")
                Pick(
                    "Words Ambient",
                    listOf("Off", "Brown", "Pink", "White"),
                    "Off",
                    "Ambient sound",
                )
                Section("Subtitles")
                Pick(
                    "Words View",
                    listOf("Standard", "Focus", "List", "Audio only"),
                    "Standard",
                    "Player view",
                )
                Pick("Words Subtitles", listOf("On", "Off"), "On", "Show subtitles")
                Pick(
                    "Words Font",
                    listOf("18", "20", "22", "24", "28", "32", "36"),
                    "24",
                    "Text size",
                )
                Pick(
                    "Words Spacing",
                    listOf("1.2", "1.45", "1.6", "1.8", "2.0"),
                    "1.45",
                    "Line spacing",
                )
                Pick("Words Alignment", listOf("Center", "Left"), "Center", "Alignment")
                Section("App appearance")
                Toggle("High contrast")
                Toggle("Reduced motion")
                Pick("Theme", themes, "CalmCast")
            }
        }
    }
}

@Composable
private fun Voices(n: Narration) {
    val vm = VM.current
    val context = LocalContext.current
    val p = Pref.current
    val index by vm.wordIndex.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        vm.loadWords()
        repeat(30) { if (vm.sound.service == null) delay(100) }
        vm.controlWords { prepare() }
    }
    val selected =
        p["Words Voice"]?.takeIf { it.isNotBlank() } ?: n.voices.firstOrNull { !it.network }?.id
    if (n.checking) LinearProgressIndicator(Modifier.fillMaxWidth())
    n.problem?.let { Text(it, modifier = Modifier.padding(vertical = 8.dp)) }
    if (!n.checking && n.voices.none { !it.network })
        Text(
            "No installed English voice found. Install voice data or select an available network voice."
        )
    ItemAction("Android voice settings", Icons.Rounded.Tune) {
        val opened =
            listOf(
                    Intent("com.android.settings.TTS_SETTINGS"),
                    Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
                    Intent(android.provider.Settings.ACTION_SETTINGS),
                )
                .any { runCatching { context.startActivity(it) }.isSuccess }
        if (!opened) vm.message("Open Android settings and search for Text-to-speech.")
    }
    ItemAction("Check voices again", Icons.Rounded.Refresh) { vm.controlWords { prepare(true) } }
    val sample = n.item ?: index?.rows?.firstOrNull()
    if (sample != null && selected != null) {
        Text(sample.phrase, style = style.titleMedium)
        Text(sample.example, style = style.bodyMedium)
        OutlinedButton(
            { vm.controlWords { if (n.active) pause() else preview(sample) } },
            Modifier.padding(vertical = 8.dp).heightIn(min = 48.dp),
        ) {
            Text(if (n.active) "Pause" else "Preview voice")
        }
    }
    listOf(false, true).forEach { network ->
        val voices = n.voices.filter { it.network == network }
        if (voices.isNotEmpty()) {
            Section(if (network) "Network voices" else "Installed voices")
            if (network)
                Text(
                    "These voices may send text to the speech provider and require internet access."
                )
            voices.forEach { voice ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { vm.set("Words Voice", voice.id) }
                        .heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(voice.id == selected, null)
                    Text(voice.label, Modifier.padding(10.dp), style = style.bodyMedium)
                }
            }
        }
    }
}
