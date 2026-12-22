package com.example.freestride.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "privacy_zones")
data class PrivacyZoneEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double = 300.0
)
