package app.calmcast.data

import androidx.room.withTransaction
import java.io.*
import java.net.*
import java.util.concurrent.TimeUnit
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import okhttp3.*
import retrofit2.Retrofit
import retrofit2.http.*

fun webClient() =
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .dns(
            object : Dns {
                override fun lookup(name: String): List<InetAddress> =
                    Dns.SYSTEM.lookup(name)
                        .filterNot {
                            it.isAnyLocalAddress ||
                                it.isLoopbackAddress ||
                                it.isLinkLocalAddress ||
                                it.isSiteLocalAddress ||
                                it.isMulticastAddress ||
                                (it is Inet6Address && it.address[0].toInt() and 254 == 252) ||
                                (it is Inet4Address &&
                                    it.address[0].toInt() == 100 &&
                                    it.address[1].toInt() and 192 == 64)
                        }
                        .ifEmpty { throw UnknownHostException("Private network") }
            }
        )
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            var request =
                chain.request().newBuilder().header("User-Agent", "CalmCast/1.0 (Android)").build()
            for (step in 0..9) {
                if (!request.url.isHttps || secure(request.url.toString()).isEmpty())
                    throw IOException("HTTPS required")
                val response = chain.proceed(request)
                if (!response.isRedirect) return@addInterceptor response
                val target = secure(response.header("Location"), request.url.toString())
                response.close()
                if (target.isEmpty()) throw IOException("Invalid location")
                request =
                    request
                        .newBuilder()
                        .url(target)
                        .removeHeader("Authorization")
                        .removeHeader("Cookie")
                        .build()
            }
            throw IOException("Too many redirects")
        }
        .build()

private class BoundedStream(input: InputStream, var remaining: Long) : FilterInputStream(input) {
    private fun limit(n: Int): Int {
        if (n > 0) {
            remaining -= n
            if (remaining < 0) throw IOException("Remote document too large")
        }
        return n
    }

    override fun read(): Int = super.read().also { if (it != -1) limit(1) }

    override fun read(b: ByteArray, off: Int, len: Int) = limit(super.read(b, off, len))
}

fun ResponseBody.bounded(mb: Int = 8): InputStream = BoundedStream(byteStream(), mb * 1024L * 1024)

fun ResponseBody.document(): JsonObject =
    bounded(16).bufferedReader().use { json.parseToJsonElement(it.readText()).jsonObject }

interface DirectoryApi {
    @Streaming
    @GET
    suspend fun results(@Url url: String, @QueryMap args: Map<String, String>): ResponseBody
}

data class Listing(
    val name: String,
    val author: String,
    val art: String,
    val url: String,
    val category: String = "",
    val accent: String = "",
    val provider: String = "RSS",
)

interface PodcastSource {
    suspend fun discover(term: String, page: Int): List<Listing>
}

class AppleSource(private val api: DirectoryApi) : PodcastSource {
    // The Search API can silently ignore offset. Keep one bounded result set for paging.
    @Volatile private var last: Pair<String, List<Listing>>? = null

    override suspend fun discover(term: String, page: Int): List<Listing> {
        require(page in 0..6)
        if (page > 0) {
            last
                ?.takeIf { it.first == term }
                ?.let {
                    return it.second.drop(page * 30).take(30)
                }
        }
        val result =
            api.results(
                    "https://itunes.apple.com/search",
                    mapOf(
                        "term" to term,
                        "media" to "podcast",
                        "entity" to "podcast",
                        "limit" to "200",
                        "country" to "US",
                    ),
                )
                .document()
        val rows =
            result
                .items("results")
                .mapNotNull {
                    val url = secure(it.s("feedUrl"))
                    if (url.isEmpty()) null
                    else
                        Listing(
                            it.s("collectionName"),
                            it.s("artistName"),
                            secure(it.s("artworkUrl600")),
                            url,
                            it.s("primaryGenreName"),
                            provider = it.s("collectionId").toLongOrNull()?.takeIf { id -> id > 0 }
                                ?.let { id -> "Apple:$id" } ?: "RSS",
                        )
                }
                .distinctBy { it.url }
        last = term to rows
        return rows.drop(page * 30).take(30)
    }
}

class InternetArchive(private val api: DirectoryApi) : PodcastSource {
    override suspend fun discover(term: String, page: Int): List<Listing> {
        val q = term.filter { it.isLetterOrDigit() || it == ' ' }.take(120)
        val result =
            api.results(
                    "https://archive.org/advancedsearch.php",
                    mapOf(
                        "q" to
                            "mediatype:audio AND (collection:podcasts OR collection:opensource_audio) AND ($q)",
                        "rows" to "30",
                        "page" to (page + 1).toString(),
                        "sort[]" to "date desc",
                        "output" to "json",
                        "fl[]" to "identifier,title,creator",
                    ),
                )
                .document()
        return result["response"]!!.jsonObject.items("docs").mapNotNull {
            val id = it.s("identifier")
            if (!id.matches(Regex("[A-Za-z0-9_.-]+"))) null
            else
                Listing(
                    it.s("title").ifEmpty { id },
                    it.s("creator"),
                    "https://archive.org/services/img/$id",
                    "https://archive.org/metadata/$id",
                    provider = "Archive",
                )
        }
    }
}

val starters =
    listOf(
        Listing(
            "6 Minute English",
            "BBC Learning English",
            "",
            "https://podcasts.files.bbci.co.uk/p02pc9tn.rss",
            "Everyday English • British English • English Conversations • Relaxing Conversations",
            "British",
        ),
        Listing(
            "Darknet Diaries",
            "",
            "",
            "https://feeds.megaphone.fm/darknetdiaries",
            "Technology • Storytelling • Documentaries",
            "American",
        ),
        Listing(
            "Short Wave",
            "NPR",
            "",
            "https://feeds.npr.org/510351/podcast.xml",
            "Science • Nature • American English",
            "American",
        ),
        Listing(
            "TED Radio Hour",
            "NPR",
            "",
            "https://feeds.npr.org/510298/podcast.xml",
            "Interviews • Culture • General Knowledge • Personal Development",
            "American",
        ),
        Listing(
            "LINUX Unplugged",
            "",
            "",
            "https://feeds.fireside.fm/linuxunplugged/rss",
            "Technology • English Conversations",
            "American",
        ),
    )

suspend fun pages(first: String, fetch: suspend (String) -> String?) {
    val seen = HashSet<String>()
    var next: String? = first
    while (next != null) {
        currentCoroutineContext().ensureActive()
        require(seen.size < 500 && seen.add(next)) { "Archive pagination loop" }
        next = fetch(next)
    }
}

internal const val FEED_INTERVAL_MS = 15L * 60_000L

internal fun feedDue(checked: Long?, now: Long): Boolean =
    checked == null || checked <= 0 || checked > now || now - checked >= FEED_INTERVAL_MS

@Singleton
class Catalog @Inject constructor(val db: LibraryDb, val client: OkHttpClient) {
    val dao = db.store()
    private val serial = Mutex()
    private val api =
        Retrofit.Builder()
            .baseUrl("https://itunes.apple.com/")
            .client(client)
            .build()
            .create(DirectoryApi::class.java)
    val providers = mapOf("Apple" to AppleSource(api), "Archive" to InternetArchive(api))

    suspend fun search(term: String, page: Int, provider: String) =
        withContext(Dispatchers.IO) {
            if (term.startsWith("https://"))
                listOf(Listing("Open podcast feed", term, "", secure(term)))
            else providers.getValue(provider).discover(term, page)
        }

    suspend fun refresh(force: Boolean = false): Boolean = supervisorScope {
        val followed = dao.subscriptions().first().mapTo(hashSetOf()) { it.showId }
        val sources = dao.sources()
        val priority = sources.filter { it.showId in followed }.mapTo(hashSetOf()) { it.address }
        val saved =
            sources.mapNotNull { src ->
                dao.podcast(src.showId)?.let {
                    Listing(
                        it.title,
                        it.publisher,
                        it.art,
                        src.address,
                        it.category,
                        it.accent,
                        src.provider,
                    )
                }
            }
        val permits = Semaphore(2)
        (starters + saved)
            .distinctBy { it.url }
            .sortedByDescending { it.url in priority }
            .map { listing ->
                async(Dispatchers.IO) {
                    permits.withPermit {
                        try {
                            if (!force && !feedDue(dao.state(listing.url)?.checked, System.currentTimeMillis()))
                                return@withPermit true
                            index(listing, force)
                            true
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            false
                        }
                    }
                }
            }
            .awaitAll()
            .all { it }
    }

    private suspend fun commit(p: Podcast, batch: Batch, l: Listing) =
        db.withTransaction {
            dao.put(p)
            dao.source(PodcastSourceRecord(p.id, l.url, l.provider))
            batch.episodes.chunked(500).forEach { page ->
                val saved = dao.savedLinks(page.map { it.id }).associateBy { it.id }
                dao.episodes(
                    page.map { item ->
                        val prior = saved[item.id]
                        if (prior == null) item
                        else
                            item.copy(
                                website = prior.website,
                                subtitleLinks = prior.subtitleLinks,
                                offersCC = item.offersCC || prior.offersCC,
                            )
                    }
                )
            }
            if (batch.chapters.isNotEmpty()) dao.chapters(batch.chapters)
        }

    suspend fun index(l: Listing, force: Boolean = false): String =
        withContext(Dispatchers.IO) {
            require(secure(l.url).isNotEmpty())
            var podcast =
                Podcast(hash(l.url), l.name, l.author, l.art, l.category, accent = l.accent)
            var pageCount = 0
            pages(l.url) { url ->
                pageCount++
                val prior = dao.state(url)
                val req =
                    Request.Builder()
                        .url(url)
                        .apply {
                            header("Cache-Control", "no-cache")
                            if (!force) {
                                prior?.etag?.let { header("If-None-Match", it) }
                                prior?.modified?.let { header("If-Modified-Since", it) }
                            }
                        }
                        .build()
                client.newCall(req).execute().use { res ->
                    val now = System.currentTimeMillis()
                    if (!force && res.code == 304 && prior != null) {
                        dao.sync(prior.copy(checked = now))
                        if (l.provider == "Archive")
                            podcast =
                                dao.podcast(hash("ia:" + url.substringAfterLast('/'))) ?: podcast
                        else podcast = dao.podcast(podcast.id) ?: podcast
                        return@use prior.next
                    }
                    if (!res.isSuccessful) throw IOException("Source unavailable")
                    var next: String? = null
                    if (l.provider == "Archive") {
                        val (show, batch) = ArchiveReader.read(res.body!!.document())
                        require(batch.episodes.isNotEmpty())
                        batch.episodes.chunked(75).forEach {
                            commit(show, Batch(it, emptyList()), l)
                        }
                        podcast = show
                    } else {
                        val page =
                            RssReader().parse(
                                res.body!!.bounded(48),
                                res.request.url.toString(),
                                podcast,
                            ) { show, batch ->
                                currentCoroutineContext().ensureActive()
                                serial.withLock { commit(show, batch, l) }
                            }
                        next = page.next
                        require(page.count > 0 || next != null || pageCount > 1)
                        podcast = page.podcast
                        dao.put(
                            podcast.copy(
                                coverage =
                                    if (next != null) "More pages available"
                                    else if (pageCount > 1)
                                        "All $pageCount linked pages indexed • publisher may limit history"
                                    else
                                        "All available feed entries • earlier releases may be missing"
                            )
                        )
                    }
                    dao.sync(
                        SynchronizationState(
                            url,
                            res.header("ETag"),
                            res.header("Last-Modified"),
                            next,
                            now,
                        )
                    )
                    next
                }
            }
            podcast.id
        }
}
