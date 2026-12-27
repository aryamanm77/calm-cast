package app.calmcast.codes

import app.calmcast.ListeningModel
import app.calmcast.data.*
import app.calmcast.ui.time
import kotlinx.coroutines.flow.first
import okhttp3.Request

internal fun wordCard(row: Collocation) =
    Card(Code(Kind.Word,listOf(row.id)),row.phrase,row.category)

internal fun practiceCard(rows: List<Collocation>, kind: Kind = Kind.Practice): Card {
    if (rows.isEmpty()) throw Capacity("Add phrases before sharing this collection.")
    val first = rows.first()
    val title = when(kind) {
        Kind.Verb -> first.verb
        Kind.Category -> first.category
        else -> "Shadowing practice"
    }
    val ids = if (kind == Kind.Practice) rows.map { it.id } else listOf(first.id)
    return Card(Code(kind,ids),title,if (rows.size == 1) first.phrase else "${rows.size} phrases")
}

internal suspend fun ListeningModel.podcastCard(showId: String, e: Episode? = null, at: Long? = null): Card {
    val show = requireNotNull(dao.podcast(showId))
    require(e == null || e.showId == showId)
    val src = dao.sources().firstOrNull { it.showId == showId }
    val kind = when { e == null -> Kind.Show; at == null -> Kind.Episode; else -> Kind.Moment }
    val ids = listOfNotNull(showId.take(16), e?.id?.take(16))
    // Only public directory IDs can leave the phone. Never include a feed or enclosure URL.
    val hint = when {
        src == null -> ""
        src.provider.startsWith("Apple:") -> "a"+src.provider.substringAfter(':')
        src.provider == "Archive" -> "i"+src.address.substringAfterLast('/')
        else -> ""
    }.takeIf { it.length <= Wave.MAX - 8*ids.size - (if (at==null) 0 else 4) }.orEmpty()
    if (at != null && (at < 0 || at > 0xffffffffL || (e != null && e.duration>0 && at>e.duration)))
        throw Capacity("Choose a position within this episode.")
    return Card(Code(kind,ids,at ?: 0,hint),e?.title ?: show.title,
        if (e==null) show.publisher else show.title + (at?.let { "  ·  "+it.time() } ?: ""),
        e?.art?.ifBlank { show.art } ?: show.art)
}

internal suspend fun ListeningModel.playlistCard(folder: String): Card {
    val entries = dao.browse(Filter(collection=folder,shelf=if(folder.isBlank()) "Queue" else "",size=5).sql()).first()
    if (entries.isEmpty()) throw Capacity("Add an episode before sharing.")
    return Card(Code(Kind.Playlist,entries.map { it.id.take(16) }),"Shared episodes",
        if(entries.size==1) entries.first().show else "${entries.size} episodes",entries.first().art)
}

internal data class Destination(
    val words: List<Collocation> = emptyList(),
    val episodes: List<Episode> = emptyList(),
    val show: Podcast? = null,
)

internal class Missing(val canFetch: Boolean) : Exception()

private fun localListing(prefix: String) = starters.singleOrNull { hash(it.url).startsWith(prefix) }

// Called only on explicit retry. No scanned URL is executed or passed to the feed importer.
private fun Catalog.directoryListing(code: Code): Listing? {
    val id = code.ids.first()
    localListing(id)?.let { return it }
    val hint = code.hint
    if (hint.startsWith("i")) {
        val key = hint.drop(1)
        require(hash("ia:$key").startsWith(id))
        return Listing("Archive","","","https://archive.org/metadata/$key",provider="Archive")
    }
    if (!hint.startsWith("a")) return null
    val key=hint.drop(1)
    val request = Request.Builder().url("https://itunes.apple.com/lookup?id=$key&entity=podcast").build()
    return client.newCall(request).execute().use { response ->
        check(response.isSuccessful)
        response.body!!.document().items("results").firstNotNullOfOrNull {
            val feed = secure(it.s("feedUrl"))
            if (it.s("collectionId") != key || feed.isEmpty() || !hash(feed).startsWith(id)) null
            else Listing(it.s("collectionName"), it.s("artistName"),secure(it.s("artworkUrl600")),
                feed,provider="Apple:$key")
        }
    }
}

internal suspend fun ListeningModel.resolveCode(code: Code, fetch: Boolean): Destination {
    if (code.kind.wire <= Kind.Practice.wire) {
        val library = wordIndex.value ?: words.load().also { wordIndex.compareAndSet(null, it) }
        return Destination(words=code.words(library))
    }
    suspend fun episode(key: String): Episode? {
        val results=dao.codeEpisodes(key)
        require(results.size <= 1)
        return results.firstOrNull()
    }
    if (code.kind == Kind.Playlist) {
        return Destination(episodes=code.ids.map { episode(it) ?: throw Missing(false) })
    }
    val key=code.ids.first()
    val show = dao.podcasts().first().filter { it.id.startsWith(key) }.also { require(it.size<=1) }.firstOrNull()
    if (show != null) {
        if (code.kind == Kind.Show) return Destination(show=show)
        episode(code.ids[1])?.let {
            require(it.showId == show.id && (it.duration<=0 || code.ms<=it.duration))
            return Destination(episodes=listOf(it),show=show)
        }
    }
    val src = dao.sources().find { it.showId == show?.id }
    if (!fetch) throw Missing(src != null || localListing(key)!=null || code.hint.isNotEmpty())
    val listing = if (src != null && show != null)
        Listing(show.title,show.publisher,show.art,src.address,show.category,show.accent,src.provider)
    else catalog.directoryListing(code) ?: throw Missing(false)
    require(catalog.index(listing).startsWith(key))
    return resolveCode(code,false)
}
