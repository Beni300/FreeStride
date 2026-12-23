package com.example.freestride.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.freestride.data.local.FreeStrideDatabase
import com.example.freestride.util.GpxExporter
import com.example.freestride.util.PrivacyZoneClipper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

object LocalBackupManager {

    suspend fun exportBackupToTree(
        context: Context,
        treeUri: Uri,
        database: FreeStrideDatabase
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val folder = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Selected backup folder is no longer accessible.")
            val zones = database.privacyZoneDao().getAllZonesOnce()
            val activities = database.activityDao().getAllActivitiesOnce()
            val items = activities.map { act ->
                val rawPoints = database.activityDao().getTrackPoints(act.id)
                PrivacyZoneClipper.clipForExport(act, rawPoints, zones)
            }
            val xml = GpxExporter.buildMultiActivityGpxXml(items)
            val fileName = "freestride_backup_${LocalDate.now()}.gpx"
            folder.findFile(fileName)?.delete()
            val target = folder.createFile("application/gpx+xml", fileName)
                ?: error("Could not create backup file in selected folder.")
            val out = context.contentResolver.openOutputStream(target.uri)
                ?: error("Could not write to backup file.")
            out.bufferedWriter(Charsets.UTF_8).use { it.write(xml) }
            GpxExporter.countWithRoute(items)
        }
    }
}
