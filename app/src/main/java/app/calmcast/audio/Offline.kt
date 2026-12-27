package app.calmcast.audio

import android.app.*
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*
import androidx.room.withTransaction
import androidx.work.*
import app.calmcast.*
import app.calmcast.data.*
import java.io.*
import java.nio.ByteOrder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.jsonObject
import okhttp3.Request
import org.vosk.*

fun Context.audio(id: String) = File(filesDir, "$id.media")

fun Context.model() = File(filesDir, "english")

const val MODEL = "english-model"
const val GENERATE = "transcribe"

fun generationKey(episode: String) = "$GENERATE-$episode"

fun autoTag(episode: String) = "automatic-subtitles-$episode"

fun schedule(
    c: Context,
    key: String,
    episode: String = "",
    wifi: Boolean = false,
    checkedAt: Long = 0L,
) {
    val req =
        OneTimeWorkRequestBuilder<Offline>()
            .setInputData(workDataOf("key" to key, "episode" to episode, "checked" to checkedAt))
            .apply { if (checkedAt > 0L) addTag(autoTag(episode)) }
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(
                        when {
                            key == MODEL || (key == GENERATE && c.audio(episode).exists()) ->
                                NetworkType.NOT_REQUIRED
                            wifi -> NetworkType.UNMETERED
                            else -> NetworkType.CONNECTED
                        }
                    )
                    .setRequiresStorageNotLow(true)
                    .build()
            )
            .build()
    val name = if (key == GENERATE) generationKey(episode) else key
    WorkManager.getInstance(c).enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, req)
}

class Offline(private val app: Context, p: WorkerParameters) : CoroutineWorker(app, p) {
    private val key = inputData.getString("key")!!
    private val episode = inputData.getString("episode").orEmpty()
    private val catalog = (app as CalmCast).catalog
    private val dao = catalog.dao

    private var detail = "CalmCast"
    private var lastUpdate = 0L
    private var lastStage = ""
    private var lastValue: Int? = null
    private val cancel by lazy { WorkManager.getInstance(app).createCancelPendingIntent(id) }

    private suspend fun foreground(title: String, percent: Int? = null) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (title == lastStage && (percent == lastValue || (lastValue != null && now - lastUpdate < 1000L))) return
        lastUpdate = now
        lastStage = title
        lastValue = percent
        val note = Alerts.progress(app, title, detail, episode, percent, cancel)
        val type =
            if (Build.VERSION.SDK_INT >= 35 && key == GENERATE)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        setForeground(ForegroundInfo(id.hashCode() and 0x7fffffff, note, type))
    }

    private fun report(success: Boolean) {
        val title = when (key) {
            MODEL -> if (success) "English subtitles are ready" else "Couldn’t prepare English subtitles"
            GENERATE -> if (success) "Subtitles ready" else "Couldn’t generate subtitles"
            else -> if (success) "Episode saved for offline listening" else "Download failed"
        }
        Alerts.post(app, Alerts.RESULTS, "$key:$episode", title, detail, episode)
    }

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            try {
                val item = if (key == MODEL) null else dao.episode(episode) ?: return@withContext Result.failure()
                detail = item?.title ?: "Built-in English voice model"
                foreground(
                    when (key) {
                        MODEL -> "Preparing built-in English subtitles"
                        GENERATE -> "Preparing subtitles"
                        else -> "Saving episode"
                    }
                )
                when (key) {
                    MODEL -> BundledEnglish.use(app) {}
                    GENERATE -> {
                        val e = requireNotNull(item)
                        if (dao.transcriptFor(episode).first() != null) return@withContext Result.success()
                        val lastCheck = inputData.getLong("checked", 0L)
                        if (
                            lastCheck > 0 && !(app as CalmCast).prefs.values.first().autoSubtitles()
                        )
                            return@withContext Result.success()
                        // Re-check delayed jobs and manual generation before opening the
                        // recognizer.
                        val recent =
                            lastCheck > 0 && System.currentTimeMillis() - lastCheck in 0L..60000L
                        if (
                            dao.transcriptFor(episode).first() == null &&
                                (recent || !Captions(catalog).retrieve(e))
                        ) {
                            ensureActive()
                            foreground("Preparing English model")
                            setProgress(workDataOf("stage" to "Preparing English model…"))
                            BundledEnglish.use(app) {
                                if (dao.transcriptFor(episode).first() == null) generate()
                            }
                        }
                    }
                    else -> {
                        val part = File(app.filesDir, "$episode.part")
                        transfer(requireNotNull(item).audio, part, 512L * 1024 * 1024, true)
                        ensureActive()
                        check(part.renameTo(app.audio(episode)))
                        dao.download(Download(episode, "Saved", app.audio(episode).length()))
                    }
                }
                ensureActive()
                report(true)
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (key != GENERATE && key != MODEL)
                    dao.download(
                        Download(episode, "Try again", File(app.filesDir, "$episode.part").length())
                    )
                if (e is IOException && runAttemptCount < 2) Result.retry()
                else {
                    ensureActive()
                    report(false)
                    Result.failure()
                }
            }
        }

    private suspend fun transfer(url: String, file: File, max: Long, resume: Boolean = false) {
        val offset = if (resume) file.length() else 0L
        val req =
            Request.Builder()
                .url(url)
                .header("Accept-Encoding", "identity")
                .apply { if (offset > 0) header("Range", "bytes=$offset-") }
                .build()
        catalog.client.newCall(req).execute().use { response ->
            if (response.code == 416) {
                file.delete()
                throw IOException("Range changed")
            }
            if (!response.isSuccessful) throw IOException()
            val append = response.code == 206 && offset > 0
            if (append)
                check(response.header("Content-Range")?.startsWith("bytes $offset-") == true)
            val body = response.body!!
            require(body.contentType()?.type != "text")
            var n = if (append) offset else 0L
            val total = if (body.contentLength() < 0) -1 else n + body.contentLength()
            require(total <= max && file.parentFile!!.usableSpace > maxOf(0, total - n) + 33554432)
            val title = if (resume) "Saving episode" else "Fetching episode audio"
            suspend fun updateTransfer() {
                val percent = if (total > 0L) (n * 100 / total).toInt().coerceIn(0, 99) else null
                foreground(title, percent)
                if (resume) dao.download(Download(episode, "Saving", n, total))
            }
            updateTransfer()
            FileOutputStream(file, append).use { out ->
                val input = body.byteStream()
                val block = ByteArray(65536)
                var last = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val k = input.read(block)
                    if (k < 0) break
                    n += k
                    require(n <= max)
                    out.write(block, 0, k)
                    if (android.os.SystemClock.elapsedRealtime() - last > 1200) {
                        updateTransfer()
                        last = android.os.SystemClock.elapsedRealtime()
                    }
                }
                if (n == 0L || total >= 0 && n != total) throw IOException()
            }
        }
    }

    private fun resourcesAvailable() {
        val memory = ActivityManager.MemoryInfo()
        app.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        check(
            !memory.lowMemory &&
                memory.availMem > 350_000_000 &&
                app.getSystemService(PowerManager::class.java).currentThermalStatus <
                    PowerManager.THERMAL_STATUS_SEVERE
        )
    }

    private suspend fun generate() {
        resourcesAvailable()
        require(app.model().isDirectory)
        val saved = app.audio(episode)
        val tmp = File(app.cacheDir, "recognition-$episode.media")
        val interim = "draft-$episode"
        try {
            val file =
                if (saved.exists()) saved
                else
                    tmp.also {
                        setProgress(workDataOf("stage" to "Fetching episode audio…"))
                        transfer(dao.episode(episode)!!.audio, it, 512L * 1024 * 1024)
                    }
            if (dao.transcriptFor(episode).first() != null) return
            dao.dropTranscript(interim)
            dao.transcript(Transcript(interim, "Vosk", true))
            var count = 0
            suspend fun collect(value: String) {
                val entries = json.parseToJsonElement(value).jsonObject.items("result")
                val rows =
                    entries.chunked(10).map {
                        TranscriptSegment(
                            interim,
                            seconds(it.first().s("start")),
                            seconds(it.last().s("end")),
                            it.joinToString(" ") { w -> w.s("word") },
                            it.joinToString(",") { w ->
                                "${seconds(w.s("start"))}-${seconds(w.s("end"))}"
                            },
                        )
                    }
                if (rows.isNotEmpty()) {
                    dao.lines(rows)
                    count += rows.size
                }
            }
            foreground("Generating subtitles")
            setProgress(workDataOf("stage" to "Generating subtitles on device…"))
            Model(app.model().absolutePath).use { model ->
                Recognizer(model, 16000f).use { recognizer ->
                    recognizer.setWords(true)
                    decode(file) { pcm, size ->
                        if (recognizer.acceptWaveForm(pcm, size)) collect(recognizer.result)
                    }
                    collect(recognizer.finalResult)
                }
            }
            check(count > 0)
            catalog.db.withTransaction {
                if (dao.transcriptFor(episode).first() != null) return@withTransaction
                dao.transcript(Transcript(episode, "Vosk", true))
                var offset = 0
                while (true) {
                    val page = dao.page(interim, "", offset).first()
                    if (page.isEmpty()) break
                    dao.lines(page.map { it.copy(id = episode) })
                    offset += page.size
                }
            }
        } finally {
            tmp.delete()
            withContext(NonCancellable) { dao.dropTranscript(interim) }
        }
    }

    private suspend fun decode(file: File, send: suspend (ShortArray, Int) -> Unit) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val track =
                (0 until extractor.trackCount).first {
                    extractor
                        .getTrackFormat(it)
                        .getString(MediaFormat.KEY_MIME)!!
                        .startsWith("audio/")
                }
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val durationUs =
                if (format.containsKey(MediaFormat.KEY_DURATION))
                    format.getLong(MediaFormat.KEY_DURATION)
                else 0L
            var lastPercent = 0
            if (durationUs > 0) {
                foreground("Generating subtitles", 0)
                setProgress(workDataOf("stage" to "Generating subtitles", "percent" to 0))
            }
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                var inputDone = false
                var frames = 0
                var phase = 0
                val info = MediaCodec.BufferInfo()
                val samples = ShortArray(4000)
                var size = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (frames++ % 300 == 0) resourcesAvailable()
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(5000)
                        if (i >= 0) {
                            val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                            if (n < 0) {
                                codec.queueInputBuffer(
                                    i,
                                    0,
                                    0,
                                    0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 5000)
                    if (o < 0) continue
                    val f = codec.outputFormat
                    val rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    require(
                        channels in 1..8 &&
                            rate in 8000..192000 &&
                            (!f.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
                                f.getInteger(MediaFormat.KEY_PCM_ENCODING) ==
                                    AudioFormat.ENCODING_PCM_16BIT)
                    )
                    val buffer = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    while (buffer.remaining() >= 2 * channels) {
                        var mono = 0
                        repeat(channels) { mono += buffer.short }
                        phase += 16000
                        while (phase >= rate) {
                            samples[size++] = (mono / channels).toShort()
                            phase -= rate
                            if (size == samples.size) {
                                send(samples, size)
                                size = 0
                            }
                        }
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (durationUs > 0) {
                        val percent =
                            (100.0 * info.presentationTimeUs / durationUs).toInt().coerceIn(0, 99)
                        if (percent > lastPercent) {
                            lastPercent = percent
                            foreground("Generating subtitles", percent)
                            setProgress(
                                workDataOf("stage" to "Generating subtitles", "percent" to percent)
                            )
                        }
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                if (size > 0) send(samples, size)
            } finally {
                codec.release()
            }
        } finally {
            extractor.release()
        }
    }
}
