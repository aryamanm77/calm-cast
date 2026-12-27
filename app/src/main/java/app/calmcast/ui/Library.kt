package app.calmcast.ui

import app.calmcast.codes.*

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.calmcast.data.*
import app.calmcast.data.Collection

@Composable
fun Library() {
    val vm = VM.current
    val nav = Nav.current
    val dao = vm.dao
    val shows = watch(initial = emptyList()) { dao.podcasts() }
    val subs = watch(initial = emptyList()) { dao.subscriptions() }
    val folders = watch(initial = emptyList()) { dao.collections() }
    var create by remember { mutableStateOf(false) }
    val links =
        listOf(
            "Continue listening" to Symbols.Headphones,
            "Queue" to Symbols.QueueMusic,
            "Favourite episodes" to Symbols.FavoriteBorder,
            "Downloads" to Symbols.Download,
            "Recently played" to Symbols.History,
            "Saved transcripts" to Symbols.Subtitles,
            "Bookmarks" to Symbols.BookmarkBorder,
            "Completed" to Symbols.CheckCircleOutline,
        )
    LazyVerticalGrid(
        GridCells.Adaptive(280.dp),
        contentPadding = PaddingValues(horizontal = pageInset, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Heading("Library") }
        items(links.take(4)) { (name, icon) -> ItemAction(name, icon) { nav.go("shelf/$name") } }
        item(span = { GridItemSpan(maxLineSpan) }) { Section("History & saved items") }
        items(links.drop(4)) { (name, icon) -> ItemAction(name, icon) { nav.go("shelf/$name") } }
        item(span = { GridItemSpan(maxLineSpan) }) { Section("Collections") }
        items(folders) { folder ->
            ItemAction(folder.name, Symbols.FolderOpen) {
                nav.go("shelf/" + Uri.encode("folder:" + folder.name))
            }
        }
        item { ItemAction("New collection", Symbols.Add) { create = true } }
        item(span = { GridItemSpan(maxLineSpan) }) { Section("Followed podcasts") }
        if (subs.isEmpty())
            item { ItemAction("Find a podcast", Symbols.Explore) { nav.go("Explore") } }
        items(shows.filter { Subscription(it.id) in subs }) { PodcastRow(it) }
    }
    if (create) NewFolder { create = false }
}

@Composable
fun NewFolder(e: Episode? = null, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val vm = VM.current
    CalmDialog(
        onDismissRequest = close,
        title = { Text("New collection") },
        text = {
            OutlinedTextField(
                name,
                { name = it.take(55) },
                colors = fieldInk(),
                label = { Text("Name") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                {
                    vm.launch {
                        vm.dao.create(Collection(name.trim()))
                        e?.let { vm.dao.add(CollectionEpisode(name.trim(), it.id)) }
                    }
                    close()
                },
                enabled = name.isNotBlank(),
            ) {
                Text("Create")
            }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
fun Shelf(name: String) {
    val vm = VM.current
    val dao = vm.dao
    val nav = Nav.current
    val p = Pref.current
    val folder = name.substringAfter("folder:", "")
    var page by rememberSaveable { mutableIntStateOf(0) }
    val f = Filter(shelf = name, collection = folder, page = page)
    val rows = watch(f to p, emptyList()) { dao.browse(f.sql(p)) }
    val marks = watch(initial = emptyList()) { dao.bookmarks() }
    val q = watch(initial = emptyList()) { dao.queue() }
    val state = rememberLazyListState()
    var deleting by remember { mutableStateOf(false) }
    LazyColumn(
        state = state,
        contentPadding = PaddingValues(horizontal = pageInset, vertical = 14.dp),
    ) {
        item {
            Heading(folder.ifBlank { name }, true) {
                if (folder.isNotEmpty() || name == "Queue") ShareAction { vm.playlistCard(folder) }
                if (folder != "")
                    Action(Symbols.DeleteOutline, "Delete collection") { deleting = true }
            }
        }
        if (name == "Bookmarks") {
            if (marks.isEmpty()) item { Empty("Bookmark a moment in the player to return here.") }
            items(marks) { b ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        ItemAction(b.label, Symbols.Bookmark, b.position.time()) {
                            vm.playId(b.id, b.position) { nav.go("player") }
                        }
                    }
                    Action(Symbols.DeleteOutline, "Remove bookmark") {
                        vm.launch { dao.removeBookmark(b) }
                    }
                }
            }
        } else {
            if (rows.isEmpty())
                item {
                    Empty(
                        "Nothing here yet. Browse Explore or use the episode options to add a listen."
                    )
                }
            items(rows, key = { it.id }) { e ->
                EpisodeRow(e)
                when (name) {
                    "Downloads" -> DownloadOptions(e)
                    "Queue" ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            val index = q.indexOfFirst { it.id == e.id }
                            Action(Symbols.ArrowUpward, "Move up", index > 0) {
                                vm.launch { dao.swap(q[index], q[index - 1]) }
                            }
                            Action(
                                Symbols.ArrowDownward,
                                "Move down",
                                index >= 0 && index < q.lastIndex,
                            ) {
                                vm.launch { dao.swap(q[index], q[index + 1]) }
                            }
                            Action(Symbols.Close, "Remove from queue") {
                                vm.launch { dao.dequeue(PlaybackQueue(e.id)) }
                            }
                        }
                    "Recently played",
                    "Continue listening",
                    "Completed" ->
                        TextButton({ vm.launch { dao.forget(e.id) } }) {
                            Text("Clear from history")
                        }
                }
                if (folder != "")
                    TextButton({ vm.launch { dao.unlink(CollectionEpisode(folder, e.id)) } }) {
                        Text("Remove from collection")
                    }
                HorizontalDivider()
            }
            item {
                Pages(page, rows.size == f.size) {
                    page = it
                    vm.launch { state.scrollToItem(0) }
                }
            }
        }
    }
    if (deleting)
        Confirm(
            "Delete this collection?",
            "The episodes will remain in the catalogue.",
            { deleting = false },
        ) {
            vm.launch { dao.remove(Collection(folder)) }
            nav.popBackStack()
        }
}

@Composable
fun DownloadOptions(e: Episode) {
    val vm = VM.current
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val d = downloads.find { it.id == e.id }
    if (d == null) ItemAction("Download episode", Symbols.Download) { vm.download(e) }
    else
        Row(verticalAlignment = Alignment.CenterVertically) {
            Small(
                d.state +
                    "  ·  " +
                    d.bytes / 1048576 +
                    " MB" +
                    if (d.total > 0) " / ${d.total/1048576} MB" else "",
                Modifier.weight(1f),
            )
            if (d.state != "Saved") {
                val active = d.state in listOf("Waiting", "Saving")
                TextButton({ if (active) vm.stopDownload(e.id, false) else vm.download(e) }) {
                    Text(if (active) "Pause" else "Resume")
                }
            }
            Action(
                if (d.state == "Saved") Symbols.DeleteOutline else Symbols.Close,
                if (d.state == "Saved") "Delete download" else "Cancel download",
            ) {
                vm.stopDownload(e.id, true)
            }
        }
}

@Composable
fun EpisodeMenu(e: Episode, close: () -> Unit) {
    val vm = VM.current
    val dao = vm.dao
    val nav = Nav.current
    val saved = watch(initial = emptyList()) { dao.stars() }.any { it.id == e.id }
    val queued = watch(initial = emptyList()) { dao.queue() }.any { it.id == e.id }
    val folders = watch(initial = emptyList()) { dao.collections() }
    val members = watch(initial = emptyList()) { dao.members() }
    var create by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 10.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Art(e.art, e.show)
            Column(Modifier.weight(1f)) {
                Text(e.title, style = style.titleMedium)
                Small(e.info())
            }
            PlayButton {
                close()
                nav.listen(vm, e)
            }
        }
        ItemAction("Share Code", Symbols.GraphicEq) {
            close()
            vm.shareCode { vm.podcastCard(e.showId,e) }
        }
        ItemAction(e.show, Symbols.Podcasts) {
            close()
            nav.go("show/" + e.showId)
        }
        if (e.description != "") {
            var expanded by rememberSaveable(e.id) { mutableStateOf(false) }
            ItemAction(
                "Episode description",
                Symbols.Article,
                if (expanded) "Hide" else "Read",
            ) {
                expanded = !expanded
            }
            if (expanded)
                Text(
                    e.description,
                    Modifier.padding(vertical = 12.dp),
                    style = style.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outlineVariant)
        ItemAction(
            if (saved) "Remove favourite" else "Save favourite",
            Symbols.FavoriteBorder,
        ) {
            vm.star(e, saved)
        }
        ItemAction(if (queued) "Remove from queue" else "Add to queue", Symbols.QueueMusic) {
            vm.launch {
                if (queued) dao.dequeue(PlaybackQueue(e.id)) else dao.enqueue(PlaybackQueue(e.id))
            }
        }
        DownloadOptions(e)
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outlineVariant)
        ItemAction("More like this", Symbols.ThumbUpOffAlt) {
            vm.launch { dao.feedback(Feedback(e.id, e.showId, true)) }
            close()
        }
        ItemAction("Not interested", Symbols.ThumbDownOffAlt) {
            vm.launch { dao.feedback(Feedback(e.id, e.showId, false)) }
            close()
        }
        Section("Collections")
        folders.forEach { folder ->
            val member = CollectionEpisode(folder.name, e.id)
            ItemAction(
                folder.name,
                if (member in members) Symbols.Check else Symbols.Add,
            ) {
                vm.launch { if (member in members) dao.unlink(member) else dao.add(member) }
            }
        }
        ItemAction("New collection", Symbols.CreateNewFolder) { create = true }
    }
    if (create) NewFolder(e) { create = false }
}
