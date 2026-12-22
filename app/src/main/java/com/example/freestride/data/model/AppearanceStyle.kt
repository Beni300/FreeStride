package com.example.freestride.data.model

enum class AppearanceStyle {
    STANDARD,
    LIQUID_GLASS;

    companion object {
        fun fromName(name: String?): AppearanceStyle =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}
