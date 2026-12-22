package com.example.freestride.location

import android.content.Context
import android.location.Location
import android.os.Build
import androidx.core.location.LocationCompat
import androidx.core.location.altitude.AltitudeConverterCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Converts raw WGS84 ellipsoidal GPS heights (e.g., ~524 m in Jona, CH) to true Mean Sea Level
 * (orthometric MSL) altitude (e.g., ~475.2 m in Jona, CH) using Android's geoid model backport
 * [AltitudeConverterCompat] off the main thread.
 */
object MslAltitudeResolver {

    suspend fun resolveMslAltitudeMeters(
        context: Context,
        location: Location,
        barometerFallback: Double? = null
    ): Double? {
        if (!location.hasAltitude()) {
            return barometerFallback
        }

        val nativeMsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && location.hasMslAltitude()) {
            location.mslAltitudeMeters
        } else {
            null
        }
        if (nativeMsl != null && nativeMsl.isFinite()) {
            return nativeMsl
        }

        val converted = withContext(Dispatchers.IO) {
            runCatching {
                AltitudeConverterCompat.addMslAltitudeToLocation(context.applicationContext, location)
                if (LocationCompat.hasMslAltitude(location)) {
                    LocationCompat.getMslAltitudeMeters(location)
                } else {
                    null
                }
            }.getOrNull()
        }

        return selectAltitudeMeters(
            hasMslAltitude = converted != null && converted.isFinite(),
            mslAltitudeMeters = converted ?: Double.NaN,
            hasRawAltitude = location.hasAltitude(),
            rawAltitudeMeters = location.altitude,
            barometerFallback = barometerFallback
        )
    }

    /**
     * Pure-Kotlin altitude selection helper favoring true MSL altitude over raw WGS84 height.
     */
    fun selectAltitudeMeters(
        hasMslAltitude: Boolean,
        mslAltitudeMeters: Double,
        hasRawAltitude: Boolean,
        rawAltitudeMeters: Double,
        barometerFallback: Double? = null
    ): Double? {
        if (hasMslAltitude && mslAltitudeMeters.isFinite()) return mslAltitudeMeters
        if (hasRawAltitude && rawAltitudeMeters.isFinite()) return rawAltitudeMeters
        return barometerFallback?.takeIf { it.isFinite() }
    }
}
