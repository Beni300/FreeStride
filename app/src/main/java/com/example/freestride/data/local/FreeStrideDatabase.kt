package com.example.freestride.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ActivityEntity::class,
        TrackPointEntity::class,
        GearEntity::class,
        PrivacyZoneEntity::class,
        OfflineRegionEntity::class,
        PlannedRouteEntity::class
    ],
    version = 6,
    exportSchema = true
)
abstract class FreeStrideDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    abstract fun gearDao(): GearDao
    abstract fun privacyZoneDao(): PrivacyZoneDao
    abstract fun offlineRegionDao(): OfflineRegionDao
    abstract fun plannedRouteDao(): PlannedRouteDao

    companion object {
        @Volatile
        private var INSTANCE: FreeStrideDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE activities ADD COLUMN movingDurationMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE activities ADD COLUMN elevationLossMeters REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE activities ADD COLUMN minElevationMeters REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE activities ADD COLUMN maxElevationMeters REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE activities ADD COLUMN maxSpeedMps REAL NOT NULL DEFAULT 0.0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE activities ADD COLUMN runsCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE activities ADD COLUMN downhillDistanceMeters REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE activities ADD COLUMN downhillDurationMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE activities ADD COLUMN verticalDropMeters REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE activities ADD COLUMN maxDownhillSpeedMps REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE activities ADD COLUMN gearId INTEGER")
                db.execSQL("ALTER TABLE activities ADD COLUMN pisteSummary TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE track_points ADD COLUMN isLiftSegment INTEGER NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS gear (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        gearType TEXT NOT NULL,
                        distanceMeters REAL NOT NULL,
                        verticalMeters REAL NOT NULL,
                        thresholdMeters REAL NOT NULL,
                        isActive INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS privacy_zones (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        latitude REAL NOT NULL,
                        longitude REAL NOT NULL,
                        radiusMeters REAL NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS offline_regions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        provider TEXT NOT NULL,
                        minLat REAL NOT NULL,
                        maxLat REAL NOT NULL,
                        minLon REAL NOT NULL,
                        maxLon REAL NOT NULL,
                        minZoom INTEGER NOT NULL,
                        maxZoom INTEGER NOT NULL,
                        tileCount INTEGER NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        archivePath TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_activities_startTimeMillis ON activities (startTimeMillis)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS planned_routes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        sportType TEXT NOT NULL,
                        waypoints TEXT NOT NULL,
                        legs TEXT NOT NULL,
                        elevations TEXT NOT NULL,
                        distanceMeters REAL NOT NULL,
                        elevationGainMeters REAL NOT NULL,
                        createdAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE planned_routes ADD COLUMN settings TEXT")
            }
        }

        fun getInstance(context: Context): FreeStrideDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FreeStrideDatabase::class.java,
                    "freestride.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
