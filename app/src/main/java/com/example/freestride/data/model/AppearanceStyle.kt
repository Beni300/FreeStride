package com.example.freestride.data.model

enum class AppearanceStyle {
    STANDARD,
    LIQUID_GLASS, // shown as clear glass; the name is what existing installs have saved
    FROSTED_GLASS;

    companion object {
        fun fromName(name: String?): AppearanceStyle =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}
