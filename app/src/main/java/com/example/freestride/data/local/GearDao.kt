package com.example.freestride.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GearDao {
    @Query("SELECT * FROM gear ORDER BY isActive DESC, name ASC")
    fun observeAllGear(): Flow<List<GearEntity>>

    @Query("SELECT * FROM gear WHERE isActive = 1 ORDER BY name ASC")
    fun observeActiveGear(): Flow<List<GearEntity>>

    @Query("SELECT * FROM gear WHERE id = :id LIMIT 1")
    suspend fun getGearById(id: Long): GearEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGear(gear: GearEntity): Long

    @Update
    suspend fun updateGear(gear: GearEntity)

    @Query("UPDATE gear SET distanceMeters = distanceMeters + :addDistance, verticalMeters = verticalMeters + :addVertical WHERE id = :id")
    suspend fun addMileage(id: Long, addDistance: Double, addVertical: Double)

    @Query("DELETE FROM gear WHERE id = :id")
    suspend fun deleteGearById(id: Long)
}
