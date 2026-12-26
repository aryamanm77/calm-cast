package app.calmcast.data

import java.io.InputStream
import java.security.MessageDigest
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

fun hash(value: String) =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") {
        "%02x".format(it)
    }

fun secure(raw: String?, base: String? = null): String {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 4096 } ?: return ""
    val u = (value.toHttpUrlOrNull() ?: base?.toHttpUrlOrNull()?.resolve(value)) ?: return ""
    if (
        u.username.isNotEmpty() ||
            u.password.isNotEmpty() ||
            u.host == "localhost" ||
            u.host.endsWith(".local") ||
            u.port !in listOf(80, 443)
    )
        return ""
    return u.newBuilder().scheme("https").port(443).fragment(null).build().toString()
}

val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

fun JsonObject.s(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

fun JsonObject.items(key: String) =
    (this[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

private val html = Regex("<[^>]{1,1000}>")

fun clean(v: String) =
    v.replace(html, " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ")
        .trim()

fun seconds(v: String): Long {
    val a = v.trim().replace(',', '.').split(':')
    if (a.size !in 1..3) return 0
    return (a.fold(0.0) { t, x -> 60 * t + (x.toDoubleOrNull() ?: return 0) } * 1000)
        .toLong()
        .coerceAtLeast(0)
}

fun dateMillis(value: String): Long {
    val v = value.trim()
    return runCatching {
            ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }
        .getOrNull()
        ?: runCatching { Instant.parse(v).toEpochMilli() }.getOrNull()
        ?: runCatching {
                LocalDate.parse(v.take(10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }
            .getOrDefault(0)
}

data class Page(val podcast: Podcast, val next: String?, val count: Int)

data class Batch(val episodes: List<Episode>, val chapters: List<Chapter>)

private class Item {
    var title = ""
    var guid = ""
    var audio = ""
    var artwork = ""
    var published = 0L
    var duration = 0L
    var description = ""
    var speaker = ""
    var topics = ""
    var chapters = ""
    val links = linkedSetOf<String>()
    val marks = mutableListOf<Pair<Long, String>>()
}

class RssReader {
    suspend fun parse(
        input: InputStream,
        base: String,
        seed: Podcast,
        emit: suspend (Podcast, Batch) -> Unit,
    ): Page {
        val p = XmlPullParserFactory.newInstance().newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        if (p.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL))
            p.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        check(!p.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL))
        p.setInput(input, null)
        fun attr(key: String) = p.getAttributeValue(null, key).orEmpty()
        var show = seed
        var next: String? = null
        var count = 0
        var item: Item? = null
        val batch = mutableListOf<Episode>()
        val marks = mutableListOf<Chapter>()
        val seen = hashSetOf<String>()
        val audioSeen = hashSetOf<String>()
        val value = StringBuilder()
        var channel = false
        suspend fun flush() {
            if (batch.isEmpty()) return
            emit(show, Batch(batch.toList(), marks.toList()))
            batch.clear()
            marks.clear()
        }
        while (true) {
            when (p.nextToken()) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.DOCDECL -> error("Unsafe feed")
                XmlPullParser.START_TAG -> {
                    require(p.depth <= 48)
                    value.clear()
                    val i = item
                    when (p.name.lowercase()) {
                        "channel",
                        "feed" -> channel = true
                        "item",
                        "entry" -> item = Item()
                        "link",
                        "atom:link" ->
                            when (attr("rel")) {
                                "next",
                                "next-archive",
                                "prev-archive" ->
                                    if (i == null && next == null)
                                        next = secure(attr("href"), base).ifEmpty { null }
                                "enclosure" -> i?.audio = secure(attr("href"), base)
                            }
                        "media:content",
                        "enclosure" ->
                            if (
                                i != null &&
                                    i.audio.isBlank() &&
                                    !attr("type").startsWith("image") &&
                                    !attr("type").startsWith("video")
                            )
                                i.audio = secure(attr("url"), base)
                        "itunes:image",
                        "media:thumbnail" -> {
                            val a = secure(attr("href").ifBlank { attr("url") }, base)
                            if (a.isNotEmpty()) {
                                if (i == null) show = show.copy(art = a) else i.artwork = a
                            }
                        }
                        "itunes:category" ->
                            if (i == null && !show.category.contains(attr("text"), true))
                                show =
                                    show.copy(
                                        category =
                                            (show.category + " " + attr("text")).trim().take(250)
                                    )
                        "podcast:transcript",
                        "transcript",
                        "psc:transcript",
                        "media:subtitles" -> {
                            val url = secure(attr("url").ifBlank { attr("href") }, base)
                            if (
                                url.isNotBlank() &&
                                    attr("language").let {
                                        it.isEmpty() || it.startsWith("en", true)
                                    } &&
                                    !attr("type").contains("html") &&
                                    (i?.links?.size ?: 9) < 8
                            )
                                i?.links?.add(url)
                        }
                        "podcast:chapters" -> i?.chapters = secure(attr("url"), base)
                        "psc:chapter" ->
                            i?.marks?.add(seconds(attr("start")) to attr("title").take(300))
                    }
                }
                XmlPullParser.TEXT,
                XmlPullParser.CDSECT,
                XmlPullParser.ENTITY_REF ->
                    if (value.length < 32000)
                        value.append(p.text.orEmpty().take(32000 - value.length))
                XmlPullParser.END_TAG -> {
                    val txt = value.toString().trim()
                    val i = item
                    val key = p.name.lowercase()
                    if (i == null) {
                        if (p.depth <= 3 && txt.isNotBlank())
                            show =
                                when (key) {
                                    "title" -> show.copy(title = clean(txt).take(300))
                                    "itunes:author",
                                    "author",
                                    "managingeditor" -> show.copy(publisher = clean(txt).take(300))
                                    "description",
                                    "subtitle" -> show.copy(summary = clean(txt).take(2000))
                                    "language" -> show.copy(language = txt.take(30))
                                    else -> show
                                }
                        if (key == "url" && show.art.isEmpty()) show = show.copy(art = secure(txt))
                    } else
                        when (key) {
                            "title" -> if (i.title.isEmpty()) i.title = clean(txt).take(400)
                            "id",
                            "guid" -> i.guid = txt.take(1000)
                            "pubdate",
                            "published",
                            "dc:date" -> i.published = dateMillis(txt)
                            "duration",
                            "itunes:duration" -> i.duration = seconds(txt)
                            "description",
                            "summary",
                            "content:encoded",
                            "itunes:summary" ->
                                if (i.description.isEmpty()) i.description = clean(txt).take(7000)
                            "itunes:author",
                            "podcast:person",
                            "dc:creator" -> i.speaker = (i.speaker + " " + txt).trim().take(400)
                            "category",
                            "itunes:keywords" -> i.topics = (i.topics + " " + txt).trim().take(400)
                            "item",
                            "entry" -> {
                                item = null
                                val guid = i.guid.ifBlank { i.audio.substringBefore('?') }
                                if (
                                    i.audio.isNotBlank() &&
                                        i.title.isNotBlank() &&
                                        seen.add(guid) &&
                                        audioSeen.add(i.audio)
                                ) {
                                    val id = hash(show.id + "|" + guid)
                                    val text = show.title + " " + i.title
                                    val slow =
                                        text.contains("slow", true) ||
                                            show.category.contains("Slow English")
                                    val level =
                                        if (slow || text.contains("beginner", true)) "Beginner"
                                        else if (text.contains("English", true)) "Intermediate"
                                        else "Advanced"
                                    batch +=
                                        Episode(
                                            id,
                                            show.id,
                                            guid,
                                            i.title,
                                            show.title,
                                            show.publisher,
                                            i.audio,
                                            i.artwork.ifBlank { show.art },
                                            i.published,
                                            i.duration,
                                            i.description,
                                            show.category + " " + i.topics,
                                            i.speaker,
                                            i.links.joinToString("\n"),
                                            i.chapters,
                                            show.accent,
                                            level,
                                            if (slow) "Slow" else "Natural",
                                        )
                                    marks += i.marks.map { Chapter(id, it.first, it.second) }
                                    count++
                                    if (batch.size == 75) flush()
                                }
                            }
                        }
                    value.clear()
                }
            }
        }
        require(channel)
        flush()
        return Page(show, next, count)
    }
}

object ArchiveReader {
    fun read(doc: JsonObject): Pair<Podcast, Batch> {
        val m = doc["metadata"]!!.jsonObject
        val key = m.s("identifier")
        require(key.matches(Regex("[a-zA-Z0-9_.-]+")))
        val show =
            Podcast(
                hash("ia:$key"),
                m.s("title").ifEmpty { key },
                m.s("creator"),
                "https://archive.org/services/img/$key",
                "Internet Archive",
                m.s("language"),
                summary = clean(m.s("description")).take(2000),
                coverage = "Public audio files in this Archive item",
            )
        val files =
            doc.items("files").filter { it.s("private") != "true" && it.s("name").isNotEmpty() }
        fun url(name: String) =
            "https://archive.org/download/$key/"
                .toHttpUrlOrNull()!!
                .newBuilder()
                .addPathSegments(name)
                .build()
                .toString()
        val episodes =
            files
                .filter {
                    it.s("name").substringAfterLast('.').lowercase() in
                        listOf("mp3", "m4a", "aac", "ogg", "flac", "wav", "opus")
                }
                .sortedBy { !it.s("name").endsWith(".mp3", true) }
                .distinctBy { it.s("original").ifEmpty { it.s("name") }.substringBeforeLast('.') }
                .map {
                    val n = it.s("name")
                    val stem = n.substringBeforeLast('.')
                    val subs =
                        files
                            .filter { f ->
                                f.s("name").substringBeforeLast('.') == stem &&
                                    f.s("name").substringAfterLast('.') in
                                        listOf("vtt", "srt", "json")
                            }
                            .joinToString("\n") { f -> url(f.s("name")) }
                    Episode(
                        hash("$key/$n"),
                        show.id,
                        n,
                        it.s("title").ifEmpty { stem },
                        show.title,
                        show.publisher,
                        url(n),
                        show.art,
                        dateMillis(it.s("date").ifEmpty { m.s("date") }),
                        seconds(it.s("length")),
                        show.summary,
                        show.category,
                        captions = subs,
                        level = "Advanced",
                        pace = "Natural",
                    )
                }
        return show to Batch(episodes, emptyList())
    }
}
