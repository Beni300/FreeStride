package com.example.freestride.data.model

enum class AppIconVariant(val aliasSuffix: String) {
    OBSIDIAN(".LauncherObsidian"),
    LIQUID_GLASS(".LauncherGlass"),
    ALPINE_BLUE(".LauncherAlpine");

    companion object {
        fun fromName(raw: String?): AppIconVariant =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OBSIDIAN
    }
}
