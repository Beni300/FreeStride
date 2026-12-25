package com.example.freestride.ui.planner

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.freestride.R
import com.example.freestride.data.local.PlannedRouteEntity
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.components.RoutePreviewThumbnail
import com.example.freestride.ui.components.localizedName
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.GpxExporter
import com.example.freestride.util.RouteCodec
import com.example.freestride.util.RoutePlanning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedRoutesSheet(
    routes: List<PlannedRouteEntity>,
    useMiles: Boolean,
    viewModel: RoutePlannerViewModel,
    onDismiss: () -> Unit,
    onFollowed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var exportingId by rememberSaveable { mutableStateOf<Long?>(null) } // outlives the file picker
    var deleting by remember { mutableStateOf<PlannedRouteEntity?>(null) }
    val importedName = stringResource(R.string.action_import_gpx)

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importGpx(context, uri, fallbackName = importedName, onImported = onDismiss)
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        val id = exportingId
        exportingId = null
        if (uri != null && id != null) {
            scope.launch {
                // [routes] is still empty if Android restarted the app behind the file picker
                val route = viewModel.savedRoutes.first { it.isNotEmpty() }.firstOrNull { it.id == id } ?: return@launch
                val xml = viewModel.buildGpx(route)
                withContext(Dispatchers.IO) { GpxExporter.exportToUri(context, uri, xml) }
                    .onFailure { Toast.makeText(context, it.localizedMessage, Toast.LENGTH_LONG).show() }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 8.dp,
                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.label_saved_routes),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        // Many file apps do not know the GPX type, so the last entry lets any file through
                        onClick = { importLauncher.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*")) },
                        shape = CircleShape
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_import_gpx), maxLines = 1)
                    }
                }
            }
            if (routes.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.routes_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
            }
            items(routes, key = { it.id }) { route ->
                SavedRouteCard(
                    route = route,
                    useMiles = useMiles,
                    onOpen = {
                        viewModel.open(route)
                        onDismiss()
                    },
                    onFollow = {
                        viewModel.follow(RoutePlanning.joinLegs(RouteCodec.decodeLegs(route.legs)), SportType.fromString(route.sportType))
                        onFollowed()
                    },
                    onShare = { scope.launch { shareGpx(context, route.name, viewModel.buildGpx(route)) } },
                    onExport = {
                        exportingId = route.id
                        exportLauncher.launch("${FormatUtils.safeFileName(route.name)}.gpx")
                    },
                    onDelete = { deleting = route }
                )
            }
        }
    }

    deleting?.let { route ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.action_delete)) },
            text = { Text(route.name) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(route)
                        deleting = null
                    }
                ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun SavedRouteCard(
    route: PlannedRouteEntity,
    useMiles: Boolean,
    onOpen: () -> Unit,
    onFollow: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val polyline = remember(route.legs) { RouteCodec.encodePoints(RoutePlanning.joinLegs(RouteCodec.decodeLegs(route.legs))) }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.clickable(onClick = onOpen).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RoutePreviewThumbnail(
                    encodedPolyline = polyline,
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        route.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            SportType.fromString(route.sportType).localizedName(),
                            FormatUtils.formatDistance(route.distanceMeters, useMiles),
                            if (route.elevations.isEmpty()) null else "+${FormatUtils.formatElevation(route.elevationGainMeters, useMiles)}"
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                }
                IconButton(onClick = onExport) {
                    Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.action_export_gpx))
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
                }
                IconButton(onClick = onFollow) {
                    Icon(
                        Icons.Rounded.Navigation,
                        contentDescription = stringResource(R.string.action_follow_route),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

private suspend fun shareGpx(context: Context, name: String, xml: String) {
    val uri = withContext(Dispatchers.IO) {
        val file = File(File(context.cacheDir, "gpx").apply { mkdirs() }, "${FormatUtils.safeFileName(name)}.gpx")
        file.writeText(xml, Charsets.UTF_8)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/gpx+xml"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, name))
}
