package io.github.mario2712.dropcrate.data.db

import android.app.Application
import androidx.room.Room
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MigrationTest {

    private fun normalize(sql: String) = sql.replace("IF NOT EXISTS ", "").replace(Regex("\\s+"), " ").trim()

    /**
     * Die Migration 1→2 muss exakt die Tabellen/Indizes erzeugen, die Room für v2 erwartet –
     * sonst würde Room beim Öffnen der bestehenden Datenbank abbrechen (und Favoriten/Playlists wären gefährdet).
     */
    @Test
    fun `migration 1 to 2 creates exactly the schema room expects`() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        val expected = mutableListOf<String>()
        db.openHelper.readableDatabase.query("SELECT sql FROM sqlite_master WHERE tbl_name = 'play_event' AND sql IS NOT NULL").use { c ->
            while (c.moveToNext()) expected += normalize(c.getString(0))
        }
        db.close()
        assertEquals(expected.sorted(), DropcrateDatabase.MIGRATION_1_2_SQL.map(::normalize).sorted())
    }

    @Test
    fun `migration statements run on an existing database without touching other data`() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        val w = db.openHelper.writableDatabase
        w.execSQL("INSERT INTO playlist (name, created, updated) VALUES ('Behalten', 1, 1)")
        w.execSQL("DROP TABLE play_event")
        DropcrateDatabase.MIGRATION_1_2_SQL.forEach(w::execSQL)
        w.execSQL("INSERT INTO play_event (songId, startedAt, listenedMs, counted, skipped) VALUES ('s', 1, 2, 1, 0)")
        w.query("SELECT COUNT(*) FROM playlist").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        w.query("SELECT COUNT(*) FROM play_event").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.close()
    }

    @Test
    fun `migration 2 to 3 creates exactly the schema room expects`() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        val expected = mutableListOf<String>()
        db.openHelper.readableDatabase.query("SELECT sql FROM sqlite_master WHERE tbl_name = 'transfer_job' AND sql IS NOT NULL").use { c ->
            while (c.moveToNext()) expected += normalize(c.getString(0))
        }
        db.close()
        assertEquals(expected.sorted(), DropcrateDatabase.MIGRATION_2_3_SQL.map(::normalize).sorted())
    }

    @Test
    fun `migration 3 to 4 creates exactly the schema room expects`() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        val expected = mutableListOf<String>()
        db.openHelper.readableDatabase.query("SELECT sql FROM sqlite_master WHERE tbl_name = 'tag_outbox' AND sql IS NOT NULL").use { c ->
            while (c.moveToNext()) expected += normalize(c.getString(0))
        }
        db.close()
        assertEquals(expected.sorted(), DropcrateDatabase.MIGRATION_3_4_SQL.map(::normalize).sorted())
    }

    @Test
    fun `migration 4 to 5 creates exactly the index room expects`() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        val expected = mutableListOf<String>()
        db.openHelper.readableDatabase.query(
            "SELECT sql FROM sqlite_master WHERE name = 'index_song_file_songId_status_source' AND sql IS NOT NULL",
        ).use { c -> while (c.moveToNext()) expected += normalize(c.getString(0)) }
        db.close()
        assertEquals(1, expected.size)
        assertEquals(expected, DropcrateDatabase.MIGRATION_4_5_SQL.map(::normalize))
    }

    @Test
    fun `migration 5 to 6 adds the guest column exactly like room expects`() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        val w = db.openHelper.writableDatabase
        fun column(table: String): List<String> = w.query("PRAGMA table_info(`$table`)").use { c ->
            val out = mutableListOf<String>()
            while (c.moveToNext()) {
                if (c.getString(c.getColumnIndexOrThrow("name")) == "guest") {
                    out += listOf(c.getString(c.getColumnIndexOrThrow("type")), c.getInt(c.getColumnIndexOrThrow("notnull")).toString(),
                        c.getString(c.getColumnIndexOrThrow("dflt_value")))
                }
            }
            out
        }
        val expected = column("song_person")
        w.execSQL("CREATE TABLE `old_song_person` (`songId` TEXT NOT NULL)")
        DropcrateDatabase.MIGRATION_5_6_SQL.forEach { w.execSQL(it.replace("`song_person`", "`old_song_person`")) }
        assertEquals(listOf("INTEGER", "1", "0"), expected)
        assertEquals(expected, column("old_song_person"))
        db.close()
    }

    @Test
    fun `migration 6 to 7 creates exactly the album extra table room expects`() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        val expected = mutableListOf<String>()
        db.openHelper.readableDatabase.query("SELECT sql FROM sqlite_master WHERE tbl_name = 'song_album_extra' AND sql IS NOT NULL").use { c ->
            while (c.moveToNext()) expected += normalize(c.getString(0))
        }
        db.close()
        assertEquals(2, expected.size)
        assertEquals(expected.sorted(), DropcrateDatabase.MIGRATION_6_7_SQL.map(::normalize).sorted())
    }

    @Test
    fun `migrations 7 to 9 create exactly the album info table room expects`() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        val w = db.openHelper.writableDatabase
        fun columns(table: String): List<String> = w.query("PRAGMA table_info(`$table`)").use { c ->
            val out = mutableListOf<String>()
            while (c.moveToNext()) {
                out += listOf("name", "type", "notnull", "dflt_value", "pk").joinToString("|") { c.getString(c.getColumnIndexOrThrow(it)) ?: "null" }
            }
            out
        }
        val expected = columns("album_info")
        (DropcrateDatabase.MIGRATION_7_8_SQL + DropcrateDatabase.MIGRATION_8_9_SQL).forEach { w.execSQL(it.replace("`album_info`", "`chk_album_info`")) }
        assertEquals(5, expected.size)
        assertEquals(expected, columns("chk_album_info"))
        db.close()
    }

    @Test
    fun `migration 8 to 9 adds the area column exactly like room expects`() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        val w = db.openHelper.writableDatabase
        fun column(table: String): List<String?> = w.query("PRAGMA table_info(`$table`)").use { c ->
            val out = mutableListOf<String?>()
            while (c.moveToNext()) {
                if (c.getString(c.getColumnIndexOrThrow("name")) == "area") {
                    out += listOf(c.getString(c.getColumnIndexOrThrow("type")), c.getInt(c.getColumnIndexOrThrow("notnull")).toString(),
                        c.getString(c.getColumnIndexOrThrow("dflt_value")))
                }
            }
            out
        }
        val expected = column("album_info")
        w.execSQL("CREATE TABLE `old_album_info` (`title` TEXT NOT NULL)")
        DropcrateDatabase.MIGRATION_8_9_SQL.forEach { w.execSQL(it.replace("`album_info`", "`old_album_info`")) }
        assertEquals(listOf("INTEGER", "0", null), expected)
        assertEquals(expected, column("old_album_info"))
        db.close()
    }
}
