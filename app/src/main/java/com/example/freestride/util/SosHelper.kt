package com.example.freestride.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import com.example.freestride.R
import java.util.Locale
import kotlin.math.roundToInt

object SosHelper {

    fun getBatteryPercent(context: Context): Int {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        return pct.coerceIn(-1, 100)
    }

    fun buildSosMessage(
        context: Context,
        latitude: Double?,
        longitude: Double?,
        altitudeMeters: Double?,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val battery = getBatteryPercent(context)
        val batteryText = if (battery >= 0) "$battery%" else "N/A"
        val timeText = FormatUtils.formatDateTime(timestampMillis)

        return if (latitude != null && longitude != null) {
            val coords = String.format(Locale.US, "%.6f, %.6f", latitude, longitude)
            val ele = altitudeMeters?.roundToInt()?.let { "${it} m" } ?: "N/A"
            context.getString(R.string.sos_sms_body, coords, ele, timeText, batteryText)
        } else {
            context.getString(R.string.sos_sms_body_no_fix, timeText, batteryText)
        }
    }

    fun openSmsComposer(context: Context, message: String): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:")
            putExtra("sms_body", message)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun copyToClipboard(context: Context, message: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("FreeStride SOS", message))
    }
}
