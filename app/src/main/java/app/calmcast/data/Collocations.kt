package app.calmcast.data

import android.content.Context
import androidx.room.*
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Entity data class VerbCategory(@PrimaryKey val category: String, val verb: String)

@Serializable
@Entity(
    indices = [Index("category"), Index("verb"), Index("phrase"), Index("sourceOrder")],
    foreignKeys =
        [
            ForeignKey(
                entity = VerbCategory::class,
                parentColumns = ["category"],
                childColumns = ["category"],
            )
        ],
)
data class Collocation(
    @PrimaryKey val id: String,
    val verb: String,
    val category: String,
    val phrase: String,
    val example: String,
    val sourceOrder: Int,
    val version: Int,
    @ColumnInfo(defaultValue = "''") val question: String = "",
    @ColumnInfo(defaultValue = "''") val answer: String = "",
)

@Entity @Serializable data class WordCollection(@PrimaryKey val name: String)

// Favourites, bookmarks, the ordered queue and custom lists all use the same many-to-many relation.
@Entity(
    primaryKeys = ["name", "entry"],
    indices = [Index("entry"), Index(value = ["name", "rank"])],
    foreignKeys =
        [
            ForeignKey(
                entity = WordCollection::class,
                parentColumns = ["name"],
                childColumns = ["name"],
                onDelete = ForeignKey.CASCADE,
            ),
            ForeignKey(
                entity = Collocation::class,
                parentColumns = ["id"],
                childColumns = ["entry"],
            ),
        ],
)
@Serializable
data class Membership(
    val name: String,
    val entry: String,
    val rank: Long = System.currentTimeMillis(),
)

@Entity(
    foreignKeys =
        [ForeignKey(entity = Collocation::class, parentColumns = ["id"], childColumns = ["entry"])],
    indices = [Index("heard")],
)
@Serializable
data class RecentWord(@PrimaryKey val entry: String, val heard: Long = System.currentTimeMillis())

@Entity
@Serializable
data class WordResume(
    val ids: String,
    val offset: Int,
    val example: Boolean,
    val cycle: Int,
    @PrimaryKey val slot: Int = 1,
    @ColumnInfo(defaultValue = "1") val round: Int = 1,
    @ColumnInfo(defaultValue = "''") val stage: String = "",
    @ColumnInfo(defaultValue = "0") val remaining: Long = 0,
    @ColumnInfo(defaultValue = "''") val practice: String = "",
) {
    fun resolve(rows: List<Collocation>): List<Collocation> {
        val index = rows.associateBy { it.id }
        return ids.split(',').mapNotNull { index[it] }
    }
}

const val FAV = "Favourites"
const val MARK = "Bookmarks"
const val QUEUE = "Queue"
val fixedLists = listOf(FAV, MARK, QUEUE)

@Dao
abstract class WordStore {
    @Upsert abstract suspend fun insertCategories(list: List<VerbCategory>)

    @Upsert abstract suspend fun insertRows(list: List<Collocation>)

    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun add(list: WordCollection)

    @Delete abstract suspend fun delete(list: WordCollection)

    @Upsert abstract suspend fun put(items: List<Membership>)

    @Delete abstract suspend fun remove(item: Membership)

    @Upsert abstract suspend fun save(item: WordResume)

    @Upsert abstract suspend fun heard(item: RecentWord)

    @Query("SELECT * FROM WordResume WHERE slot=1") abstract fun resume(): Flow<WordResume?>

    @Query("SELECT * FROM WordCollection ORDER BY name COLLATE NOCASE")
    abstract fun lists(): Flow<List<WordCollection>>

    @Query("SELECT * FROM Membership ORDER BY rank,entry")
    abstract fun memberships(): Flow<List<Membership>>

    @Query("SELECT * FROM RecentWord ORDER BY heard DESC")
    abstract fun history(): Flow<List<RecentWord>>

    @Query("SELECT * FROM Collocation WHERE version=:version ORDER BY sourceOrder")
    abstract suspend fun rows(version: Int = 1): List<Collocation>

    @Query("DELETE FROM RecentWord") abstract suspend fun clearHistory()

    @Delete abstract suspend fun forget(item: RecentWord)

    @Query("SELECT * FROM Membership WHERE name=:name ORDER BY rank,entry")
    abstract suspend fun members(name: String): List<Membership>

    @Transaction
    open suspend fun seed(rows: List<Collocation>) {
        if (rows() != rows) {
            insertCategories(rows.map { VerbCategory(it.category, it.verb) }.distinct())
            insertRows(rows)
            check(rows() == rows)
        }
        fixedLists.forEach { add(WordCollection(it)) }
    }

    @Transaction
    open suspend fun swap(id: String, delta: Int) {
        val rows = members(QUEUE).toMutableList()
        val i = rows.indexOfFirst { it.entry == id }
        if (i < 0 || i + delta !in rows.indices) return
        java.util.Collections.swap(rows, i, i + delta)
        put(rows.mapIndexed { j, m -> m.copy(rank = j.toLong()) })
    }

    @Transaction
    open suspend fun toggle(id: String, name: String) {
        val found = members(name).find { it.entry == id }
        if (found == null) put(listOf(Membership(name, id))) else remove(found)
    }
}

@Database(
    entities =
        [
            Collocation::class,
            VerbCategory::class,
            WordCollection::class,
            Membership::class,
            RecentWord::class,
            WordResume::class,
        ],
    version = 3,
    exportSchema = true,
)
abstract class WordsDb : RoomDatabase() {
    abstract fun store(): WordStore
}

fun decodeWords(source: String): List<Collocation> {
    val verbs = "MAKE DO TAKE HAVE GIVE GET PUT SET GO COME".split(" ")
    val expected =
        verbs.flatMap { v ->
            (1..100).map {
                v.lowercase() + "-" + it.toString().padStart(3, '0')
            }
        }
    return Json.decodeFromString<List<Collocation>>(source).also { rows ->
        require(rows.map { it.id } == expected)
        rows.forEachIndexed { i, r ->
            require(
                r.version == 1 &&
                    r.sourceOrder == i + 1 &&
                    r.verb == r.id.substringBefore('-').uppercase() &&
                    r.category.isNotBlank() &&
                    r.example.endsWith(".") && '?' !in r.example && '?' !in r.phrase &&
                    r.question.isEmpty() && r.answer.isEmpty() &&
                    r.phrase.isNotBlank()
            )
        }
    }
}

// Precompute the local search text once per dataset. Bound the index to the active edition.
class WordIndex(val rows: List<Collocation>) {
    val byId = rows.associateBy { it.id }
    val verbs = rows.groupBy { it.verb }
    val categories = rows.groupBy { it.category }
    private val text =
        rows.map {
            listOf(it.phrase, it.example, it.category, it.verb).joinToString("\n").lowercase()
        }
    private val index =
        buildMap<String, MutableSet<Int>> {
            text.forEachIndexed { i, s ->
                s.windowed(3).forEach { getOrPut(it) { linkedSetOf() }.add(i) }
            }
        }

    fun search(query: String): List<Collocation> {
        val q = query.trim().lowercase()
        val candidates = if (q.length < 3) text.indices.asIterable() else index[q.take(3)].orEmpty()
        return candidates.filter { q in text[it] }.map { rows[it] }
    }
}

@Singleton
class CollocationRepository @Inject constructor(@ApplicationContext val app: Context) {
    private val db =
        Room.databaseBuilder(app, WordsDb::class.java, "collocation.db")
            .addMigrations(shadowMigration, dialogueMigration)
            .build()
    val dao = db.store()

    suspend fun load(): WordIndex =
        withContext(Dispatchers.IO) {
            val text = app.assets.open("collocation/v1.json").bufferedReader().use { it.readText() }
            val rows = decodeWords(text)
            dao.seed(rows)
            WordIndex(dao.rows())
        }
}

val shadowMigration =
    object : androidx.room.migration.Migration(1, 2) {
        override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE WordResume ADD COLUMN round INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE WordResume ADD COLUMN stage TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE WordResume ADD COLUMN remaining INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE WordResume ADD COLUMN practice TEXT NOT NULL DEFAULT ''")
        }
    }

val dialogueMigration =
    object : androidx.room.migration.Migration(2, 3) {
        override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE Collocation ADD COLUMN question TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE Collocation ADD COLUMN answer TEXT NOT NULL DEFAULT ''")
        }
    }
