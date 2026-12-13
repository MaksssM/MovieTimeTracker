package com.example.movietime.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.movietime.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import kotlinx.coroutines.cancelAndJoin
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for the collections list freshness (Phase 3.2 follow-up).
 *
 * The stream must be observed with ONE persistent subscription in REAL time:
 * Room queries run on real executor threads and the repository flow uses
 * Dispatchers.IO, so a virtual-time test scope (runTest) would expire its
 * timeout before any emission arrives. runBlocking + Channel mirrors the
 * production collector (ViewModel init) and proves re-emission while subscribed,
 * not just initial DB state on a cold re-subscription.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CollectionsRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: CollectionsRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        repository = CollectionsRepository(db.userCollectionDao(), db.collectionItemDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** Subscribes once and records every emission into [channel] until cancelled. */
    private fun CoroutineScope.subscribe(
        channel: Channel<List<CollectionWithCount>>
    ): Job = launch {
        repository.observeCollectionsWithCounts().collect { channel.trySend(it) }
    }

    private suspend fun awaitEmission(
        channel: Channel<List<CollectionWithCount>>,
        predicate: (List<CollectionWithCount>) -> Boolean
    ): List<CollectionWithCount> {
        val seen = mutableListOf<List<CollectionWithCount>>()
        return try {
            withTimeout(10_000) {
                var result: List<CollectionWithCount>? = null
                while (result == null) {
                    val value = channel.receive()
                    seen += value
                    if (predicate(value)) result = value
                }
                result!!
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("Timed out waiting for emission. Seen: $seen", e)
        }
    }

    @Test
    fun stream_reflectsMutationsWhileSubscribed() = runBlocking {
        val channel = Channel<List<CollectionWithCount>>(Channel.UNLIMITED)
        val job = subscribe(channel)
        try {
            // Empty DB emits an empty list on subscribe.
            val initial = awaitEmission(channel) { it.isEmpty() }
            assertEquals(0, initial.size)

            // Create -> appears immediately, count 0.
            val id = repository.createCollection("TestCol", null, null)
            val afterCreate = awaitEmission(channel) { list -> list.any { it.collection.id == id } }
            assertEquals(0, afterCreate.first { it.collection.id == id }.itemCount)

            // Second (control) collection: must stay untouched by everything below.
            val otherId = repository.createCollection("OtherCol", null, null)
            repository.addItemToCollection(otherId, 11, "movie", "Other1", "/other1.jpg")
            repository.addItemToCollection(otherId, 12, "movie", "Other2", "/other2.jpg")
            fun otherRow(list: List<CollectionWithCount>) = list.firstOrNull { it.collection.id == otherId }
            awaitEmission(channel) { list ->
                val r = otherRow(list)
                r != null && r.itemCount == 2 && r.previewPosters == listOf("/other2.jpg", "/other1.jpg")
            }

            // Add item -> count updates while still subscribed.
            repository.addItemToCollection(id, 603, "movie", "The Matrix", "/p.jpg")
            val afterAdd = awaitEmission(channel) { list ->
                list.firstOrNull { it.collection.id == id }?.itemCount == 1
            }
            assertEquals(listOf("/p.jpg"), afterAdd.first { it.collection.id == id }.previewPosters)

            // Rename -> list shows the new name.
            val current = repository.getCollectionById(id)!!
            repository.updateCollection(current.copy(name = "Renamed"))
            val afterRename = awaitEmission(channel) { list ->
                list.firstOrNull { it.collection.id == id }?.collection?.name == "Renamed"
            }
            assertEquals("OtherCol", afterRename.first { it.collection.id == otherId }.collection.name)
            assertEquals(2, afterRename.first { it.collection.id == otherId }.itemCount)

            // Direct DAO write WITHOUT the repository's updatedAt touch must still
            // refresh counts — the stream combines both tables. Explicit addedAt
            // avoids DESC-order ties; a null-poster item pins NULL filtering.
            db.collectionItemDao().insert(
                com.example.movietime.data.db.CollectionItem(id, 999, "movie", "Direct", "/d.jpg", addedAt = 9_999_999L)
            )
            db.collectionItemDao().insert(
                com.example.movietime.data.db.CollectionItem(id, 998, "movie", "NoPoster", null, addedAt = 9_999_998L)
            )
            val afterDirect = awaitEmission(channel) { list ->
                list.firstOrNull { it.collection.id == id }?.itemCount == 3
            }
            assertEquals(
                listOf("/d.jpg", "/p.jpg").toSet(),
                afterDirect.first { it.collection.id == id }.previewPosters.toSet()
            )
            // Direct delete must also refresh (awaited, not fire-and-forget).
            db.collectionItemDao().deleteFromCollection(id, 998, "movie")
            db.collectionItemDao().deleteFromCollection(id, 999, "movie")
            val afterDirectDelete = awaitEmission(channel) { list ->
                val r = list.firstOrNull { it.collection.id == id }
                r != null && r.itemCount == 1 && r.previewPosters == listOf("/p.jpg")
            }
            assertEquals(1, afterDirectDelete.first { it.collection.id == id }.itemCount)

            // Remove item -> count back to 0, previews cleared.
            repository.removeItemFromCollection(id, 603, "movie")
            val afterRemove = awaitEmission(channel) { list ->
                val row = list.firstOrNull { it.collection.id == id }
                row != null && row.itemCount == 0 && row.previewPosters.isEmpty()
            }
            assertEquals(0, afterRemove.first { it.collection.id == id }.itemCount)

            // Delete the NON-EMPTY control collection -> gone from the stream,
            // its items cascade-deleted, the other collection intact.
            repository.deleteCollection(otherId)
            val afterOtherDelete = awaitEmission(channel) { list -> list.none { it.collection.id == otherId } }
            assertTrue(afterOtherDelete.any { it.collection.id == id })
            assertEquals(0, repository.getItemsForCollectionSync(otherId).size)
            assertNull(repository.getCollectionById(otherId))

            // Delete -> disappears from the stream.
            repository.deleteCollection(id)
            awaitEmission(channel) { list -> list.none { it.collection.id == id } }
            assertNull(repository.getCollectionById(id))
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun oneShotList_matchesReactiveState() = runBlocking {
        val channel = Channel<List<CollectionWithCount>>(Channel.UNLIMITED)
        val job = subscribe(channel)
        try {
            val id = repository.createCollection("OneShot", null, null)
            repository.addItemToCollection(id, 27205, "movie", "Inception", "/p.jpg")

            val reactive = awaitEmission(channel) { list ->
                list.firstOrNull { it.collection.id == id }?.itemCount == 1
            }
            val oneShot = repository.getCollectionsWithCounts()
            assertEquals(
                reactive.first { it.collection.id == id }.itemCount,
                oneShot.first { it.collection.id == id }.itemCount
            )
            assertEquals(
                reactive.first { it.collection.id == id }.previewPosters,
                oneShot.first { it.collection.id == id }.previewPosters
            )
            assertEquals("OneShot", oneShot.first { it.collection.id == id }.collection.name)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun emptyDatabase_emitsEmptyList() = runBlocking {
        val channel = Channel<List<CollectionWithCount>>(Channel.UNLIMITED)
        val job = subscribe(channel)
        try {
            val first = awaitEmission(channel) { true }
            assertNotNull(first)
            assertEquals(0, first.size)
        } finally {
            job.cancelAndJoin()
        }
    }
}
