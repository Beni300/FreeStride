package com.example.freestride.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "track_points",
    foreignKeys = [
        ForeignKey(
            entity = ActivityEntity::class,
            parentColumns = ["id"],
            childColumns = ["activityId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["activityId"])]
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val activityId: Long,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double,
    val timestampMillis: Long,
    val speedMps: Float,
    val accuracyMeters: Float,
    val isLiftSegment: Boolean = false
)
