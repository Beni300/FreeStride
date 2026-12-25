package com.example.freestride.data.model

enum class AccentColor {
    LIME,
    STRAVA_ORANGE,
    ELECTRIC_BLUE,
    CORAL,
    PURPLE,
    DYNAMIC; // wallpaper colours, Android 12+; older versions show LIME

    companion object {
        fun fromName(name: String?): AccentColor =
            entries.firstOrNull { it.name == name } ?: LIME
    }
}
