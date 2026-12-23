package com.example.freestride

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.freestride.backup.loadBackupItems
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.FreeStrideDatabase
import com.example.freestride.data.local.PrivacyZoneEntity
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.util.GpxExporter
import com.example.freestride.util.GpxImporter
import com.example.freestride.util.ImportedActivity
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.PrivacyZoneClipper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Uses an in-memory database only; the app's own data is never touched. */
@RunWith(AndroidJUnit4::class)
class BackupRestoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder(context, FreeStrideDatabase::class.java).build()
    private val dao = database.activityDao()
    private val start = 1_766_000_000_123L

    @After
    fun close() = database.close()

    private fun track(longitude: Double) = List(20) { i ->
        TrackPointEntity(
            activityId = 0L, latitude = 48.85661234567 + i * 0.001, longitude = longitude, altitude = 35.0,
            timestampMillis = start + 1_500L + i * 30_000L, speedMps = 3f, accuracyMeters = 5f
        )
    }

    private suspend fun save(points: List<TrackPointEntity>) = dao.insertActivityWithPoints(
        ActivityEntity(
            title = "Run", sportType = "RUN", startTimeMillis = start, durationMillis = 600_000L, distanceMeters = 2_150.0,
            elevationGainMeters = 0.0, avgPaceSecondsPerKm = 0.0,
            encodedPolyline = PolylineEncoder.encode(points.map { it.latitude to it.longitude })
        ),
        points
    )

    private suspend fun exportAndRead(zones: List<PrivacyZoneEntity>): List<ImportedActivity> =
        writeAndRead(dao.getAllActivitiesOnce().map { PrivacyZoneClipper.clipForExport(it, dao.getTrackPoints(it.id), zones) })

    private fun writeAndRead(items: List<Pair<ActivityEntity, List<TrackPointEntity>>>): List<ImportedActivity> {
        val file = File.createTempFile("backup", ".gpx", context.cacheDir)
        try {
            file.writeText(GpxExporter.buildMultiActivityGpxXml(items))
            return GpxImporter.importFromUri(context, Uri.fromFile(file)).getOrThrow()
        } finally {
            file.delete()
        }
    }

    @Test
    fun restoringABackupTwiceAddsNothingEvenWhenItsStartWasClipped() = runBlocking {
        save(track(longitude = 2.3522))
        val home = PrivacyZoneEntity(id = 1L, name = "Home", latitude = 48.8566, longitude = 2.3522, radiusMeters = 250.0)
        for (zones in listOf(emptyList(), listOf(home))) {
            val backup = exportAndRead(zones)
            assertEquals(if (zones.isEmpty()) 20 else 17, backup.single().points.size)
            assertEquals(0, dao.insertNewActivities(backup))
        }

        val backup = exportAndRead(emptyList())
        dao.deleteActivityById(dao.getAllActivitiesOnce().single().id)
        assertEquals("a deleted workout comes back once", 1, dao.insertNewActivities(backup + backup))
        assertEquals(20, dao.getTrackPoints(dao.getAllActivitiesOnce().single().id).size)
    }

    @Test
    fun aBackupRestoresTheFullRouteOfAWorkoutInsideAPrivacyZone() = runBlocking {
        database.privacyZoneDao().insertZone(
            PrivacyZoneEntity(name = "Home", latitude = 48.8566, longitude = 2.3522, radiusMeters = 50_000.0)
        )
        val id = save(track(longitude = 2.3522))
        val backup = writeAndRead(loadBackupItems(database))
        dao.deleteActivityById(id)
        assertEquals(1, dao.insertNewActivities(backup))
        assertEquals(20, dao.getTrackPoints(dao.getAllActivitiesOnce().single().id).size)
    }

    @Test
    fun anotherRunnerWhoStartedInTheSameMomentIsNotADuplicate() = runBlocking {
        save(track(longitude = 2.3522))
        val friend = exportAndRead(emptyList()).map { item -> item.copy(points = item.points.map { it.copy(longitude = 2.3523) }) }
        assertEquals(1, dao.insertNewActivities(friend))
    }

    @Test
    fun aFailedImportAddsNothing() = runBlocking {
        save(track(longitude = 2.3522))
        val good = exportAndRead(emptyList()).single()
        dao.deleteActivityById(dao.getAllActivitiesOnce().single().id)
        val broken = good.copy(points = emptyList())
        assertTrue(runCatching { dao.insertNewActivities(listOf(good, broken)) }.isFailure)
        assertEquals(0, dao.getAllActivitiesOnce().size)
    }
}
