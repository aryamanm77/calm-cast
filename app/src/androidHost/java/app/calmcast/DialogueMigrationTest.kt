package app.calmcast

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.calmcast.data.*
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class DialogueMigrationTest {
    @Test fun upgradeFromBuild14() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<CalmCast>()
        val old = Json.decodeFromString<List<Collocation>>(
            File("src/androidHost/fixtures/build14-collocations.json").readText()
        )
        val tables = JSONObject(File("schemas/app.calmcast.data.WordsDb/2.json").readText())
            .getJSONObject("database").getJSONArray("entities")
        app.openOrCreateDatabase("collocation.db", Context.MODE_PRIVATE, null).use { db ->
            db.beginTransaction()
            try {
                for (i in 0 until tables.length()) {
                    val table = tables.getJSONObject(i)
                    fun create(obj: JSONObject) = db.execSQL(obj.getString("createSql")
                        .replace("\${TABLE_NAME}", table.getString("tableName")))
                    create(table)
                    val indices = table.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) create(indices.getJSONObject(j))
                }
                old.forEach {
                    db.execSQL("INSERT OR IGNORE INTO VerbCategory VALUES(?,?)",arrayOf(it.category,it.verb))
                    db.execSQL("INSERT INTO Collocation VALUES(?,?,?,?,?,?,?)",
                        arrayOf(it.id,it.verb,it.category,it.phrase,it.example,it.sourceOrder,it.version))
                }
                for (name in fixedLists + "Weekend") {
                    db.execSQL("INSERT INTO WordCollection VALUES(?)", arrayOf(name))
                    db.execSQL("INSERT INTO Membership VALUES(?, 'give-050', 12)", arrayOf(name))
                }
                db.execSQL("INSERT INTO RecentWord VALUES('give-016', 1234)")
                db.execSQL("INSERT INTO WordResume(ids,offset,example,cycle,slot) VALUES('give-016,give-050',1,1,1,1)")
                db.version = 2
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        val repo = CollocationRepository(app)
        val current = repo.load().rows
        assertEquals(old.map { it.id }, current.map { it.id })
        assertTrue(current.all { it.question.isEmpty() && it.example.endsWith(".") })
        assertEquals((fixedLists + "Weekend").map { Membership(it,"give-050",12) }.toSet(),
            repo.dao.memberships().first().toSet())
        assertEquals(listOf(RecentWord("give-016",1234)),repo.dao.history().first())
        val saved = repo.dao.resume().first()!!
        assertEquals("give-050", saved.resolve(current)[saved.offset].id)
    }
}
