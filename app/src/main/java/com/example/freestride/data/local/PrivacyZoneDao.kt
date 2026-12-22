package com.example.freestride.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PrivacyZoneDao {
    @Query("SELECT * FROM privacy_zones ORDER BY name ASC")
    fun observeAllZones(): Flow<List<PrivacyZoneEntity>>

    @Query("SELECT * FROM privacy_zones ORDER BY name ASC")
    suspend fun getAllZonesOnce(): List<PrivacyZoneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertZone(zone: PrivacyZoneEntity): Long

    @Query("DELETE FROM privacy_zones WHERE id = :id")
    suspend fun deleteZoneById(id: Long)
}
