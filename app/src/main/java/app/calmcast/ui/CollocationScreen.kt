package app.calmcast.ui

import app.calmcast.codes.*

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.calmcast.*
import app.calmcast.audio.*
import app.calmcast.data.*
import kotlinx.coroutines.launch

internal fun NavHostController.browse(key: String) = go("words/" + Uri.encode(key))

internal const val ALL = "All collocations"
private const val CATEGORIES = "Browse by category"
private const val RECENT = "Recent listening"
private const val COLLECTIONS = "Collections"

@Composable
fun CollocationScreen(filter: String = "") {
    val vm = VM.current
    val nav = Nav.current
    val index by vm.wordIndex.collectAsStateWithLifecycle()
    val problem by vm.wordProblem.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadWords() }
    val library = index
    val practiceHome = filter.isEmpty() || filter == SHADOW
    val heading = if (practiceHome) SHADOW else filter.substringAfter(':')
    if (library == null) {
        Column(Modifier.padding(20.dp)) {
            Heading(heading, filter.isNotEmpty())
            if (problem) {
                Text("The offline library couldn’t open.")
                PrimaryButton({ vm.loadWords() }) { Text("Try again") }
            } else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        return
    }
    val dao = vm.words.dao
    val lists = watch(dao, emptyList()) { dao.lists() }
    val links = watch(dao, emptyList()) { dao.memberships() }
    val recent = watch(dao, emptyList()) { dao.history() }
    var panel by rememberSaveable { mutableStateOf("") }
    var create by rememberSaveable { mutableStateOf(false) }
    val title = filter.substringAfter(':')
    val verb = filter.startsWith("verb:")
    val collection = filter.startsWith("list:")
    var query by rememberSaveable { mutableStateOf("") }
    val rows =
        remember(library, query, links, recent, filter) {
            when {
                verb -> library.verbs[title].orEmpty()
                collection ->
                    links.filter { it.name == title }.mapNotNull { library.byId[it.entry] }
                filter.startsWith("category:") -> library.categories[title].orEmpty()
                filter == "Search" -> library.search(query)
                filter == RECENT -> recent.mapNotNull { library.byId[it.entry] }
                filter == ALL -> library.rows
                else -> emptyList()
            }
        }
    fun start(items: List<Collocation>, i: Int = 0) {
        vm.controlWords {
            play(items, i)
            nav.go("wordPlayer")
        }
    }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var confirm by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = pageInset)) {
            Heading(heading, filter.isNotEmpty()) {
                if (rows.isNotEmpty() && (verb || collection || filter.startsWith("category:") || filter == ALL)) {
                    ShareAction {
                        practiceCard(rows, when {
                            verb -> Kind.Verb
                            filter.startsWith("category:") -> Kind.Category
                            else -> Kind.Practice
                        })
                    }
                }
                if (practiceHome) {
                    Action(Symbols.Search, "Search collocations") { nav.browse("Search") }
                    Action(Symbols.Tune, "Listening preferences") { panel = "Listening" }
                } else if (
                    (filter == RECENT && recent.isNotEmpty()) ||
                        (collection && title !in fixedLists)
                ) {
                    Action(
                        Symbols.DeleteOutline,
                        if (collection) "Delete collection" else "Clear history",
                    ) {
                        confirm = true
                    }
                }
            }
            if (filter == "Search")
                OutlinedTextField(
                    query,
                    { query = it },
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    colors = fieldInk(),
                    singleLine = true,
                    placeholder = { Text("Phrase, example, verb or category") },
                    leadingIcon = { Icon(Symbols.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty())
                            Action(Symbols.Close, "Clear search") { query = "" }
                    },
                )
            val scroll = rememberLazyListState()
            LaunchedEffect(query) { if (query.isNotEmpty()) scroll.scrollToItem(0) }
            LazyColumn(
                Modifier.fillMaxSize(),
                state = scroll,
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                when (filter) {
                    "",
                    SHADOW -> {
                        item { PracticeStart(library) { panel = SHADOW } }
                        item {
                            Row(
                                Modifier.padding(top = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                SecondaryButton(
                                    { start(library.rows.shuffled()) },
                                    Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Text("Shuffle")
                                }
                                SecondaryButton(
                                    { nav.browse("list:" + QUEUE) },
                                    Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Icon(Symbols.QueueMusic, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(QUEUE)
                                }
                            }
                            Section("Browse by verb")
                        }
                        items(library.verbs.keys.chunked(2)) { pair ->
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                pair.forEach { key ->
                                    Surface(
                                        { nav.browse("verb:" + key) },
                                        Modifier.weight(1f),
                                        color = colors.surfaceContainer,
                                        shape = Finish.tile,
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                key,
                                                Modifier.weight(1f),
                                                style = style.titleMedium,
                                            )
                                            Small(
                                                library.verbs.getValue(key).size.toString(),
                                                color = colors.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            ItemAction(ALL, Symbols.Article, library.rows.size.toString()) {
                                nav.browse(ALL)
                            }
                            ItemAction(
                                CATEGORIES,
                                Symbols.FolderOpen,
                                library.categories.size.toString(),
                            ) {
                                nav.browse(CATEGORIES)
                            }
                            Section("Your library")
                            ItemAction(FAV, Symbols.FavoriteBorder) {
                                nav.browse("list:" + FAV)
                            }
                            ItemAction(MARK, Symbols.BookmarkBorder) {
                                nav.browse("list:" + MARK)
                            }
                            ItemAction(COLLECTIONS, Symbols.CreateNewFolder) {
                                nav.browse(COLLECTIONS)
                            }
                            ItemAction(RECENT, Symbols.History) { nav.browse(RECENT) }
                            ItemAction("Voice & playback", Symbols.Headphones) {
                                panel = "Voice"
                            }
                        }
                    }
                    COLLECTIONS -> {
                        item { ItemAction("New collection", Symbols.Add) { create = true } }
                        items(lists.filterNot { it.name in fixedLists }, key = { it.name }) { list
                            ->
                            ItemAction(
                                list.name,
                                Symbols.FolderOpen,
                                links.count { it.name == list.name }.toString(),
                            ) {
                                nav.browse("list:" + list.name)
                            }
                        }
                    }
                    CATEGORIES ->
                        items(library.categories.keys.toList(), key = { it }) { name ->
                            Category(name, library.categories.getValue(name).size)
                        }
                    else -> {
                        if (rows.isEmpty())
                            item {
                                Empty(
                                    when (filter) {
                                        "Search" -> "No matches. Try a shorter phrase."
                                        RECENT ->
                                            "Recently played phrases will appear here when listening history is on."
                                        else -> "Open a phrase’s options to add it here."
                                    }
                                )
                            }
                        else {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    PrimaryButton({ start(rows) }, Modifier.heightIn(min = 48.dp)) {
                                        Icon(Symbols.PlayArrow, null)
                                        Text("Play all")
                                    }
                                    TextButton(
                                        { start(rows.shuffled()) },
                                        Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text("Shuffle")
                                    }
                                }
                            }
                            if (verb) {
                                item { Section("Categories") }
                                items(rows.groupBy { it.category }.toList(), key = { it.first }) {
                                    (category, group) ->
                                    Category(category, group.size)
                                }
                                item { Section(ALL) }
                            }
                            itemsIndexed(rows, key = { _, word -> word.id }) { i, word ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        Modifier.weight(1f)
                                            .clickable { start(rows, i) }
                                            .heightIn(min = 60.dp)
                                            .padding(vertical = 18.dp)
                                    ) {
                                        Text(word.phrase, style = style.titleMedium)
                                        Text(
                                            word.example,
                                            style = style.bodyMedium,
                                            color = colors.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 8.dp),
                                        )
                                    }
                                    Action(Symbols.MoreVert, "Options for " + word.phrase) {
                                        panel = word.id
                                    }
                                }
                                if (collection || filter == RECENT)
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        if (title == QUEUE) {
                                            Action(Symbols.ArrowUpward, "Move up", i > 0) {
                                                vm.launch { dao.swap(word.id, -1) }
                                            }
                                            Action(
                                                Symbols.ArrowDownward,
                                                "Move down",
                                                i < rows.lastIndex,
                                            ) {
                                                vm.launch { dao.swap(word.id, 1) }
                                            }
                                        }
                                        Action(
                                            Symbols.DeleteOutline,
                                            "Remove " + word.phrase,
                                        ) {
                                            val member =
                                                links.find {
                                                    it.entry == word.id && it.name == title
                                                }
                                            val heard = recent.find { it.entry == word.id }
                                            scope.launch {
                                                if (collection && member != null) dao.remove(member)
                                                else if (!collection && heard != null)
                                                    dao.forget(heard)
                                                if (
                                                    snack.showSnackbar(
                                                        "Removed",
                                                        "Undo",
                                                        duration = SnackbarDuration.Short,
                                                    ) == SnackbarResult.ActionPerformed
                                                ) {
                                                    if (collection && member != null)
                                                        dao.put(listOf(member))
                                                    else if (!collection && heard != null)
                                                        dao.heard(heard)
                                                }
                                            }
                                        }
                                    }
                                HorizontalDivider(color = colors.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
    }
    if (confirm)
        Confirm(
            if (collection) "Delete collection?" else "Clear recent listening?",
            if (collection)
                "Remove this collection and its saved links? The original phrases stay available."
            else
                "Clear the list of recently heard phrases? Your listening position will stay saved.",
            { confirm = false },
        ) {
            vm.launch {
                if (collection) {
                    dao.delete(WordCollection(title))
                    nav.popBackStack()
                } else dao.clearHistory()
            }
        }
    if (create) NewCollection(lists) { create = false }
    library.byId[panel]?.let { word ->
        WordDetail(word, { panel = "" }) { start(rows, rows.indexOf(word)) }
    }
    if (panel == SHADOW) CalmSheet(SHADOW, { panel = "" }) { PracticeOptions() }
    if (panel == "Listening" || panel == "Voice") WordSettings(panel) { panel = "" }
}

@Composable
private fun Category(name: String, size: Int) {
    val nav = Nav.current
    ItemAction(name, value = size.toString()) { nav.browse("category:" + name) }
}

@Composable
internal fun ListenCard(index: WordIndex) {
    val vm = VM.current
    val nav = Nav.current
    val narration by vm.sound.narration.collectAsStateWithLifecycle()
    val resume = watch(vm.words.dao, null as WordResume?) { vm.words.dao.resume() }
    val saved = remember(resume) { resume?.resolve(index.rows).orEmpty() }
    val current = narration.item ?: saved.getOrNull(resume?.offset ?: 0)
    val word = current ?: index.rows.first()
    Surface(color = colors.surfaceContainer, shape = Finish.panel) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(word.category, color = colors.primary, style = style.labelLarge)
            Text(
                word.phrase,
                Modifier.padding(top = 12.dp),
                style = style.headlineMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                word.example,
                Modifier.padding(top = 10.dp, bottom = 24.dp),
                style = style.bodyLarge,
                color = colors.onSurfaceVariant,
            )
            PrimaryButton(
                {
                    vm.controlWords {
                        when {
                            narration.item != null -> if (!narration.active) toggle()
                            current != null -> restore(saved, resume!!)
                            else -> play(index.rows)
                        }
                        nav.go("wordPlayer")
                    }
                },
                Modifier.fillMaxWidth().heightIn(min = 54.dp),
            ) {
                Icon(
                    if (narration.active) Symbols.Headphones else Symbols.PlayArrow,
                    null,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (current == null) "Start listening"
                    else if (narration.active) "Now playing" else "Continue listening"
                )
            }
            narration.problem?.let {
                Text(it, Modifier.padding(top = 10.dp), color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun NewCollection(
    lists: List<WordCollection>,
    entry: String? = null,
    dismiss: () -> Unit,
) {
    val vm = VM.current
    var name by rememberSaveable { mutableStateOf("") }
    val value = name.trim()
    val valid =
        value.isNotBlank() && (fixedLists + lists.map { it.name }).none { it.equals(value, true) }
    CalmDialog(
        dismiss,
        { Text("New collection") },
        {
            OutlinedTextField(
                name,
                { name = it.take(50) },
                colors = fieldInk(),
                label = { Text("Collection name") },
                singleLine = true,
                isError = value.isNotBlank() && !valid,
            )
        },
        {
            TextButton(
                {
                    vm.launch {
                        vm.words.dao.add(WordCollection(value))
                        if (entry != null) vm.words.dao.put(listOf(Membership(value, entry)))
                        dismiss()
                    }
                },
                enabled = valid,
            ) {
                Text("Create")
            }
        },
        { TextButton(dismiss) { Text("Cancel") } },
    )
}
