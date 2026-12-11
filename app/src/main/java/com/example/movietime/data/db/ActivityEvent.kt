package com.example.movietime.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "activity_events",
    indices = [Index(value = ["timestamp"])]
)
data class ActivityEvent(
    @PrimaryKey(autoGenerate = true) val eventId: Long = 0,
    val mediaId: Int,
    val title: String,
    val posterPath: String?,
    val mediaType: String,
    val actionType: String,
    val timestamp: Long = System.currentTimeMillis()
)
