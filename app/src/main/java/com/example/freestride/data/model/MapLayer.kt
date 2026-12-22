package com.example.freestride.data.model

enum class MapLayer(
    val displayName: String,
    val description: String,
    val attribution: String
) {
    STANDARD(
        displayName = "Simple",
        description = "Streets & parks",
        attribution = "© OpenStreetMap contributors"
    ),
    TERRAIN(
        displayName = "Terrain",
        description = "Topographic contours",
        attribution = "© OpenTopoMap (CC-BY-SA)"
    ),
    SATELLITE(
        displayName = "Satellite",
        description = "Aerial imagery",
        attribution = "Imagery © Esri"
    );

    companion object {
        fun fromName(name: String?): MapLayer =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}
