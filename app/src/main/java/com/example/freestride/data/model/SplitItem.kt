package com.example.freestride.data.model

data class SplitItem(
    val index: Int,
    val distanceMeters: Double,
    val durationMillis: Long,
    val paceSecondsPerKm: Double,
    val elevationDeltaMeters: Double
)
