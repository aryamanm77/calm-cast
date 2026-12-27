package app.calmcast.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
@Entity
data class Podcast(
    @PrimaryKey val id: String,
    val title: String,
    val publisher: String = "",
    val art: String = "",
    val category: String = "",
    val language: String = "en",
    val accent: String = "",
    val summary: String = "",
    val coverage: String = "Indexing…",
)

@Entity
data class PodcastSourceRecord(
    @PrimaryKey val showId: String,
    val address: String,
    val provider: String,
)

@Entity
data class SynchronizationState(
    @PrimaryKey val address: String,
    val etag: String?,
    val modified: String?,
    val next: String?,
    val checked: Long,
)

@Serializable
@Entity(
    indices =
        [
            Index("showId", "published"),
            Index("published"),
            Index("audio"),
            Index("showId", "guid", unique = true),
        ],
    foreignKeys =
        [
            ForeignKey(
                entity = Podcast::class,
                parentColumns = ["id"],
                childColumns = ["showId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
)
data class Episode(
    @PrimaryKey val id: String,
    val showId: String,
    val guid: String,
    val title: String,
    val show: String,
    val publisher: String,
    val audio: String,
    val art: String = "",
    val published: Long = 0,
    val duration: Long = 0,
    val description: String = "",
    val topics: String = "",
    val speaker: String = "",
    val captions: String = "",
    val chapters: String = "",
    val accent: String = "",
    val level: String = "",
    val pace: String = "",
    @ColumnInfo(defaultValue = "''") val website: String = "",
    @ColumnInfo(defaultValue = "''") val subtitleLinks: String = "",
    @ColumnInfo(defaultValue = "0")
    val offersCC: Boolean =
        (captions.lineSequence() + subtitleLinks.lineSequence()).any { timedLink(it) },
)

@Fts4(contentEntity = Episode::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity
data class EpisodeIndex(
    val title: String,
    val show: String,
    val publisher: String,
    val description: String,
    val topics: String,
    val speaker: String,
)

@Serializable @Entity data class Subscription(@PrimaryKey val showId: String)

@Serializable
@Entity(indices = [Index("touched")])
data class PlaybackProgress(
    @PrimaryKey val id: String,
    val position: Long,
    val total: Long,
    val touched: Long = System.currentTimeMillis(),
    val completed: Boolean = false,
)

@Serializable
@Entity
data class Favourite(@PrimaryKey val id: String, val saved: Long = System.currentTimeMillis())

@Serializable
@Entity
data class PlaybackQueue(@PrimaryKey val id: String, val rank: Long = System.currentTimeMillis())

@Entity
data class Transcript(
    @PrimaryKey val id: String,
    val source: String,
    val machine: Boolean = false,
    @ColumnInfo(defaultValue = "1") val timed: Boolean = true,
)

@Entity(
    primaryKeys = ["id", "start"],
    foreignKeys =
        [
            ForeignKey(
                entity = Transcript::class,
                parentColumns = ["id"],
                childColumns = ["id"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
)
data class TranscriptSegment(
    val id: String,
    val start: Long,
    val end: Long,
    val line: String,
    val words: String = "",
)

@Fts4(contentEntity = TranscriptSegment::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity
data class LineIndex(val line: String)

@Entity(primaryKeys = ["id", "start"])
data class Chapter(val id: String, val start: Long, val title: String)

@Serializable
@Entity(primaryKeys = ["id", "position"])
data class Bookmark(val id: String, val position: Long, val label: String)

@Entity
data class Download(
    @PrimaryKey val id: String,
    val state: String,
    val bytes: Long = 0,
    val total: Long = -1,
)

@Serializable @Entity data class Collection(@PrimaryKey val name: String)

@Serializable
@Entity(
    primaryKeys = ["name", "id"],
    foreignKeys =
        [
            ForeignKey(
                entity = Collection::class,
                parentColumns = ["name"],
                childColumns = ["name"],
                onDelete = ForeignKey.CASCADE,
            ),
            ForeignKey(
                entity = Episode::class,
                parentColumns = ["id"],
                childColumns = ["id"],
                onDelete = ForeignKey.CASCADE,
            ),
        ],
    indices = [Index("id")],
)
data class CollectionEpisode(val name: String, val id: String)

@Serializable
@Entity
data class ListeningSession(@PrimaryKey val time: Long, val id: String, val length: Long)

@Serializable
@Entity
data class MoodEntry(
    @PrimaryKey val time: Long,
    val id: String,
    val mood: String,
    val note: String,
)

@Serializable
@Entity
data class SearchHistory(@PrimaryKey val term: String, val time: Long = System.currentTimeMillis())

@Serializable
@Entity
data class Feedback(@PrimaryKey val id: String, val showId: String, val like: Boolean)

data class RetainedLinks(
    val id: String,
    val website: String,
    val subtitleLinks: String,
    val offersCC: Boolean,
)

// Keep Room schema 4 compatible with 1.3.1, including when migrating a 1.1.0 library.
private fun timedLink(url: String): Boolean =
    url.substringBefore('?').substringBefore('#').substringAfterLast('.').lowercase() in
        setOf("vtt", "srt", "json")

@Dao
abstract class Store {
    @Upsert abstract suspend fun put(v: Podcast)

    @Upsert abstract suspend fun source(v: PodcastSourceRecord)

    @Upsert abstract suspend fun sync(v: SynchronizationState)

    // Feed refreshes in the original player do not parse later track metadata.
    @Query(
        "SELECT id, website, subtitleLinks, offersCC FROM Episode WHERE id IN (:ids) AND (website != '' OR subtitleLinks != '' OR offersCC = 1)"
    )
    abstract suspend fun savedLinks(ids: List<String>): List<RetainedLinks>

    @Upsert abstract suspend fun episodes(v: List<Episode>)

    @Upsert abstract suspend fun chapters(v: List<Chapter>)

    @Upsert abstract suspend fun transcript(v: Transcript)

    @Upsert abstract suspend fun lines(v: List<TranscriptSegment>)

    @Query("DELETE FROM Transcript WHERE id=:id") abstract suspend fun dropTranscript(id: String)

    @Query("SELECT * FROM PodcastSourceRecord")
    abstract suspend fun sources(): List<PodcastSourceRecord>

    @Query("SELECT * FROM SynchronizationState WHERE address=:address")
    abstract suspend fun state(address: String): SynchronizationState?

    @Query("SELECT MAX(checked) FROM SynchronizationState") abstract fun lastSync(): Flow<Long?>

    @Query("SELECT * FROM Episode WHERE substr(id,1,16)=:key LIMIT 2")
    abstract suspend fun codeEpisodes(key: String): List<Episode>

    @Query("SELECT * FROM Episode WHERE id=:id") abstract suspend fun episode(id: String): Episode?

    @Query("SELECT * FROM Podcast WHERE id=:id") abstract suspend fun podcast(id: String): Podcast?

    @Query("SELECT * FROM Podcast ORDER BY title") abstract fun podcasts(): Flow<List<Podcast>>

    @Query("SELECT COUNT(*) FROM Episode WHERE showId=:id")
    abstract fun count(id: String): Flow<Int>

    @Query("SELECT * FROM Chapter WHERE id=:id ORDER BY start")
    abstract fun chaptersFor(id: String): Flow<List<Chapter>>

    @Query("SELECT * FROM Transcript WHERE id=:id")
    abstract fun transcriptFor(id: String): Flow<Transcript?>

    @Query(
        "SELECT * FROM TranscriptSegment WHERE id=:id AND start<=:pos ORDER BY start DESC LIMIT 2"
    )
    abstract suspend fun before(id: String, pos: Long): List<TranscriptSegment>

    @Query("SELECT * FROM TranscriptSegment WHERE id=:id AND start>:pos ORDER BY start LIMIT 2")
    abstract suspend fun after(id: String, pos: Long): List<TranscriptSegment>

    @Query(
        "SELECT * FROM TranscriptSegment WHERE id=:id AND (:term='' OR instr(lower(line),lower(:term))>0) ORDER BY start LIMIT 150 OFFSET :offset"
    )
    abstract fun page(id: String, term: String, offset: Int): Flow<List<TranscriptSegment>>

    @Query("SELECT COUNT(*) FROM TranscriptSegment WHERE id=:id AND start<:pos")
    abstract suspend fun lineNumber(id: String, pos: Long): Int

    @RawQuery(
        observedEntities =
            [
                Episode::class,
                Subscription::class,
                PlaybackProgress::class,
                Favourite::class,
                PlaybackQueue::class,
                CollectionEpisode::class,
                Download::class,
                Transcript::class,
                TranscriptSegment::class,
                Feedback::class,
            ]
    )
    abstract fun browse(query: SupportSQLiteQuery): Flow<List<Episode>>

    @Upsert abstract suspend fun save(v: PlaybackProgress)

    @Query("SELECT * FROM PlaybackProgress WHERE id=:id")
    abstract suspend fun progress(id: String): PlaybackProgress?

    @Query("SELECT * FROM PlaybackProgress ORDER BY touched DESC")
    abstract fun history(): Flow<List<PlaybackProgress>>

    @Query("DELETE FROM PlaybackProgress WHERE id=:id OR :id=''")
    abstract suspend fun forget(id: String)

    @Query(
        """SELECT e.* FROM Subscription AS s JOIN Episode AS e ON e.id = (
            SELECT id FROM Episode WHERE showId = s.showId
            ORDER BY published DESC, id DESC LIMIT 1
        )"""
    )
    abstract suspend fun latestFollowed(): List<Episode>

    @Upsert abstract suspend fun subscribe(v: Subscription)

    @Delete abstract suspend fun unsubscribe(v: Subscription)

    @Query("SELECT * FROM Subscription") abstract fun subscriptions(): Flow<List<Subscription>>

    @Upsert abstract suspend fun star(v: Favourite)

    @Delete abstract suspend fun unstar(v: Favourite)

    @Query("SELECT * FROM Favourite ORDER BY saved DESC")
    abstract fun stars(): Flow<List<Favourite>>

    @Upsert abstract suspend fun enqueue(v: PlaybackQueue)

    @Delete abstract suspend fun dequeue(v: PlaybackQueue)

    @Query("SELECT * FROM PlaybackQueue ORDER BY rank")
    abstract fun queue(): Flow<List<PlaybackQueue>>

    @Transaction
    open suspend fun swap(a: PlaybackQueue, b: PlaybackQueue) {
        enqueue(a.copy(rank = b.rank))
        enqueue(b.copy(rank = a.rank))
    }

    @Upsert abstract suspend fun bookmark(v: Bookmark)

    @Delete abstract suspend fun removeBookmark(v: Bookmark)

    @Query("SELECT * FROM Bookmark ORDER BY rowid DESC")
    abstract fun bookmarks(): Flow<List<Bookmark>>

    @Upsert abstract suspend fun download(v: Download)

    @Query("DELETE FROM Download WHERE id=:id") abstract suspend fun removeDownload(id: String)

    @Query("SELECT * FROM Download") abstract fun downloads(): Flow<List<Download>>

    @Upsert abstract suspend fun create(v: Collection)

    @Delete abstract suspend fun remove(v: Collection)

    @Upsert abstract suspend fun add(v: CollectionEpisode)

    @Delete abstract suspend fun unlink(v: CollectionEpisode)

    @Query("SELECT * FROM Collection") abstract fun collections(): Flow<List<Collection>>

    @Query("SELECT * FROM CollectionEpisode") abstract fun members(): Flow<List<CollectionEpisode>>

    @Upsert abstract suspend fun session(v: ListeningSession)

    @Query("SELECT * FROM ListeningSession") abstract suspend fun sessions(): List<ListeningSession>

    @Upsert abstract suspend fun mood(v: MoodEntry)

    @Query("SELECT * FROM MoodEntry ORDER BY time DESC") abstract fun moods(): Flow<List<MoodEntry>>

    @Query("DELETE FROM MoodEntry WHERE time=:time OR :time=0")
    abstract suspend fun eraseMood(time: Long)

    @Upsert abstract suspend fun search(v: SearchHistory)

    @Query("SELECT * FROM SearchHistory ORDER BY time DESC LIMIT 20")
    abstract fun searches(): Flow<List<SearchHistory>>

    @Query("DELETE FROM SearchHistory WHERE term=:term OR :term=''")
    abstract suspend fun eraseSearch(term: String)

    @Upsert abstract suspend fun feedback(v: Feedback)

    @Query("SELECT * FROM Feedback") abstract fun feedbacks(): Flow<List<Feedback>>

    @Query("DELETE FROM Feedback") abstract suspend fun resetFeedback()
}

@Database(
    entities =
        [
            Podcast::class,
            PodcastSourceRecord::class,
            SynchronizationState::class,
            Episode::class,
            EpisodeIndex::class,
            Subscription::class,
            PlaybackProgress::class,
            Favourite::class,
            PlaybackQueue::class,
            Transcript::class,
            TranscriptSegment::class,
            LineIndex::class,
            Chapter::class,
            Bookmark::class,
            Download::class,
            Collection::class,
            CollectionEpisode::class,
            ListeningSession::class,
            MoodEntry::class,
            SearchHistory::class,
            Feedback::class,
        ],
    version = 4,
)
abstract class LibraryDb : RoomDatabase() {
    abstract fun store(): Store

    companion object {
        val badgeMigration =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE Episode ADD COLUMN offersCC INTEGER NOT NULL DEFAULT 0")
                    val cursor =
                        db.query(
                            "SELECT id, captions, subtitleLinks FROM Episode WHERE captions<>'' OR subtitleLinks<>''"
                        )
                    val offered =
                        cursor.use {
                            buildList {
                                while (it.moveToNext()) {
                                    val urls =
                                        it.getString(1).lineSequence() +
                                            it.getString(2).lineSequence()
                                    if (urls.any { link -> timedLink(link) }) add(it.getString(0))
                                }
                            }
                        }
                    db.compileStatement("UPDATE Episode SET offersCC=1 WHERE id=?").use { statement
                        ->
                        for (id in offered) {
                            statement.bindString(1, id)
                            statement.executeUpdateDelete()
                        }
                    }
                    // Refresh MIME-only declarations which were not stored in schema 3.
                    db.execSQL(
                        "UPDATE SynchronizationState SET etag=NULL, modified=NULL, checked=0"
                    )
                }
            }
        val subtitleMigration =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE Episode ADD COLUMN website TEXT NOT NULL DEFAULT ''")
                    db.execSQL(
                        "ALTER TABLE Episode ADD COLUMN subtitleLinks TEXT NOT NULL DEFAULT ''"
                    )
                    db.execSQL("ALTER TABLE Transcript ADD COLUMN timed INTEGER NOT NULL DEFAULT 1")
                    // Re-read feed links on the next refresh, even when an old ETag still matches.
                    db.execSQL(
                        "UPDATE SynchronizationState SET etag=NULL, modified=NULL, checked=0"
                    )
                }
            }
        val migration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS Feedback (id TEXT NOT NULL PRIMARY KEY, showId TEXT NOT NULL, `like` INTEGER NOT NULL)"
                    )
                }
            }
    }
}
