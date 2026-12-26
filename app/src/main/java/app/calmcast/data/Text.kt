package app.calmcast.data

import androidx.room.withTransaction
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import okhttp3.*

interface TranscriptProvider {
    fun parse(id: String, source: String): List<TranscriptSegment>
}

object TimedText : TranscriptProvider {
    private val stamp =
        Regex("""(?m)^(\d[\d:.,]*)\s*-->\s*([\d:.,]+)[^\n]*\n([\s\S]*?)(?=\n\s*\n)""")

    override fun parse(id: String, source: String): List<TranscriptSegment> {
        val body = source.trimStart('\uFEFF', ' ', '\r', '\n').replace("\r", "")
        val rows =
            if (body.startsWith("[") || body.startsWith("{")) {
                val root = json.parseToJsonElement(body)
                val entries =
                    if (root is JsonArray) root.mapNotNull { it as? JsonObject }
                    else
                        root.jsonObject.items("segments").ifEmpty {
                            root.jsonObject.items("transcript")
                        }
                entries.map { r ->
                    val start = seconds(r.s("startTime").ifEmpty { r.s("start") })
                    val end = seconds(r.s("endTime").ifEmpty { r.s("end") })
                    val line = clean(r.s("body").ifEmpty { r.s("text") })
                    val words =
                        r.items("words").joinToString(",") {
                            seconds(it.s("start")).toString() + "-" + seconds(it.s("end"))
                        }
                    TranscriptSegment(id, start, end, line, words)
                }
            } else
                stamp
                    .findAll(body + "\n\n")
                    .take(50000)
                    .map {
                        val (a, b, t) = it.destructured
                        TranscriptSegment(id, seconds(a), seconds(b), clean(t))
                    }
                    .toList()
        return rows
            .filter { it.end > it.start && it.line.isNotBlank() && it.line.length <= 8192 }
            .distinctBy { it.start }
            .sortedBy { it.start }
    }
}

fun TranscriptSegment.active(position: Long) = position in start until end

fun List<TranscriptSegment>.at(position: Long): TranscriptSegment? {
    val r = binarySearchBy(position) { it.start }
    return getOrNull(if (r >= 0) r else -r - 2)?.takeIf { it.active(position) }
}

@Singleton
class Captions @Inject constructor(val catalog: Catalog) {
    private val dao = catalog.dao

    private fun fetch(url: String) =
        catalog.client.newCall(Request.Builder().url(url).build()).execute().use {
            check(it.isSuccessful)
            it.body!!.bounded().bufferedReader().use { r -> r.readText() }
        }

    private val requests = MutableStateFlow<Map<String, Int>>(emptyMap())
    val searching = requests.asStateFlow()

    suspend fun retrieve(e: Episode): Boolean {
        requests.update { it + (e.id to (it.getOrDefault(e.id, 0) + 1)) }
        try {
            return retrieveOnce(e)
        } finally {
            requests.update { pending ->
                val count = pending.getValue(e.id) - 1
                if (count == 0) pending - e.id else pending + (e.id to count)
            }
        }
    }

    private suspend fun retrieveOnce(e: Episode) =
        withContext(Dispatchers.IO) {
            if (e.chapters.isNotBlank() && dao.chaptersFor(e.id).first().isEmpty()) {
                try {
                    val chapters =
                        json
                            .parseToJsonElement(fetch(e.chapters))
                            .jsonObject
                            .items("chapters")
                            .map {
                                Chapter(e.id, seconds(it.s("startTime")), it.s("title").take(300))
                            }
                    dao.chapters(chapters)
                } catch (x: CancellationException) {
                    throw x
                } catch (_: Exception) {}
            }
            if (dao.transcriptFor(e.id).first() != null) return@withContext true
            for (url in
                e.captions
                    .lines()
                    .filter { it.isNotEmpty() }
                    .sortedBy {
                        when (it.substringBefore('?').substringAfterLast('.')) {
                            "vtt" -> 0
                            "srt" -> 1
                            else -> 2
                        }
                    }) {
                try {
                    val raw = fetch(url)
                    val rows = TimedText.parse(e.id, raw)
                    if (rows.isEmpty()) continue
                    catalog.db.withTransaction {
                        // A concurrent manual fetch must not mix tracks with a completed job.
                        if (dao.transcriptFor(e.id).first() != null) return@withTransaction
                        dao.transcript(
                            Transcript(e.id, url, raw.take(512).contains("generated by", true))
                        )
                        rows.chunked(250).forEach { dao.lines(it) }
                    }
                    return@withContext true
                } catch (x: CancellationException) {
                    throw x
                } catch (_: Exception) {}
            }
            false
        }
}
