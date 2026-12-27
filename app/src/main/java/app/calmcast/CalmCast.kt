package app.calmcast

import app.calmcast.audio.PHRASE_STATEMENT
import app.calmcast.audio.READ_FORMAT
import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.work.*
import app.calmcast.data.*
import coil.ImageLoader
import coil.ImageLoaderFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.OkHttpClient

internal val Context.settings by preferencesDataStore("calmcast")

@Singleton
class Preferences @Inject constructor(@ApplicationContext val context: Context) {
    private val store = context.settings
    val values =
        store.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { p ->
                p.asMap().entries.associate { (key, value) ->
                    val text = value.toString()
                    key.name to if (key.name == READ_FORMAT &&
                        (text == "Question & answer" || text == "Statement & question")
                    ) PHRASE_STATEMENT else text
                }
            }

    suspend fun set(key: String, value: String) {
        store.edit { it[stringPreferencesKey(key)] = value }
    }

    suspend fun reset() {
        store.edit { p ->
            listOf(
                    "Accent",
                    "Topics",
                    "Level",
                    "Prefer shorter episodes",
                    "Prefer slower speech",
                    "Prefer subtitles",
                )
                .forEach { p.remove(stringPreferencesKey(it)) }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object Providers {
    @Provides
    @Singleton
    fun db(@ApplicationContext app: Context) =
        Room.databaseBuilder(app, LibraryDb::class.java, "listening.db")
            .addMigrations(
                LibraryDb.migration,
                LibraryDb.subtitleMigration,
                LibraryDb.badgeMigration,
            )
            .build()

    @Provides @Singleton fun client(): OkHttpClient = webClient()

    @Provides fun dao(db: LibraryDb) = db.store()
}

@HiltAndroidApp
class CalmCast : Application(), ImageLoaderFactory, Configuration.Provider {
    internal val launcherIcons by lazy { LauncherIcons(this) }
    override val workManagerConfiguration: Configuration by lazy { Configuration.Builder().build() }
    @Inject lateinit var sound: app.calmcast.audio.Sound
    @Inject lateinit var catalog: Catalog
    @Inject lateinit var prefs: Preferences

    override fun newImageLoader() = ImageLoader.Builder(this).okHttpClient(catalog.client).build()

    override fun onCreate() {
        super.onCreate()
        val work = WorkManager.getInstance(this)
        Alerts.register(this)
        DailyIconWorker.schedule(work)
        work.enqueueUniquePeriodicWork(
            "feeds",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<Refresh>(12, TimeUnit.HOURS)
                .setInitialDelay(12, TimeUnit.HOURS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build(),
        )
    }
}

class Refresh(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork() =
        if ((applicationContext as CalmCast).refreshWithAlerts() || runAttemptCount >= 3)
            Result.success()
        else Result.retry()
}
