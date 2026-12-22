package com.example.freestride.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ActivityDao {

    @Query("SELECT * FROM activities ORDER BY startTimeMillis DESC")
    fun observeAllActivities(): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activities WHERE id = :id LIMIT 1")
    fun observeActivityById(id: Long): Flow<ActivityEntity?>

    @Query("SELECT * FROM activities WHERE id = :id LIMIT 1")
    suspend fun getActivityById(id: Long): ActivityEntity?

    @Query("SELECT * FROM activities ORDER BY startTimeMillis DESC")
    suspend fun getAllActivitiesOnce(): List<ActivityEntity>

    @Query("SELECT * FROM track_points WHERE activityId = :activityId ORDER BY timestampMillis ASC, id ASC")
    fun observeTrackPoints(activityId: Long): Flow<List<TrackPointEntity>>

    @Query("SELECT * FROM track_points WHERE activityId = :activityId ORDER BY timestampMillis ASC, id ASC")
    suspend fun getTrackPoints(activityId: Long): List<TrackPointEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivity(activity: ActivityEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackPoints(points: List<TrackPointEntity>)

    @Transaction
    suspend fun insertActivityWithPoints(
        activity: ActivityEntity,
        points: List<TrackPointEntity>
    ): Long {
        val activityId = insertActivity(activity)
        if (points.isNotEmpty()) {
            insertTrackPoints(points.map { it.copy(activityId = activityId) })
        }
        return activityId
    }

    @Update
    suspend fun updateActivity(activity: ActivityEntity)

    @Query("UPDATE activities SET gearId = :gearId WHERE id = :id")
    suspend fun updateGearId(id: Long, gearId: Long?)

    @Query("UPDATE activities SET pisteSummary = :summary WHERE id = :id")
    suspend fun updatePisteSummary(id: Long, summary: String?)

    @Query("DELETE FROM activities WHERE id = :id")
    suspend fun deleteActivityById(id: Long)
}
