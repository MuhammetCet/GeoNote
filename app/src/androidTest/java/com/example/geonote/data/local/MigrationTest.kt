package com.example.geonote.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.geonote.data.model.NoteEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val testDbName = "migration_test_db"

    @Before
    fun setUp() {
        context.deleteDatabase(testDbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(testDbName)
    }

    @Test
    fun migration1to2_keepsNotesAndResetsSync() = runBlocking {
        createVersion1Database()

        val db = Room.databaseBuilder(context, GeoNoteDataBase::class.java, testDbName)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
        try {
            val note = db.getNoteDao().getNoteById("n1")
            checkNotNull(note)
            assertEquals("Baslik", note.title)
            assertEquals("", note.ownerId)
            assertFalse(note.isPublic)
            assertFalse(note.isSynced)
            assertEquals("", note.review)
        } finally {
            db.close()
        }
    }

    @Test
    fun claimOrphanNotes_assignsOnlyOwnerless() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, GeoNoteDataBase::class.java).build()
        try {
            val dao = db.getNoteDao()
            dao.insertNote(NoteEntity(id = "orphan", title = "a", description = "", latitude = 0.0, longitude = 0.0, isSynced = true))
            dao.insertNote(NoteEntity(id = "other", title = "b", description = "", latitude = 0.0, longitude = 0.0, isSynced = true, ownerId = "u2"))

            dao.claimOrphanNotes("u1")

            val orphan = dao.getNoteById("orphan")!!
            assertEquals("u1", orphan.ownerId)
            assertFalse(orphan.isSynced)
            val other = dao.getNoteById("other")!!
            assertEquals("u2", other.ownerId)
            assertEquals(true, other.isSynced)
        } finally {
            db.close()
        }
    }

    private fun createVersion1Database() {
        val file = context.getDatabasePath(testDbName)
        file.parentFile?.mkdirs()
        val raw = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            raw.execSQL(
                "CREATE TABLE IF NOT EXISTS `notes_table` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                    "`description` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
                    "`timestamp` INTEGER NOT NULL, `isSynced` INTEGER NOT NULL, PRIMARY KEY(`id`))"
            )
            raw.execSQL(
                "INSERT INTO notes_table (id, title, description, latitude, longitude, timestamp, isSynced) " +
                    "VALUES ('n1', 'Baslik', 'Aciklama', 1.0, 2.0, 1000, 1)"
            )
            raw.version = 1
        } finally {
            raw.close()
        }
    }
}
