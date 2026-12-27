package app.calmcast.ui

import app.calmcast.codes.*

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.calmcast.data.*
import kotlinx.coroutines.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Discover(id: String = "") {
    val vm = VM.current
    val nav = Nav.current
    val dao = vm.dao
    var query by rememberSaveable { mutableStateOf("") }
    var provider by rememberSaveable { mutableStateOf("On device") }
    var filter by remember { mutableStateOf(Filter(show = id)) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var listings by remember { mutableStateOf(emptyList<Listing>()) }
    var status by remember { mutableStateOf("") }
    val local = provider == "On device" && !query.startsWith("https://")
    val list = rememberLazyListState()
    val shows = watch(initial = emptyList()) { dao.podcasts() }
    val count = watch(id, 0) { dao.count(id) }
    val subscriptions = watch(initial = emptyList()) { dao.subscriptions() }
    val history = watch(initial = emptyList()) { dao.searches() }
    val rows = watch(filter, emptyList()) { dao.browse(filter.sql()) }
    val pending by vm.indexing.collectAsStateWithLifecycle()
    val show = shows.find { it.id == id }
    fun rememberSearch() {
        if (query.isNotBlank() && !query.startsWith("https://"))
            vm.launch { dao.search(SearchHistory(query.trim())) }
    }
    LaunchedEffect(query) { filter = filter.copy(page = 0) }
    LaunchedEffect(query, provider, filter.page, retry) {
        listings = emptyList()
        status = ""
        delay(380)
        if (local) {
            if (filter.text != query.trim()) filter = filter.copy(text = query.trim(), page = 0)
        } else if (query.isNotBlank()) {
            status = "Looking for podcasts…"
            try {
                listings = vm.catalog.search(query.trim(), filter.page, provider)
                status = if (listings.isEmpty()) "No matches. Try a different phrase." else ""
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = "This directory couldn’t be reached."
            }
        }
    }
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(horizontal = pageInset, vertical = 12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Heading(if (id == "") "Explore" else "Podcast", id != "") {
                if (id.isEmpty()) Action(Symbols.ScanCode, "Scan CalmCast Code") { nav.go("scan") }
                else if (show != null) ShareAction { vm.podcastCard(id) }
            }
            if (show != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Art(show.art, show.title, 104.dp)
                    Column {
                        Text(show.title, style = style.titleLarge)
                        Small(show.publisher)
                        val followed = Subscription(id) in subscriptions
                        FilledTonalButton({ vm.follow(id, followed) }, shape = Finish.tile) {
                            Text(if (followed) "Following ✓" else "Follow")
                        }
                    }
                }
                Small(show.summary, Modifier.padding(top = 12.dp), 5)
                Small(
                    "$count episodes  ·  " + show.coverage,
                    Modifier.padding(vertical = 12.dp),
                    4,
                    colors.primary,
                )
            }
            OutlinedTextField(
                query,
                { query = it.take(250) },
                Modifier.fillMaxWidth(),
                colors = fieldInk(),
                placeholder = {
                    Text(if (id == "") "Search or paste an RSS URL" else "Search this podcast")
                },
                singleLine = true,
                shape = Finish.tile,
                leadingIcon = { Icon(Symbols.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty())
                        Action(Symbols.Close, "Clear search") { query = "" }
                },
                keyboardOptions =
                    androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search
                    ),
                keyboardActions =
                    androidx.compose.foundation.text.KeyboardActions(
                        onSearch = {
                            rememberSearch()
                            defaultKeyboardAction(androidx.compose.ui.text.input.ImeAction.Search)
                        }
                    ),
            )
            Spacer(Modifier.height(12.dp))
            if (id == "")
                Choice(provider, listOf("On device", "Apple", "Archive")) {
                    provider = it
                    filter = Filter()
                }
            if (query.isEmpty() && id == "") {
                Spacer(Modifier.height(8.dp))
                Choice("", categories) {
                    query = it
                    if (local) provider = "Apple"
                }
                if (history.isNotEmpty()) {
                    ItemAction("Recent searches", Symbols.History, "Clear") {
                        vm.launch { dao.eraseSearch("") }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(history) { h ->
                            InputChip(
                                false,
                                { query = h.term },
                                { Text(h.term, maxLines = 1) },
                                trailingIcon = {
                                    Icon(
                                        Symbols.Close,
                                        "Remove",
                                        Modifier.clickable { vm.launch { dao.eraseSearch(h.term) } },
                                    )
                                },
                            )
                        }
                    }
                }
            }
            if (local) {
                Spacer(Modifier.height(8.dp))
                ItemAction("Sort & filter", Symbols.Tune, filter.sort) {
                    expanded = !expanded
                }
                if (id == "" && filter.page == 0) {
                    val found =
                        shows.filter {
                            (it.title + " " + it.publisher + " " + it.category).contains(
                                query,
                                true,
                            )
                        }
                    if (found.isNotEmpty()) {
                        Section("Podcasts")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(found) { s ->
                                Column(
                                    Modifier.width(114.dp).clickable {
                                        rememberSearch()
                                        nav.go("show/" + s.id)
                                    }
                                ) {
                                    Art(s.art, s.title, 114.dp)
                                    Text(
                                        s.title,
                                        Modifier.padding(top = 6.dp),
                                        style = style.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                Section("Episodes")
            } else {
                if (query.isBlank()) Empty("Enter a topic or show to search " + provider + ".")
                if (status != "") Empty(status)
                if (status.contains("couldn’t")) SecondaryButton({ retry++ }) { Text("Retry") }
                if (pending) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Small("Indexing the available archive…")
                }
            }
        }
        if (local) {
            items(rows, key = { it.id }) { EpisodeRow(it) }
            if (rows.isEmpty())
                item {
                    Empty("No indexed episodes match. Try fewer filters or a shorter search.")
                    if (id == "")
                        TextButton({ provider = "Apple" }) { Text("Search Apple Podcasts") }
                }
        } else
            items(listings) { l ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(enabled = !pending) {
                            rememberSearch()
                            vm.index(l) { nav.go("show/$it") }
                        }
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Art(l.art, l.name)
                    Column(Modifier.weight(1f)) {
                        Text(l.name, style = style.titleMedium)
                        Small(l.author)
                        Small("Open archive", color = colors.primary)
                    }
                    Icon(Symbols.ChevronRight, null)
                }
            }
        item {
            Pages(filter.page, if (local) rows.size == filter.size else listings.size >= 30) {
                filter = filter.copy(page = it)
                vm.launch { list.scrollToItem(0) }
            }
        }
    }
    if (expanded && local)
        CalmSheet(
            title = "Sort & filter",
            onDismiss = { expanded = false },
            action = { TextButton({ expanded = false }) { Text("Done") } },
        ) {
            Filters(filter) { filter = it.copy(page = 0) }
            TextButton({ filter = Filter(text = query, show = id) }) { Text("Reset filters") }
        }
}

@Composable
fun Filters(f: Filter, change: (Filter) -> Unit) {
    fun options(list: List<String>) = listOf("Any") + list
    fun String.any() = ifEmpty { "Any" }
    fun String.value() = if (this == "Any") "" else this
    Choice(f.sort, listOf("Newest", "Oldest", "Shortest", "Longest")) { change(f.copy(sort = it)) }
    Small("Year")
    OutlinedTextField(
        f.year,
        { change(f.copy(year = it.filter(Char::isDigit).take(4))) },
        colors = fieldInk(),
        singleLine = true,
        placeholder = { Text("All years") },
    )
    Small("Topic", Modifier.padding(top = 10.dp))
    Choice(f.topic.any(), options(categories)) { change(f.copy(topic = it.value())) }
    Small("Level, pace & accent are estimates")
    Choice(f.level.any(), options(levels)) { change(f.copy(level = it.value())) }
    Choice(f.pace.any(), options(listOf("Slow", "Natural"))) { change(f.copy(pace = it.value())) }
    Choice(f.accent.any(), options(accents)) { change(f.copy(accent = it.value())) }
    Small("Length")
    Choice(f.duration.any(), options(listOf("Under 10 min", "10–30 min", "Over 30 min"))) {
        change(f.copy(duration = it.value()))
    }
    FilterChip(
        f.subtitles,
        { change(f.copy(subtitles = !f.subtitles)) },
        { Text(if (f.subtitles) "✓ With transcripts" else "With transcripts") },
    )
}

@Composable
fun Pages(page: Int, more: Boolean, go: (Int) -> Unit) {
    if (page > 0 || more)
        Row(
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton({ go(page - 1) }, enabled = page > 0) { Text("Previous") }
            Small("Page ${page+1}")
            TextButton({ go(page + 1) }, enabled = more) { Text("Next") }
        }
}
