package app.calmcast

import android.Manifest
import android.app.ActivityManager
import android.content.*
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.*
import androidx.media3.session.*
import androidx.work.WorkManager
import app.calmcast.audio.*
import app.calmcast.data.*
import app.calmcast.ui.*
import app.calmcast.widgets.*
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val vm: ListeningModel by viewModels()

    private val notificationPrompt =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Notification access is optional. Playback remains available after a denial.
        }

    override fun onStart() {
        (application as CalmCast).launcherIcons.windowStarted()
        super.onStart()
        lifecycleScope.launch {
            try {
                (application as CalmCast).launcherIcons.onOpen()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                android.util.Log.w("CalmCast", "Launcher icon update deferred", failure)
            }
        }
    }

    override fun onStop() {
        (application as CalmCast).launcherIcons.windowStopped()
        super.onStop()
    }

    override fun onPostResume() {
        super.onPostResume()
        if (Build.VERSION.SDK_INT < 33 || isFinishing) return
        val state = getSharedPreferences("permission_prompts", MODE_PRIVATE)
        if (state.getBoolean("notifications_requested", false)) return
        state.edit().putBoolean("notifications_requested", true).apply()
        if (
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        )
            notificationPrompt.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as CalmCast).launcherIcons.launching()
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0),
            navigationBarStyle = SystemBarStyle.dark(0),
        )
        if (savedInstanceState == null)
            vm.acceptIntent(intent)
        setContent { CalmApp(vm) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { watchFeeds() }
        }
    }

    // Stop observing connectivity when this window is hidden. WorkManager handles background checks.
    private suspend fun watchFeeds() {
        val network = getSystemService(ConnectivityManager::class.java)
        val online = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
        val listener = object : ConnectivityManager.NetworkCallback() {
            private var ready = network.activeNetwork?.takeIf {
                network.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            }
            override fun onCapabilitiesChanged(net: Network, capabilities: NetworkCapabilities) {
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    if (ready != net) online.trySend(Unit)
                    ready = net
                } else if (ready == net) ready = null
            }
            override fun onLost(net: Network) {
                if (ready == net) ready = null
            }
        }
        val registered = runCatching { network.registerDefaultNetworkCallback(listener) }.isSuccess
        try {
            do {
                vm.busy.first { !it }
                vm.refresh(force = false)
                withTimeoutOrNull(FEED_INTERVAL_MS) { online.receive() }
            } while (currentCoroutineContext().isActive)
        } finally {
            if (registered) runCatching { network.unregisterNetworkCallback(listener) }
            online.close()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.acceptIntent(intent)
    }
}

@HiltViewModel
class ListeningModel
@Inject
constructor(
    @ApplicationContext val app: Context,
    val sound: Sound,
    val prefs: Preferences,
    val catalog: Catalog,
    val streams: Streams,
    val captions: Captions,
    val words: CollocationRepository,
) : ViewModel() {
    val widgetRoutes =
        kotlinx.coroutines.channels.Channel<Destination>(
            kotlinx.coroutines.channels.Channel.CONFLATED
        )
    val alertEpisodes = kotlinx.coroutines.channels.Channel<String>(
        kotlinx.coroutines.channels.Channel.CONFLATED
    )

    internal val sharedCards = MutableStateFlow<app.calmcast.codes.Card?>(null)
    internal val codeRoutes = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.CONFLATED)

    fun acceptIntent(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) {
            codeRoutes.trySend(intent.dataString?.takeIf { it.length <= 80 }.orEmpty())
            return
        }
        intent.widgetDestination()?.let { widgetRoutes.trySend(it) }
        Alerts.episodeId(intent)?.let { alertEpisodes.trySend(it) }
    }

    val wordIndex = MutableStateFlow<WordIndex?>(null)
    val wordProblem = MutableStateFlow(false)
    private var importJob: Job? = null

    fun loadWords() {
        if (wordIndex.value != null || importJob?.isActive == true) return
        importJob =
            viewModelScope.launch {
                wordProblem.value = false
                try {
                    wordIndex.value = words.load()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    wordProblem.value = true
                }
            }
    }

    fun controlWords(action: CollocationPlaybackController.() -> Unit) {
        val service = sound.service
        if (service != null) service.reader.action()
        else message("Player is connecting. Try again in a moment.")
    }

    val dao = catalog.dao
    val settings = prefs.values.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 5)
    val busy = MutableStateFlow(false)
    val syncError = MutableStateFlow(false)
    val indexing = MutableStateFlow(false)
    val downloads = dao.downloads().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val controller by lazy {
        MediaController.Builder(
                app,
                SessionToken(app, ComponentName(app, ListeningService::class.java)),
            )
            .buildAsync()
    }
    val work = WorkManager.getInstance(app)

    init {
        launch {
            ListeningService.cacheLimit = prefs.values.first()["Cache"]?.toLongOrNull() ?: 256L
            controller
        }
    }

    fun launch(block: suspend CoroutineScope.() -> Unit) =
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message("Couldn’t finish that. Please try again.")
            }
        }

    fun message(s: String) {
        messages.tryEmit(s)
    }

    fun set(key: String, value: String) {
        launch { prefs.set(key, value) }
    }

    fun refresh(force: Boolean = true) {
        if (busy.value) return
        launch {
            busy.value = true
            try {
                syncError.value = !(app as CalmCast).refreshWithAlerts(force)
                if (force)
                    message(
                        if (syncError.value)
                            "Some sources couldn’t update. Saved episodes are still here."
                        else "Your podcasts are up to date."
                    )
            } finally {
                busy.value = false
            }
        }
    }

    fun index(l: Listing, open: (String) -> Unit) {
        if (indexing.value) return
        launch {
            indexing.value = true
            try {
                open(catalog.index(l))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message("No playable episodes found. Check the feed or try again.")
            } finally {
                indexing.value = false
            }
        }
    }

    fun play(e: Episode, pos: Long? = null) {
        if (sound.service == null) {
            message("Player is connecting. Tap play again in a moment.")
            return
        }
        sound.service?.open(e, pos)
    }

    fun playId(id: String, pos: Long? = null, open: () -> Unit) {
        launch {
            dao.episode(id)?.let {
                play(it, pos)
                open()
            }
        }
    }

    fun star(e: Episode, saved: Boolean) {
        launch { if (saved) dao.unstar(Favourite(e.id)) else dao.star(Favourite(e.id)) }
    }

    fun follow(id: String, following: Boolean) {
        launch {
            if (following) dao.unsubscribe(Subscription(id)) else dao.subscribe(Subscription(id))
        }
    }

    fun download(e: Episode) {
        launch {
            dao.download(Download(e.id, "Waiting"))
            schedule(app, e.id, e.id, settings.value?.get("Wi-Fi only") == "On")
        }
    }

    fun stopDownload(id: String, remove: Boolean) {
        launch() {
            withContext(Dispatchers.IO) {
                work.cancelUniqueWork(id).result.get()
                val part = File(app.filesDir, "$id.part")
                if (remove) {
                    part.delete()
                    app.audio(id).delete()
                    dao.removeDownload(id)
                } else dao.download(Download(id, "Paused", part.length()))
            }
        }
    }

    fun export(uri: Uri) {
        launch {
            withContext(Dispatchers.IO) {
                val data = buildJsonObject {
                    put(
                        "collocation",
                        buildJsonObject {
                            put("collections", json.encodeToJsonElement(words.dao.lists().first()))
                            put(
                                "membership",
                                json.encodeToJsonElement(words.dao.memberships().first()),
                            )
                            put("recent", json.encodeToJsonElement(words.dao.history().first()))
                            put("resume", json.encodeToJsonElement(words.dao.resume().first()))
                        },
                    )
                    put("preferences", json.encodeToJsonElement(settings.value))
                    put("subscriptions", json.encodeToJsonElement(dao.subscriptions().first()))
                    put("podcasts", json.encodeToJsonElement(dao.podcasts().first()))
                    put("feeds", json.encodeToJsonElement(dao.sources().map { it.address }))
                    put("history", json.encodeToJsonElement(dao.history().first()))
                    put("favourites", json.encodeToJsonElement(dao.stars().first()))
                    put("queue", json.encodeToJsonElement(dao.queue().first()))
                    put("bookmarks", json.encodeToJsonElement(dao.bookmarks().first()))
                    put("collections", json.encodeToJsonElement(dao.collections().first()))
                    put("members", json.encodeToJsonElement(dao.members().first()))
                    put("sessions", json.encodeToJsonElement(dao.sessions()))
                    put("moods", json.encodeToJsonElement(dao.moods().first()))
                    put("searches", json.encodeToJsonElement(dao.searches().first()))
                    put("feedback", json.encodeToJsonElement(dao.feedbacks().first()))
                }
                app.contentResolver.openOutputStream(uri)!!.bufferedWriter().use {
                    it.write(data.toString())
                }
                message("Saved your data.")
            }
        }
    }

    fun clear() {
        sound.service?.reader?.pause()
        sound.service?.player?.pause()
        app.getSystemService(ActivityManager::class.java).clearApplicationUserData()
    }

    override fun onCleared() {
        MediaController.releaseFuture(controller)
    }
}
