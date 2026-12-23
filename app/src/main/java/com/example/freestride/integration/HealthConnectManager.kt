package com.example.freestride.integration

import android.content.Context
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Velocity
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.data.model.SportType
import java.time.Instant
import java.time.ZoneOffset

object HealthConnectManager {

    private const val PERMISSION_WRITE_EXERCISE_ROUTE = "android.permission.health.WRITE_EXERCISE_ROUTE"

    val REQUIRED_PERMISSIONS: Set<String> = buildSet {
        add(HealthPermission.getWritePermission(ExerciseSessionRecord::class))
        add(HealthPermission.getWritePermission(DistanceRecord::class))
        add(HealthPermission.getWritePermission(SpeedRecord::class))
        add(HealthPermission.getWritePermission(ElevationGainedRecord::class))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(PERMISSION_WRITE_EXERCISE_ROUTE)
        }
    }

    fun isAvailable(context: Context): Boolean {
        return runCatching {
            HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
        }.getOrDefault(false)
    }

    suspend fun writeWorkout(
        context: Context,
        activity: ActivityEntity,
        points: List<TrackPointEntity>
    ): Result<Unit> = runCatching {
        if (!isAvailable(context)) {
            error("Health Connect is not available on this device.")
        }
        val client = HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        if (!granted.contains(HealthPermission.getWritePermission(ExerciseSessionRecord::class))) {
            error("Health Connect write permission not granted.")
        }

        val startInstant = Instant.ofEpochMilli(activity.startTimeMillis)
        val endInstant = Instant.ofEpochMilli(
            activity.startTimeMillis + activity.durationMillis.coerceAtLeast(1000L)
        )
        val offset = ZoneOffset.systemDefault().rules.getOffset(startInstant)
        val sport = SportType.fromString(activity.sportType)
        val exerciseType = when (sport) {
            SportType.RUN -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
            SportType.RIDE -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
            SportType.WALK -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
            SportType.HIKE -> ExerciseSessionRecord.EXERCISE_TYPE_HIKING
            SportType.SKI -> ExerciseSessionRecord.EXERCISE_TYPE_SKIING
            SportType.SNOWBOARD -> ExerciseSessionRecord.EXERCISE_TYPE_SNOWBOARDING
        }

        val metadata = Metadata.manualEntry()
        val route = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            points.size >= 2 &&
            granted.contains(PERMISSION_WRITE_EXERCISE_ROUTE)
        ) {
            ExerciseRoute(
                points.map {
                    ExerciseRoute.Location(
                        time = Instant.ofEpochMilli(it.timestampMillis),
                        latitude = it.latitude,
                        longitude = it.longitude,
                        altitude = Length.meters(it.altitude),
                        horizontalAccuracy = Length.meters(it.accuracyMeters.toDouble().coerceAtLeast(1.0))
                    )
                }
            )
        } else null

        val records = mutableListOf<androidx.health.connect.client.records.Record>(
            ExerciseSessionRecord(
                startTime = startInstant,
                startZoneOffset = offset,
                endTime = endInstant,
                endZoneOffset = offset,
                exerciseType = exerciseType,
                title = activity.title,
                exerciseRoute = route,
                metadata = metadata
            )
        )

        if (granted.contains(HealthPermission.getWritePermission(DistanceRecord::class)) && activity.distanceMeters > 0.0) {
            records.add(
                DistanceRecord(
                    startTime = startInstant,
                    startZoneOffset = offset,
                    endTime = endInstant,
                    endZoneOffset = offset,
                    distance = Length.meters(activity.distanceMeters),
                    metadata = metadata
                )
            )
        }

        if (granted.contains(HealthPermission.getWritePermission(ElevationGainedRecord::class)) && activity.elevationGainMeters > 0.0) {
            records.add(
                ElevationGainedRecord(
                    startTime = startInstant,
                    startZoneOffset = offset,
                    endTime = endInstant,
                    endZoneOffset = offset,
                    elevation = Length.meters(activity.elevationGainMeters),
                    metadata = metadata
                )
            )
        }

        if (granted.contains(HealthPermission.getWritePermission(SpeedRecord::class)) && points.isNotEmpty()) {
            val samples = points.filter { it.speedMps >= 0f }.map {
                SpeedRecord.Sample(
                    time = Instant.ofEpochMilli(it.timestampMillis),
                    speed = Velocity.metersPerSecond(it.speedMps.toDouble())
                )
            }
            if (samples.isNotEmpty()) {
                records.add(
                    SpeedRecord(
                        startTime = startInstant,
                        startZoneOffset = offset,
                        endTime = endInstant,
                        endZoneOffset = offset,
                        samples = samples,
                        metadata = metadata
                    )
                )
            }
        }

        client.insertRecords(records)
    }
}
