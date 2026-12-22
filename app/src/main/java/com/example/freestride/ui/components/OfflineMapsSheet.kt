package com.example.freestride.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.data.local.OfflineRegionDao
import com.example.freestride.data.local.OfflineRegionEntity
import com.example.freestride.util.OfflineMapsManager
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsSheet(
    dao: OfflineRegionDao,
    regions: List<OfflineRegionEntity>,
    centerLat: Double,
    centerLon: Double,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    var regionName by remember { mutableStateOf("Local Area") }
    val provider = "OPEN_TOPO"
    var isDownloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val delta = 0.015 // ~1.7 km radius -> ~16-48 tiles at z12-z14
    val minLat = centerLat - delta
    val maxLat = centerLat + delta
    val minLon = centerLon - delta
    val maxLon = centerLon + delta
    val estimate = remember(minLat, maxLat, minLon, maxLon) {
        OfflineMapsManager.estimateTiles(minLat, maxLat, minLon, maxLon, minZoom = 12, maxZoom = 14)
    }

    val archiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = OfflineMapsManager.importLocalArchive(context, dao, uri, "imported_map.mbtiles")
                statusText = res.fold(
                    onSuccess = { "Imported ${it.name}." },
                    onFailure = { "Import failed: ${it.localizedMessage}" }
                )
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.action_offline_maps),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Import a local .mbtiles/.zip archive, or cache a small region (≤${OfflineMapsManager.MAX_REGION_TILES} tiles, rate-limited) from OpenTopoMap. Bulk scraping of OSM main servers is disabled.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = regionName,
                onValueChange = { regionName = it },
                label = { Text("Region Name") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Surface(
                shape = RoundedCornerShape(percent = 50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Provider: OpenTopoMap (CC-BY-SA)",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }

            val currentLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0] ?: Locale.US
            val estMb = String.format(currentLocale, "%.1f MB", estimate.estimatedBytes / (1024.0 * 1024.0))
            val tileText = pluralStringResource(R.plurals.tiles_count, estimate.tileCount, estimate.tileCount)
            Text(
                text = "Estimated: $tileText (~$estMb) • z12–14",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isDownloading) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }

            statusText?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { archiveLauncher.launch(arrayOf("*/*")) },
                    enabled = !isDownloading,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = {
                        isDownloading = true
                        progress = 0f
                        scope.launch {
                            val res = OfflineMapsManager.downloadCompliantRegion(
                                context = context,
                                dao = dao,
                                name = regionName,
                                provider = provider,
                                minLat = minLat,
                                maxLat = maxLat,
                                minLon = minLon,
                                maxLon = maxLon,
                                minZoom = 12,
                                maxZoom = 14
                            ) { done, total ->
                                progress = if (total > 0) done.toFloat() / total else 0f
                            }
                            isDownloading = false
                            statusText = res.fold(
                                onSuccess = { "Cached ${it.tileCount} tiles for ${it.name}." },
                                onFailure = { "Error: ${it.localizedMessage}" }
                            )
                        }
                    },
                    enabled = !isDownloading && !estimate.exceedsPolicyCap,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Download", maxLines = 1, softWrap = false)
                }
            }

            if (regions.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(regions, key = { it.id }) { r ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(r.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    val rowLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0] ?: Locale.US
                                    val sizeMb = String.format(rowLocale, "%.2f MB", r.sizeBytes / (1024.0 * 1024.0))
                                    Text(
                                        "${r.provider} • $sizeMb",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            runCatching { File(r.archivePath).deleteRecursively() }
                                            dao.deleteRegionById(r.id)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
