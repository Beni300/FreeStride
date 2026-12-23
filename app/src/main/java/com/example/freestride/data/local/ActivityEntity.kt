package com.example.freestride.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "activities",
    indices = [Index(value = ["startTimeMillis"])]
)
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val sportType: String,
    val startTimeMillis: Long,
    val durationMillis: Long,
    val distanceMeters: Double,
    val elevationGainMeters: Double,
    val avgPaceSecondsPerKm: Double,
    val encodedPolyline: String,
    val movingDurationMillis: Long = 0L,
    val elevationLossMeters: Double = 0.0,
    val minElevationMeters: Double = 0.0,
    val maxElevationMeters: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val runsCount: Int = 0,
    val downhillDistanceMeters: Double = 0.0,
    val downhillDurationMillis: Long = 0L,
    val verticalDropMeters: Double = 0.0,
    val maxDownhillSpeedMps: Double = 0.0,
    val gearId: Long? = null,
    val pisteSummary: String = ""
)
