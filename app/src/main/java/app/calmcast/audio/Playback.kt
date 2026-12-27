@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.calmcast.audio

import android.app.PendingIntent
import android.content.*
import android.net.*
import android.os.SystemClock
import androidx.media3.common.*
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.*
import androidx.media3.datasource.cache.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.*
import app.calmcast.*
import app.calmcast.data.*
import app.calmcast.widgets.PlayerWidgets
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.OkHttpClient

fun Map<String, String>.autoSubtitles() =
    this["Fetch transcripts"] != "Manual" &&
        this["Subtitles"] != "Off" &&
        this["Player mode"] != "Audio only"

// Called once per media transition, not on every pause/resume or UI recomposition.
internal suspend fun resolvePlaybackText(
    episode: Episode,
    now: StateFlow<Now>,
    settings: () -> Map<String, String>,
    captions: Captions,
    enqueue: (wifiOnly: Boolean, checkedAt: Long) -> Unit,
) {
    if (settings()["Fetch transcripts"] == "Manual") return
    if (captions.retrieve(episode) || !settings().autoSubtitles()) return
    val checkedAt = System.currentTimeMillis()
    // A restored selection does not imply the user has started listening.
    now.first { it.episode?.id == episode.id && it.playing }
    if (captions.catalog.dao.transcriptFor(episode.id).first() != null) return
    currentCoroutineContext().ensureActive()
    val latest = settings()
    if (latest.autoSubtitles() && now.value.episode?.id == episode.id)
        enqueue(latest["Wi-Fi only"] == "On", checkedAt)
}

data class Now(
    val episode: Episode? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val position: Long = 0,
    val total: Long = 0,
    val error: String? = null,
    val repeating: Boolean = false,
)

@Singleton
class Sound @Inject constructor() {
    val narration = MutableStateFlow(Narration())
    val wordsSelected = MutableStateFlow(false)
    val now = MutableStateFlow(Now())
    val timer = MutableStateFlow(GentleTimer())
    val checkIn = MutableStateFlow<String?>(null)
    var service: ListeningService? = null

    internal val dismissals = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun dismissNowPlaying() {
        service?.dismissPlayback()
        // A controller can disconnect while a drag is in progress.
        now.value = Now()
        wordsSelected.value = false
        timer.value = GentleTimer()
        dismissals.tryEmit(Unit)
    }

    fun session(minutes: Int) {
        timer.update { it.copy(duration = minutes * 60000L, elapsed = 0) }
    }

    fun sleep(minutes: Int) {
        timer.update {
            it.copy(
                deadline = if (minutes == 0) 0 else SystemClock.elapsedRealtime() + minutes * 60000L
            )
        }
    }

    fun seek(pos: Long) {
        service?.player?.seekTo(pos.coerceAtLeast(0))
    }

    fun toggle() {
        service?.usePodcast()
        service?.player?.let {
            if (
                it.playWhenReady && it.playbackState != Player.STATE_ENDED && it.playerError == null
            )
                it.pause()
            else {
                if (it.playbackState == Player.STATE_IDLE) it.prepare()
                if (it.playbackState == Player.STATE_ENDED) it.seekTo(0)
                it.play()
            }
        }
    }

    fun repeat() {
        service?.player?.let {
            it.repeatMode =
                if (it.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF
                else Player.REPEAT_MODE_ONE
        }
    }
}

@Singleton
class Streams @Inject constructor(@ApplicationContext val app: Context, val client: OkHttpClient) {
    private var cache: SimpleCache? = null
    private var factory: CacheDataSource.Factory? = null

    @Synchronized
    fun source(mb: Long): DefaultDataSource.Factory {
        val disk =
            cache
                ?: SimpleCache(
                        File(app.cacheDir, "audio"),
                        LeastRecentlyUsedCacheEvictor(mb * 1024L * 1024),
                        StandaloneDatabaseProvider(app),
                    )
                    .also { cache = it }
        val upstream = OkHttpDataSource.Factory(client)
        val data =
            CacheDataSource.Factory()
                .setCache(disk)
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        factory = data
        return DefaultDataSource.Factory(app, data)
    }

    fun clear() {
        cache?.let { c -> c.keys.forEach { c.removeResource(it) } }
    }

    fun usage() = cache?.cacheSpace ?: 0

    fun preload(url: String) {
        val net = app.getSystemService(ConnectivityManager::class.java)
        if (
            net.isActiveNetworkMetered ||
                net.getNetworkCapabilities(net.activeNetwork)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true
        )
            return
        val source = factory?.createDataSource() ?: return
        CacheWriter(
                source,
                DataSpec.Builder().setUri(url).setLength(1024 * 1024).build(),
                null,
                null,
            )
            .cache()
    }
}

@AndroidEntryPoint
class ListeningService : MediaSessionService() {
    @Inject lateinit var sound: Sound
    @Inject lateinit var streams: Streams
    @Inject lateinit var prefs: Preferences
    @Inject lateinit var dao: Store
    @Inject lateinit var captions: Captions
    @Inject lateinit var words: CollocationRepository
    lateinit var reader: CollocationPlaybackController
    private lateinit var speechPlayer: WordSession
    private val unplug =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                    reader.pause()
            }
        }

    private fun useWords() {
        queueJob?.cancel()
        player.pause()
        save()
        if (!sound.wordsSelected.value) {
            player.setAudioAttributes(player.audioAttributes, false)
            sound.wordsSelected.value = true
            speechPlayer.refresh()
            session.setPlayer(speechPlayer)
        }
    }

    fun usePodcast() {
        if (sound.wordsSelected.value) {
            reader.pause()
            sound.wordsSelected.value = false
            player.setAudioAttributes(player.audioAttributes, true)
            session.setPlayer(player)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mixer = Mixer(scope)
    lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private var settings = emptyMap<String, String>()
    private var current: Episode? = null
    private val known = mutableMapOf<String, Episode>()
    private var queueJob: Job? = null
    private var textJob: Job? = null
    private var retry = 0
    private var lastSaved = 0L
    private var failure: String? = null

    private var loadedPreferences = false
    private var allowRestore = true

    internal fun dismissPlayback() {
        allowRestore = false
        queueJob?.cancel()
        textJob?.cancel()
        reader.pause()
        reader.sleep(0)
        save()
        player.pause()
        player.stop()
        player.clearMediaItems()
        known.clear()
        current = null
        failure = null
        if (sound.wordsSelected.value) {
            player.setAudioAttributes(player.audioAttributes, true)
            session.setPlayer(player)
        }
        // Keep the history and shadowing checkpoint, but never restore a dismissed bar.
        val app = applicationContext
        val options = settings
        persist.launch {
            prefs.clearCurrent()
            if (sound.now.value.episode == null) PlayerWidgets.update(app, Now(), options)
        }
        pauseAllPlayersAndStopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // The icon alias uses a separate, transient task. Only dismiss the actual app task.
        if (rootIntent?.component?.className == MainActivity::class.java.name) {
            sound.dismissNowPlaying()
        } else {
            super.onTaskRemoved(rootIntent)
        }
    }

    private fun resolveText(e: Episode?) {
        textJob?.cancel()
        if (e == null || !loadedPreferences) return
        textJob =
            scope.launch {
                resolvePlaybackText(e, sound.now, { settings }, captions) { wifiOnly, checkedAt ->
                    if (current?.id == e.id)
                        schedule(this@ListeningService, GENERATE, e.id, wifiOnly, checkedAt)
                }
            }
    }

    private fun stopAutomatic(id: String) {
        androidx.work.WorkManager.getInstance(this).cancelAllWorkByTag(autoTag(id))
    }

    override fun onCreate() {
        super.onCreate()
        player =
            ExoPlayer.Builder(this)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                        .build(),
                    true,
                )
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setMediaSourceFactory(DefaultMediaSourceFactory(streams.source(cacheLimit)))
                .build()
        session =
            MediaSession.Builder(this, player)
                .setCallback(object : MediaSession.Callback {
                    override fun onMediaButtonEvent(
                        session: MediaSession,
                        controllerInfo: MediaSession.ControllerInfo,
                        intent: Intent,
                    ): Boolean {
                        if (!intent.getBooleanExtra(MediaNotification.NOTIFICATION_DISMISSED_EVENT_KEY, false))
                            return false
                        sound.dismissNowPlaying()
                        return true
                    }
                })
                .setSessionActivity(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                )
                .build()
        player.addListener(
            object : Player.Listener {
                override fun onPositionDiscontinuity(
                    old: Player.PositionInfo,
                    new: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (old.mediaItem?.mediaId != new.mediaItem?.mediaId)
                        save(reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION, old.positionMs)
                }

                override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                    current?.id?.takeIf { it != item?.mediaId }?.let { stopAutomatic(it) }
                    current = item?.mediaId?.let { known[it] }
                    resolveText(current)
                    failure = null
                    retry = 0
                    current?.let { e ->
                        persist.launch { prefs.set("Current", e.id) }
                        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
                            scope.launch { dao.dequeue(PlaybackQueue(e.id)) }
                    }
                    read()
                }

                override fun onIsPlayingChanged(playing: Boolean) {
                    if (!playing) save()
                    else {
                        failure = null
                        retry = 0
                    }
                    read()
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) save(true)
                    if (state == Player.STATE_READY) failure = null
                    read()
                }

                override fun onPlayerError(error: PlaybackException) {
                    failure =
                        "This audio couldn’t load. Check your connection or try another episode."
                    read()
                    if (error.errorCode in 2000..2004 && retry++ < 3) {
                        val item = current
                        scope.launch {
                            delay(1500L * retry)
                            if (
                                item == current &&
                                    player.playerError != null &&
                                    player.playWhenReady
                            )
                                player.prepare()
                        }
                    }
                }
            }
        )
        val narration =
            CollocationReader(
                sound.narration,
                EnglishVoice(this),
                scope,
                SystemClock::elapsedRealtime,
                ::useWords,
                { item -> persist.launch { words.dao.save(item) } },
                { item ->
                    if (settings["Listening history"] != "Off")
                        persist.launch { words.dao.heard(RecentWord(item.id)) }
                },
            )
        reader = narration
        speechPlayer = WordSession(sound.narration, reader)
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            unplug,
            IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        val wake =
            getSystemService(android.os.PowerManager::class.java)
                .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "CalmCast:Speech")
                .apply { setReferenceCounted(false) }
        scope.launch {
            try {
                sound.narration
                    .distinctUntilChangedBy {
                        Triple(it.item?.id, it.phase to it.round, it.index to it.list.size)
                    }
                    .collect { n ->
                        if (n.active) wake.acquire(180000L) else if (wake.isHeld) wake.release()
                        speechPlayer.refresh()
                    }
            } finally {
                if (wake.isHeld) wake.release()
            }
        }
        sound.service = this
        scope.launch {
            // Refresh on transport changes and every five seconds of listening, never on a timer at
            // rest.
            var previous: Now? = null
            sound.now
                .distinctUntilChangedBy {
                    listOf(it.episode?.id, it.playing, it.buffering, it.position / 5000, it.total)
                }
                .collect { state ->
                    if (state.episode != null) {
                        val prefs = settings
                        val compact =
                            previous?.episode != state.episode ||
                                previous?.playing != state.playing ||
                                previous?.buffering != state.buffering
                        previous = state
                        withContext(Dispatchers.IO) {
                            PlayerWidgets.update(this@ListeningService, state, prefs, compact)
                        }
                    }
                }
        }
        scope.launch {
            prefs.values.collect { p ->
                val first = !loadedPreferences && player.mediaItemCount == 0
                val networkChanged = p["Wi-Fi only"] != settings["Wi-Fi only"]
                val changeText =
                    !loadedPreferences ||
                        networkChanged ||
                        p.autoSubtitles() != settings.autoSubtitles() ||
                        p["Fetch transcripts"] != settings["Fetch transcripts"]
                loadedPreferences = true
                val changedSkip =
                    settings["Back"] != p["Back"] || settings["Forward"] != p["Forward"]
                settings = p
                narration.configure(SpeechOptions.from(p))
                if (changedSkip && current != null)
                    scope.launch(Dispatchers.IO) {
                        PlayerWidgets.update(this@ListeningService, sound.now.value, p, false)
                    }
                if (changeText) {
                    if (!p.autoSubtitles() || networkChanged) current?.let { stopAutomatic(it.id) }
                    resolveText(current)
                }
                player.playbackParameters =
                    PlaybackParameters(p["Speed"]?.toFloatOrNull() ?: 0.85f, 1f)
                player.skipSilenceEnabled = p["Skip silence"] == "On"
                player.pauseAtEndOfMediaItems = p["Autoplay"] == "Off"
                if (first)
                    p["Current"]
                        ?.let { dao.episode(it) }
                        ?.let { if (allowRestore && player.mediaItemCount == 0) open(it, null, false) }
            }
        }
        scope.launch { dao.queue().collectLatest { rebuild() } }
        scope.launch {
            var previous = SystemClock.elapsedRealtime()
            while (isActive) {
                val time = SystemClock.elapsedRealtime()
                val t = sound.timer.value.step(time - previous, player.isPlaying)
                previous = time
                sound.timer.value = t
                val fade = t.gain(time, (settings["Fade"]?.toLongOrNull() ?: 15) * 1000)
                if (t.remaining(time) <= 0) {
                    player.pause()
                    save()
                    sound.timer.value = GentleTimer()
                    if (t.duration > 0 && t.elapsed >= t.duration)
                        current?.let { e ->
                            scope.launch {
                                dao.session(
                                    ListeningSession(System.currentTimeMillis(), e.id, t.elapsed)
                                )
                            }
                            if (settings["Mood tracking"] == "On") sound.checkIn.value = e.id
                        }
                }
                val soundType = settings["Ambience"] ?: "Off"
                val level = (settings["Ambient volume"]?.toFloatOrNull() ?: 15f) / 100f
                val gain = if (player.isPlaying) fade else 1f
                player.volume =
                    (settings["Podcast volume"]?.toFloatOrNull() ?: 100f) / 100f *
                        gain *
                        (if (soundType != "Off") 1f - level * 0.3f else 1f)
                val reading = sound.narration.value.active
                mixer.mix(
                    if (reading) settings["Words Ambient"] ?: "Off" else soundType,
                    when {
                        reading -> level.coerceIn(0f, 0.20f)
                        player.isPlaying -> level * gain
                        else -> 0f
                    },
                )
                if (player.isPlaying && time - lastSaved >= 5000) {
                    save()
                    lastSaved = time
                }
                read()
                delay(if (player.isPlaying) 200 else 600)
            }
        }
    }

    private fun media(e: Episode): MediaItem {
        known[e.id] = e
        val uri = if (audio(e.id).exists()) Uri.fromFile(audio(e.id)) else Uri.parse(e.audio)
        return MediaItem.Builder()
            .setMediaId(e.id)
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(e.title)
                    .setArtist(e.show)
                    .setAlbumTitle(e.show)
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                    .build()
            )
            .build()
    }

    fun open(e: Episode, at: Long? = null, start: Boolean = true) {
        if (start) usePodcast()
        if (current?.id == e.id) {
            if (at != null) player.seekTo(at)
            if (start && !player.isPlaying) sound.toggle()
            return
        }
        queueJob?.cancel()
        queueJob =
            scope.launch {
                val progress = dao.progress(e.id)
                val position =
                    at
                        ?: progress
                            ?.takeIf { !it.completed && settings["Resume"] != "Off" }
                            ?.position
                        ?: 0
                ensureActive()
                save()
                val old = current
                val playlist = listOfNotNull(old, e).map { media(it) }
                player.setMediaItems(playlist, playlist.lastIndex, position)
                player.playWhenReady = start
                if (start) player.prepare()
                if (start) dao.dequeue(PlaybackQueue(e.id))
                rebuild()
            }
    }

    private suspend fun rebuild() {
        val e = current ?: return
        val list =
            dao.queue().first().filter { it.id != e.id }.take(100).mapNotNull { dao.episode(it.id) }
        if (e != current) return
        val i = player.currentMediaItemIndex + 1
        if (player.mediaItemCount > i) player.removeMediaItems(i, player.mediaItemCount)
        player.addMediaItems(list.map { media(it) })
        if (settings["Wi-Fi preload"] == "On")
            list.firstOrNull()?.let {
                scope.launch(Dispatchers.IO) { runCatching { streams.preload(it.audio) } }
            }
    }

    private fun read() {
        val e = current
        sound.now.value =
            Now(
                e,
                player.isPlaying,
                player.playbackState == Player.STATE_BUFFERING,
                player.currentPosition.coerceAtLeast(0),
                player.duration.takeIf { it > 0 } ?: e?.duration ?: 0,
                failure,
                player.repeatMode == Player.REPEAT_MODE_ONE,
            )
    }

    private fun save(
        done: Boolean = player.playbackState == Player.STATE_ENDED,
        pos: Long = player.currentPosition,
    ) {
        val e = current ?: return
        if (settings["Listening history"] == "Off" || pos <= 0) return
        val p =
            PlaybackProgress(
                e.id,
                pos,
                player.duration.takeIf { it > 0 } ?: e.duration,
                completed = done,
            )
        persist.launch { dao.save(p) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        save()
        unregisterReceiver(unplug)
        reader.close()
        sound.wordsSelected.value = false
        sound.service = null
        scope.cancel()
        val stopped = sound.now.value.copy(playing = false, buffering = false)
        sound.now.value = Now()
        val app = applicationContext
        val prefs = settings
        if (stopped.episode != null) persist.launch { PlayerWidgets.update(app, stopped, prefs) }
        session.release()
        speechPlayer.release()
        player.release()
        super.onDestroy()
    }

    companion object {
        var cacheLimit = 256L
        private val persist = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    }
}
