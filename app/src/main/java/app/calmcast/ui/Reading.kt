package app.calmcast.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.*
import app.calmcast.audio.*
import app.calmcast.data.*
import kotlinx.coroutines.flow.*

@Composable
fun CaptionWindow(e: Episode, pos: Long) {
    val vm = VM.current
    val nav = Nav.current
    val p = Pref.current
    val transcript = watch<Transcript?>(e.id, null) { vm.dao.transcriptFor(e.id) }
    if (transcript == null) {
        Column(Modifier.verticalScroll(rememberScrollState())) { Unavailable(e) }
        return
    }
    val lines by
        produceState(emptyList<TranscriptSegment>(), e.id, transcript) {
            var low = -1L
            var high = -1L
            vm.sound.now
                .map { it.position }
                .distinctUntilChanged()
                .collect { time ->
                    if (time >= low && time < high) return@collect
                    val past = vm.dao.before(e.id, time)
                    val future = vm.dao.after(e.id, time)
                    low = past.firstOrNull()?.start ?: 0L
                    high = future.firstOrNull()?.start ?: Long.MAX_VALUE
                    value = (past.asReversed() + future.take(if (past.isEmpty()) 2 else 1))
                }
        }
    val active = lines.at(pos)
    val bg =
        when (p["Subtitle background"]) {
            "Dark" -> Color.Black.copy(alpha = .48f)
            "Panel" -> colors.surfaceContainer
            else -> Color.Transparent
        }
    val scroll = rememberScrollState()
    val visible =
        if (p["Reading"] == "Single sentence")
            listOfNotNull(active ?: lines.firstOrNull { it.start > pos })
        else lines
    var preceding by remember { mutableIntStateOf(0) }
    var currentHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(active?.start, preceding, currentHeight, scroll.viewportSize, scroll.maxValue) {
        val offset =
            if (active == null) 0
            else preceding - ((scroll.viewportSize - currentHeight) / 2).coerceAtLeast(0)
        scroll.scrollTo(offset.coerceIn(0, scroll.maxValue))
    }
    Box(
        Modifier.fillMaxSize()
            .background(bg, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val index = visible.indexOf(active).coerceAtLeast(0)
            Column(
                Modifier.onSizeChanged { preceding = it.height },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (transcript?.machine == true)
                    Small("Machine-generated subtitles", color = colors.primary)
                visible.take(index).forEach { Sentence(it, pos, false) }
            }
            if (active != null) {
                Box(Modifier.onSizeChanged { currentHeight = it.height }) {
                    Sentence(active, pos, true)
                }
            }
            visible.drop(if (active != null) index + 1 else 0).forEach { Sentence(it, pos, false) }
            if (visible.isEmpty()) Small("No speech at this position.")
            if (p["Reading"] == "Full transcript")
                TextButton({ nav.go("transcript") }) { Text("Read full transcript") }
        }
    }
}

@Composable
fun Sentence(line: TranscriptSegment, pos: Long, current: Boolean, full: Boolean = false) {
    val p = Pref.current
    val vm = VM.current
    val font =
        when (p["Subtitle size"]) {
            "Small" -> 17
            "Large" -> 26
            "Extra large" -> 32
            else -> 21
        }
    val size = if (current || full) font else maxOf(15, font - 4)
    val text = remember(line) { line.line.split(" ") }
    val timings =
        remember(line) {
            line.words.split(",").mapNotNull { t ->
                val start = t.substringBefore('-').toLongOrNull()
                val end = t.substringAfter('-').toLongOrNull()
                if (start != null && end != null) start until end else null
            }
        }
    val highlighted =
        if (current && p["Word highlighting"] == "On" && text.size == timings.size)
            timings.indexOfFirst { pos in it }
        else -1
    val annotated = buildAnnotatedString {
        if (highlighted < 0) append(line.line)
        else
            text.forEachIndexed { i, w ->
                if (i != 0) append(" ")
                if (highlighted == i)
                    withStyle(
                        SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline)
                    ) {
                        append(w)
                    }
                else append(w)
            }
    }
    Text(
        annotated,
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { if (current) stateDescription = "Current sentence" }
            .clickable(onClickLabel = "Seek to " + line.start.time()) { vm.sound.seek(line.start) }
            .padding(vertical = 11.dp),
        color = if (current) colors.onSurface else colors.onSurfaceVariant,
        fontSize = size.sp,
        lineHeight = (size * (p["Line spacing"]?.toFloatOrNull() ?: 1.42f)).sp,
        textAlign = if (p["Alignment"] == "Left") TextAlign.Start else TextAlign.Center,
        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = if (full || current) Int.MAX_VALUE else 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun generationWork(id: String): WorkInfo? {
    val vm = VM.current
    val name = generationKey(id)
    val jobs =
        key(name) { watch(name, emptyList()) { vm.work.getWorkInfosForUniqueWorkFlow(name) } }
    return jobs.firstOrNull { !it.state.isFinished } ?: jobs.firstOrNull()
}

private fun WorkInfo.statusText(): String =
    when (state) {
        WorkInfo.State.RUNNING -> progress.getString("stage") ?: "Preparing subtitles…"
        WorkInfo.State.ENQUEUED,
        WorkInfo.State.BLOCKED ->
            if (constraints.requiredNetworkType == NetworkType.UNMETERED)
                "Queued for an unmetered connection."
            else "Subtitle generation queued."
        WorkInfo.State.FAILED -> "Generation stopped. Check storage and connection, then try again."
        WorkInfo.State.CANCELLED -> "Generation cancelled."
        WorkInfo.State.SUCCEEDED -> "Subtitles ready."
    }

@Composable
internal fun SubtitleProgress(label: String, percent: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                Modifier.weight(1f),
                style = style.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            if (percent in 0..100)
                Text(
                    "$percent%",
                    Modifier.padding(start = 12.dp),
                    style = style.titleMedium,
                    color = colors.primary,
                )
        }
        Spacer(Modifier.height(10.dp))
        val track =
            Modifier.fillMaxWidth().height(18.dp).clip(CircleShape).testTag("Subtitle progress")
        if (percent in 0..100) {
            val fraction = percent / 100f
            Box(track.background(colors.surfaceContainerHighest).progressSemantics(fraction)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(colors.primary, CircleShape))
            }
        } else LinearProgressIndicator(modifier = track, trackColor = colors.surfaceContainerHighest)
    }
}

@Composable
fun Unavailable(e: Episode) {
    val vm = VM.current
    val nav = Nav.current
    val pending by vm.captions.searching.collectAsStateWithLifecycle()
    val fetching = e.id in pending
    val work = generationWork(e.id)
    val active = work?.state?.isFinished == false
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (active && work != null)
            SubtitleProgress(work.statusText(), work.progress.getInt("percent", -1))
        else
            Small(
                when {
                    fetching -> "Checking publisher subtitles…"
                    work?.state == WorkInfo.State.FAILED ||
                        work?.state == WorkInfo.State.CANCELLED -> work.statusText()
                    Pref.current.autoSubtitles() -> "Subtitles start automatically with playback."
                    else -> "No timed subtitles loaded for this episode."
                },
                lines = 4,
            )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (active)
                TextButton({ vm.work.cancelUniqueWork(generationKey(e.id)) }) {
                    Text("Cancel generation")
                }
            else {
                if (e.captions != "")
                    TextButton(
                        {
                            vm.launch {
                                if (!vm.captions.retrieve(e))
                                    vm.message("No readable timed text was available.")
                            }
                        },
                        enabled = !fetching,
                    ) {
                        Text("Fetch subtitles")
                    }
                TextButton({ nav.go("model") }) { Text("Generate subtitles") }
            }
        }
    }
}

@Composable
fun FullTranscript() {
    val vm = VM.current
    val n by vm.sound.now.collectAsStateWithLifecycle()
    val e = n.episode ?: return
    val t = watch<Transcript?>(e.id, null) { vm.dao.transcriptFor(e.id) }
    var query by rememberSaveable(e.id) { mutableStateOf("") }
    var follow by rememberSaveable(e.id) { mutableStateOf(true) }
    var page by rememberSaveable(e.id) { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    val drag by list.interactionSource.collectIsDraggedAsState()
    val lines =
        watch(Triple(e.id, query, page), emptyList()) { vm.dao.page(e.id, query, page * 150) }
    val active = lines.at(n.position)
    LaunchedEffect(drag) { if (drag) follow = false }
    LaunchedEffect(follow, active?.start, lines, n.position / 2000) {
        if (!follow || t == null) return@LaunchedEffect
        if (lines.isEmpty() || n.position < lines.first().start || n.position >= lines.last().end) {
            val num = vm.dao.lineNumber(e.id, n.position + 1)
            val target = (num - 1).coerceAtLeast(0) / 150
            if (page != target) {
                page = target
                return@LaunchedEffect
            }
        }
        if (active != null) {
            val index = (lines.indexOf(active) - 1).coerceAtLeast(0)
            if (list.firstVisibleItemIndex != index) {
                if (
                    vm.settings.value?.get("Reduced motion") == "On" ||
                        kotlin.math.abs(list.firstVisibleItemIndex - index) > 8
                )
                    list.scrollToItem(index)
                else list.animateScrollToItem(index)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        val height = maxHeight
        val compact = height < 390.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
        val frame =
            if (compact) Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            else Modifier.fillMaxSize()
        Column(frame) {
            Heading("Transcript", true) {
                Action(
                    if (n.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (n.playing) "Pause" else "Play",
                ) {
                    vm.sound.toggle()
                }
            }
            if (t == null) {
                Unavailable(e)
                return@Column
            }
            Small(if (t.machine) "Machine-generated • timing may vary" else "Publisher transcript")
            OutlinedTextField(
                query,
                {
                    query = it.take(120)
                    page = 0
                    follow = false
                },
                Modifier.fillMaxWidth(),
                placeholder = { Text("Search transcript") },
                singleLine = true,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    follow,
                    {
                        follow = !follow
                        query = ""
                    },
                    { Text(if (follow) "✓ Following" else "Follow playback") },
                )
                Spacer(Modifier.weight(1f))
                TextButton({
                    query = ""
                    follow = true
                }) {
                    Text("Current sentence")
                }
            }
            val linesArea =
                if (compact) Modifier.height(maxOf(height * .7f, 160.dp)) else Modifier.weight(1f)
            LazyColumn(linesArea, state = list) {
                if (lines.isEmpty()) item { Empty("No matching lines.") }
                items(lines, key = { it.start }) { line ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Small(line.start.time(), color = colors.primary)
                            Sentence(line, n.position, active == line, true)
                        }
                        Action(Icons.Rounded.BookmarkAdd, "Bookmark sentence") {
                            vm.launch {
                                vm.dao.bookmark(Bookmark(e.id, line.start, line.line))
                                vm.message("Saved to Bookmarks.")
                            }
                        }
                    }
                }
            }
            Pages(page, lines.size == 150) {
                page = it
                follow = false
                vm.launch { list.scrollToItem(0) }
            }
        }
    }
}

@Composable
fun ModelManager() {
    val vm = VM.current
    val p = Pref.current
    val model =
        watch(MODEL, emptyList()) { vm.work.getWorkInfosForUniqueWorkFlow(MODEL) }.firstOrNull()
    val n by vm.sound.now.collectAsStateWithLifecycle()
    val gen = generationWork(n.episode?.id.orEmpty())
    val pending by vm.captions.searching.collectAsStateWithLifecycle()
    var installed by
        remember(model?.state, gen?.state) { mutableStateOf(vm.app.model().isDirectory) }
    val e = n.episode
    val t = watch<Transcript?>(e?.id, null) { vm.dao.transcriptFor(e?.id.orEmpty()) }
    val running = gen?.state?.isFinished == false
    val preparing = model?.state?.isFinished == false
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = pageInset, vertical = 12.dp)
    ) {
        Heading("On-device subtitles", true)
        Text("English is built in", style = style.headlineSmall)
        Small(
            "Vosk Small prepares itself automatically on first use. It needs 71 MB of free space. Speech stays on this device.",
            Modifier.padding(top = 10.dp),
            lines = 6,
        )
        Section("Current episode")
        if (e != null) Text(e.title, style = style.titleMedium)
        when {
            e == null -> Empty("Open an episode to generate subtitles.")
            t != null -> Empty("Timed text is already available.")
            running -> {
                SubtitleProgress(gen!!.statusText(), gen.progress.getInt("percent", -1))
                Button({ vm.work.cancelUniqueWork(generationKey(e.id)) }) {
                    Text("Cancel generation")
                }
            }
            e.id in pending -> Small("Checking publisher subtitles…")
            else -> {
                val saved = vm.app.audio(e.id).exists()
                if (gen?.state == WorkInfo.State.CANCELLED) Small("Generation cancelled.")
                else if (p.autoSubtitles() && gen?.state != WorkInfo.State.FAILED)
                    Small(
                        "When you play an episode, missing subtitles are generated automatically.",
                        lines = 4,
                    )
                Small(
                    if (saved) "This episode is saved. Subtitles can be generated offline."
                    else
                        "CalmCast will fetch a temporary copy of the episode audio." +
                            if (p["Wi-Fi only"] == "On")
                                " Waiting for an unmetered connection if needed."
                            else "",
                    Modifier.padding(vertical = 12.dp),
                    lines = 5,
                )
                Button(
                    { schedule(vm.app, GENERATE, e.id, p["Wi-Fi only"] == "On") },
                    enabled = !preparing,
                ) {
                    Text("Generate on device")
                }
                if (gen?.state == WorkInfo.State.FAILED)
                    Empty(
                        "Couldn’t transcribe. Check free space, the audio source and device temperature."
                    )
            }
        }
        Small(
            "Long episodes can take time and use extra battery. Machine-generated words and timing may vary.",
            Modifier.padding(vertical = 14.dp),
            lines = 6,
        )
        Section("Model storage")
        when {
            preparing ->
                ItemAction("Preparing working copy", value = "Cancel") {
                    vm.work.cancelUniqueWork(MODEL)
                }
            running -> Small("Model in use")
            installed -> {
                Small(
                    "The built-in model stays in the app. Removing its working copy frees 71 MB until the next use.",
                    lines = 5,
                )
                TextButton({
                    vm.launch {
                        if (BundledEnglish.remove(vm.app)) installed = false
                        else vm.message("The model is in use. Try again later.")
                    }
                }) {
                    Text("Delete working copy")
                }
            }
            else -> {
                Small(
                    if (model?.state == WorkInfo.State.FAILED)
                        "Check the available storage and try again."
                    else "The working copy will be created when you generate subtitles.",
                    lines = 4,
                )
                TextButton({ schedule(vm.app, MODEL) }) { Text("Prepare now offline") }
            }
        }
    }
}
