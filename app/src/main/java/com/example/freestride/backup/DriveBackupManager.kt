package com.example.freestride.backup

import android.content.Context
import androidx.room.withTransaction
import com.example.freestride.auth.GoogleSignInHelper
import com.example.freestride.data.local.FreeStrideDatabase
import com.example.freestride.util.GpxExporter
import com.example.freestride.util.GpxImporter
import com.example.freestride.util.PrivacyZoneClipper
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object DriveBackupPolicy {
    fun shouldUpload(
        isConfigured: Boolean,
        hasExplicitUserConsent: Boolean,
        isOnline: Boolean
    ): Boolean = isConfigured && hasExplicitUserConsent && isOnline

    fun shouldQueueOffline(
        hasExplicitUserConsent: Boolean,
        isOnline: Boolean
    ): Boolean = hasExplicitUserConsent && !isOnline
}

object DriveBackupManager {
    const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    const val BACKUP_FILE_NAME = "freestride_backup.gpx"

    fun isConfigured(): Boolean = GoogleSignInHelper.isConfigured()

    fun buildAuthorizationRequest(): AuthorizationRequest {
        return AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_APPDATA_SCOPE)))
            .build()
    }

    /**
     * Uploads privacy-zone clipped GPX archive to Drive appDataFolder using an ephemeral in-memory
     * access token. Tokens are never persisted to disk or plaintext preferences.
     */
    suspend fun uploadBackup(
        context: Context,
        accessToken: String,
        database: FreeStrideDatabase
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val zones = database.privacyZoneDao().getAllZonesOnce()
            val activities = database.activityDao().getAllActivitiesOnce()
            val items = activities.map { act ->
                val rawPoints = database.activityDao().getTrackPoints(act.id)
                act to PrivacyZoneClipper.clipTrackPoints(rawPoints, zones)
            }
            val xml = GpxExporter.buildMultiActivityGpxXml(items)
            val existingFileId = findExistingBackupFileId(accessToken)
            val boundary = "FreeStrideBoundary${System.currentTimeMillis()}"

            val metadata = JSONObject().apply {
                put("name", BACKUP_FILE_NAME)
                if (existingFileId == null) {
                    put("parents", org.json.JSONArray().put("appDataFolder"))
                }
            }.toString()

            val body = buildString {
                append("--").append(boundary).append("\r\n")
                append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                append(metadata).append("\r\n")
                append("--").append(boundary).append("\r\n")
                append("Content-Type: application/gpx+xml\r\n\r\n")
                append(xml).append("\r\n")
                append("--").append(boundary).append("--\r\n")
            }

            val endpoint = if (existingFileId != null) {
                "https://www.googleapis.com/upload/drive/v3/files/$existingFileId?uploadType=multipart"
            } else {
                "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart"
            }
            val method = if (existingFileId != null) "PATCH" else "POST"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            }
            try {
                conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    error("Drive upload failed with HTTP $code${if (errText.isNotBlank()) ": $errText" else ""}")
                }
            } finally {
                conn.disconnect()
            }
            activities.size
        }
    }

    suspend fun restoreBackup(
        context: Context,
        accessToken: String,
        database: FreeStrideDatabase
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val fileId = findExistingBackupFileId(accessToken)
                ?: error("No FreeStride backup found in Google Drive.")
            val conn = (URL("https://www.googleapis.com/drive/v3/files/$fileId?alt=media").openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            val xml = try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    error("Drive restore failed with HTTP $code${if (errText.isNotBlank()) ": $errText" else ""}")
                }
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }

            val tempFile = java.io.File(context.cacheDir, "drive_restore_temp.gpx")
            val imported = try {
                tempFile.writeText(xml, Charsets.UTF_8)
                GpxImporter.importFromUri(context, android.net.Uri.fromFile(tempFile)).getOrThrow()
            } finally {
                tempFile.delete()
            }

            var insertedCount = 0
            database.withTransaction {
                val existingKeys = database.activityDao().getAllActivitiesOnce()
                    .mapTo(mutableSetOf()) { "${it.startTimeMillis}|${it.sportType}|${it.distanceMeters.toInt()}" }
                for (item in imported) {
                    val key = "${item.activity.startTimeMillis}|${item.activity.sportType}|${item.activity.distanceMeters.toInt()}"
                    if (existingKeys.add(key)) {
                        database.activityDao().insertActivityWithPoints(item.activity, item.points)
                        insertedCount++
                    }
                }
            }
            insertedCount
        }
    }

    fun getAuthorizationClient(context: Context) = Identity.getAuthorizationClient(context)

    private fun findExistingBackupFileId(accessToken: String): String? {
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=name='$BACKUP_FILE_NAME'&fields=files(id,name)"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        return try {
            if (conn.responseCode !in 200..299) {
                conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                null
            } else {
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val files = JSONObject(text).optJSONArray("files") ?: return null
                if (files.length() > 0) files.getJSONObject(0).optString("id").takeIf { it.isNotBlank() } else null
            }
        } finally {
            conn.disconnect()
        }
    }
}
