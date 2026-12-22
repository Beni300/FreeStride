package com.example.freestride.util

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object FormatUtils {
    const val METERS_PER_KM = 1000.0
    const val METERS_PER_MILE = 1609.344
    const val FEET_PER_METER = 3.28084

    fun distanceValue(distanceMeters: Double, useMiles: Boolean): Double {
        return if (useMiles) distanceMeters / METERS_PER_MILE else distanceMeters / METERS_PER_KM
    }

    fun distanceUnit(useMiles: Boolean): String = if (useMiles) "mi" else "km"

    fun paceUnit(useMiles: Boolean): String = if (useMiles) "/mi" else "/km"

    fun elevationUnit(useMiles: Boolean): String = if (useMiles) "ft" else "m"

    fun speedUnit(useMiles: Boolean): String = if (useMiles) "mph" else "km/h"

    fun formatDistance(
        distanceMeters: Double,
        useMiles: Boolean,
        includeUnit: Boolean = true,
        locale: Locale = Locale.getDefault()
    ): String {
        val value = distanceValue(distanceMeters.coerceAtLeast(0.0), useMiles)
        val nf = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        val formatted = nf.format(value)
        return if (includeUnit) "$formatted ${distanceUnit(useMiles)}" else formatted
    }

    fun formatDistanceCompact(
        distanceMeters: Double,
        useMiles: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        val value = distanceValue(distanceMeters.coerceAtLeast(0.0), useMiles)
        val digits = if (value >= 100.0) 0 else 1
        val nf = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = digits
            maximumFractionDigits = digits
        }
        return nf.format(value)
    }

    fun formatDuration(durationMillis: Long): String {
        val totalSeconds = (durationMillis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatPace(
        secondsPerKm: Double,
        useMiles: Boolean,
        includeUnit: Boolean = true
    ): String {
        if (!secondsPerKm.isFinite() || secondsPerKm <= 0.0 || secondsPerKm > 3600.0) {
            return if (includeUnit) "--:-- ${paceUnit(useMiles)}" else "--:--"
        }
        val adjusted = if (useMiles) {
            secondsPerKm * (METERS_PER_MILE / METERS_PER_KM)
        } else {
            secondsPerKm
        }
        val totalSeconds = adjusted.roundToLong()
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val core = String.format(Locale.US, "%d:%02d", minutes, seconds)
        return if (includeUnit) "$core ${paceUnit(useMiles)}" else core
    }

    fun formatElevation(
        elevationMeters: Double,
        useMiles: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        val value = if (useMiles) elevationMeters * FEET_PER_METER else elevationMeters
        val nf = NumberFormat.getIntegerInstance(locale)
        return "${nf.format(value.roundToInt())} ${elevationUnit(useMiles)}"
    }

    fun formatSpeed(
        speedDisplay: Double,
        useMiles: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        val nf = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
        return "${nf.format(speedDisplay.coerceAtLeast(0.0))} ${speedUnit(useMiles)}"
    }

    fun formatDateTime(timestampMillis: Long, locale: Locale = Locale.getDefault()): String {
        val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
        return Instant.ofEpochMilli(timestampMillis)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }

    fun formatShortDate(timestampMillis: Long, locale: Locale = Locale.getDefault()): String {
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
        return Instant.ofEpochMilli(timestampMillis)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }

    fun defaultActivityTitle(sportDisplayName: String): String {
        val hour = LocalTime.now().hour
        val period = when (hour) {
            in 4..11 -> "Morning"
            in 12..16 -> "Afternoon"
            in 17..20 -> "Evening"
            else -> "Night"
        }
        return "$period $sportDisplayName"
    }

    fun safeFileName(title: String): String {
        return title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "freestride_activity" }
    }
}
