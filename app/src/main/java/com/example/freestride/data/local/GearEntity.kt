package com.example.freestride.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "gear")
data class GearEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val gearType: String, // "SHOE", "BIKE", "SKIS"
    val distanceMeters: Double = 0.0,
    val verticalMeters: Double = 0.0,
    val thresholdMeters: Double = 500_000.0,
    val isActive: Boolean = true
)
