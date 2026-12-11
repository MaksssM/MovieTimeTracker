package com.example.movietime.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ActivityEventDao {
    @Insert
    suspend fun insert(event: ActivityEvent)

    @Query("SELECT * FROM activity_events ORDER BY timestamp DESC, eventId DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ActivityEvent>>

    @Query("DELETE FROM activity_events WHERE eventId NOT IN (SELECT eventId FROM activity_events ORDER BY timestamp DESC, eventId DESC LIMIT 200)")
    suspend fun trimToLatest()

    @Query("DELETE FROM activity_events WHERE actionType = 'SEARCHED'")
    suspend fun clearSearchEvents()

    @Query("DELETE FROM activity_events WHERE actionType = 'SEARCHED' AND mediaId = :mediaId AND mediaType = :mediaType")
    suspend fun deleteSearchEvents(mediaId: Int, mediaType: String)
}
