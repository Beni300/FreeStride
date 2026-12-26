package com.example.freestride

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.freestride.data.local.FreeStrideDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Version 6 adds the settings of a planned route. Routes from before must survive. */
@RunWith(AndroidJUnit4::class)
class RouteSettingsMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "migration-test.db"

    private fun open() = Room.databaseBuilder(context, FreeStrideDatabase::class.java, name)
        .addMigrations(FreeStrideDatabase.MIGRATION_4_5, FreeStrideDatabase.MIGRATION_5_6).build()

    @After
    fun clean() {
        context.deleteDatabase(name)
    }

    @Test
    fun routesSavedBeforeSettingsExistedAreKept() = runBlocking {
        open().apply { openHelper.writableDatabase }.close()
        // Back to version 4, before the table existed; version 5 then creates it exactly as it did for users
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("DROP TABLE planned_routes")
            db.version = 4
        }
        Room.databaseBuilder(context, FreeStrideDatabase::class.java, name)
            .addMigrations(
                FreeStrideDatabase.MIGRATION_4_5,
                object : Migration(5, 6) {
                    override fun migrate(db: SupportSQLiteDatabase) {
                        db.execSQL("INSERT INTO planned_routes VALUES (7, 'Old', 'HIKE', 'w', 'Sl', '1.0,2.0', 1200.0, 30.0, 5)")
                        FreeStrideDatabase.MIGRATION_5_6.migrate(db)
                    }
                }
            )
            .build().apply { openHelper.writableDatabase }.close()
        val database = open()
        val route = database.plannedRouteDao().observeAll().first().single()
        database.close()
        assertEquals("Old", route.name)
        assertEquals(30.0, route.elevationGainMeters, 0.0)
        assertNull(route.settings)
    }
}
