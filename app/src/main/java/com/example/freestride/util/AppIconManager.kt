package com.example.freestride.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.freestride.data.model.AppIconVariant

object AppIconManager {
    fun applyIcon(context: Context, variant: AppIconVariant) {
        val pm = context.packageManager
        val pkg = context.packageName
        AppIconVariant.entries.forEach { entry ->
            val component = ComponentName(pkg, "$pkg${entry.aliasSuffix}")
            val desired = if (entry == variant) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                if (pm.getComponentEnabledSetting(component) != desired) {
                    pm.setComponentEnabledSetting(component, desired, PackageManager.DONT_KILL_APP)
                }
            }
        }
    }
}
