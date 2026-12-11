package com.example.movietime.data.db

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Migration tests for [AppDatabase].
 *
 * The 12->13 test is a plain SQL-shape check (the old migration added a
 * `watchDate` column that no entity maps, causing schema drift).
 * The 16->17 test is end-to-end under Robolectric: it builds a real v17
 * database, rewrites it to look like a v16 database that went through the
 * old 12->13 migration (stray `watchDate` column, user_version=16), then
 * reopens it with MIGRATION_16_17 and verifies Room validation passes and
 * the data survives.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppDatabaseMigrationTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val dbName = "migration-test.db"

    private val sampleItem = WatchedItem(
        id = 1,
        title = "Alien",
        posterPath = "/poster.jpg",
        releaseDate = "1979-01-01",
        runtime = 117,
        mediaType = "movie",
        overview = "In space no one can hear you scream",
        voteAverage = 8.5,
        userRating = 9f,
        episodeRuntime = null,
        totalEpisodes = null,
        isOngoing = false,
        status = null,
        lastUpdated = 1_000L,
        genreIds = "28,878",
        watchCount = 3
    )

    @Before
    fun setUp() {
        deleteDbFiles()
    }

    @After
    fun tearDown() {
        deleteDbFiles()
    }

    private fun deleteDbFiles() {
        context.deleteDatabase(dbName)
        listOf("", "-journal", "-wal", "-shm").forEach { suffix ->
            context.getDatabasePath(dbName + suffix).delete()
        }
    }

    private fun buildDatabase(withMigration: Boolean = false): AppDatabase {
        val builder = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
        if (withMigration) {
            builder.addMigrations(AppDatabase.MIGRATION_16_17)
        }
        return builder.build()
    }

    @Test
    fun migration12to13_doesNotAddStrayWatchDateColumn() {
        val db = mock<SupportSQLiteDatabase>()

        AppDatabase.MIGRATION_12_13.migrate(db)

        val sqlCaptor = argumentCaptor<String>()
        verify(db, atLeastOnce()).execSQL(sqlCaptor.capture())
        val statements = sqlCaptor.allValues
        assertTrue(statements.any { it.contains("watchCount") })
        assertFalse(statements.any { it.contains("watchDate") })
    }

    @Test
    fun migration16to17_dropsStrayWatchDateColumnAndPreservesData() {
        // 1. Create current schema and insert a row.
        val fresh = buildDatabase()
        runBlocking { fresh.watchedItemDao().insert(sampleItem) }
        fresh.close()

        // 2. Rewind the file to a v16 database carrying the stray column
        //    left behind by the historical MIGRATION_12_13.
        val path = context.getDatabasePath(dbName).path
        val sqlite = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE)
        sqlite.execSQL("ALTER TABLE watched_items ADD COLUMN watchDate INTEGER DEFAULT NULL")
        sqlite.execSQL("UPDATE watched_items SET watchDate = 42 WHERE id = 1")
        sqlite.execSQL("PRAGMA user_version = 16")
        sqlite.close()

        // 3. Reopen: Room must run MIGRATION_16_17 and pass schema validation
        //    (it throws before the assertions if the table shape is wrong).
        val migrated = buildDatabase(withMigration = true)
        val items = runBlocking { migrated.watchedItemDao().getAllSync() }

        assertEquals(1, items.size)
        val item = items.single()
        assertEquals(sampleItem.id, item.id)
        assertEquals(sampleItem.title, item.title)
        assertEquals(sampleItem.posterPath, item.posterPath)
        assertEquals(sampleItem.runtime, item.runtime)
        assertEquals(sampleItem.userRating, item.userRating)
        assertEquals(sampleItem.genreIds, item.genreIds)
        assertEquals(sampleItem.watchCount, item.watchCount)

        // 4. The stray column is really gone.
        val columnNames = mutableListOf<String>()
        migrated.openHelper.writableDatabase
            .query("PRAGMA table_info(watched_items)").use { cursor ->
                while (cursor.moveToNext()) {
                    columnNames += cursor.getString(1)
                }
            }
        assertFalse("watchDate column should be dropped by MIGRATION_16_17", columnNames.contains("watchDate"))
        assertTrue(columnNames.contains("watchCount"))

        migrated.close()
    }
}
