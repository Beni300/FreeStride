package com.example.freestride.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * [waypoints], [legs], [elevations] and [settings] are written and read by `RouteCodec`.
 * [settings] is null for imported routes and those saved before version 6.
 */
@Entity(tableName = "planned_routes")
data class PlannedRouteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sportType: String,
    val waypoints: String,
    val legs: String,
    val elevations: String,
    val distanceMeters: Double,
    val elevationGainMeters: Double,
    val createdAtMillis: Long,
    val settings: String? = null
)

@Dao
interface PlannedRouteDao {
    @Query("SELECT * FROM planned_routes ORDER BY createdAtMillis DESC, id DESC")
    fun observeAll(): Flow<List<PlannedRouteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(route: PlannedRouteEntity): Long

    @Query("DELETE FROM planned_routes WHERE id = :id")
    suspend fun deleteById(id: Long)
}
