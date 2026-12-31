package com.zex.ztdm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zex.ztdm.data.DownloadFilter
import com.zex.ztdm.data.DownloadSegment
import com.zex.ztdm.data.DownloadStatus
import com.zex.ztdm.data.DownloadTask
import com.zex.ztdm.data.FileCategory
import com.zex.ztdm.data.FormatUtils
import com.zex.ztdm.data.ZtdmSettings
import com.zex.ztdm.ui.components.ZtdmIcons
import com.zex.ztdm.ui.theme.DarkStatusWarning
import com.zex.ztdm.ui.theme.LightStatusWarning

@Composable
fun ZtdmScreen(
    uiState: ZtdmUiState,
    settings: ZtdmSettings,
    darkTheme: Boolean,
    snackbarHostState: SnackbarHostState,
    viewModel: ZtdmViewModel
) {
    var showSearch by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
    ) {
        if (uiState.showSettings) {
            ZtdmSettingsScreen(
                settings = settings,
                onUpdateSettings = viewModel::updateSettings,
                onBack = { viewModel.setShowSettings(false) }
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                floatingActionButton = {
                    FloatingActionButton(
                        onClick = { viewModel.openAddDialog() },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(ZtdmIcons.Plus, contentDescription = "Add download URL")
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // Header bar.
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp)
                                    .padding(start = 16.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "ZTDM",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (uiState.activeCount > 0) {
                                            "${uiState.activeCount} active · ${FormatUtils.formatSpeed(uiState.aggregateSpeedBytesPerSec)}"
                                        } else {
                                            "Zex Turbo Download Manager"
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (uiState.activeCount > 0) {
                                    TextButton(onClick = viewModel::pauseAll) {
                                        Text("Pause all")
                                    }
                                }
                                IconButton(onClick = {
                                    showSearch = !showSearch
                                    if (!showSearch) viewModel.setSearchQuery("")
                                }) {
                                    Icon(
                                        imageVector = if (showSearch) ZtdmIcons.Close else ZtdmIcons.Search,
                                        contentDescription = if (showSearch) "Close search" else "Search downloads",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                IconButton(onClick = { viewModel.setShowSettings(true) }) {
                                    Icon(
                                        imageVector = ZtdmIcons.Settings,
                                        contentDescription = "Settings",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }

                    // Compact real-data overview strip (only real counts from SQLite/engine).
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SummaryStat("Active", uiState.activeCount.toString())
                        SummaryStat("Queued", uiState.queuedCount.toString())
                        SummaryStat("Done", uiState.completedCount.toString())
                        SummaryStat("Failed", uiState.failedCount.toString())
                    }
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

                    if (showSearch) {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = viewModel::setSearchQuery,
                            placeholder = { Text("Filter by filename or URL") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }

                    // Status filter tabs.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DownloadFilter.entries.forEach { filter ->
                            val selected = uiState.filter == filter
                            val count = when (filter) {
                                DownloadFilter.ALL -> uiState.tasks.size
                                DownloadFilter.DOWNLOADING -> uiState.activeCount
                                DownloadFilter.QUEUED -> uiState.queuedCount
                                DownloadFilter.COMPLETED -> uiState.completedCount
                                DownloadFilter.FAILED -> uiState.failedCount
                            }
                            FilterChipPill(
                                label = "${filter.label} ($count)",
                                selected = selected,
                                onClick = { viewModel.setFilter(filter) }
                            )
                        }
                    }

                    // Secondary category strip.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FileCategory.entries.forEach { cat ->
                            val selected = uiState.categoryFilter == cat
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.background
                                    )
                                    .clickable { viewModel.setCategoryFilter(cat) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = cat.label,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }

                    val items = uiState.filteredTasks
                    if (items.isEmpty()) {
                        EmptyDownloadsState(
                            hasAnyDownloads = uiState.tasks.isNotEmpty(),
                            filterLabel = uiState.filter.label,
                            onAddClick = { viewModel.openAddDialog() }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = 92.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(items, key = { it.id }) { task ->
                                DownloadItemCard(
                                    task = task,
                                    darkTheme = darkTheme,
                                    onCardClick = { viewModel.openDetails(task.id) },
                                    onPause = { viewModel.pause(task.id) },
                                    onResume = { viewModel.resume(task.id) },
                                    onOpen = { viewModel.openFile(task) },
                                    onShare = { viewModel.shareFile(task) },
                                    onDelete = { deleteFile -> viewModel.delete(task.id, deleteFile) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    uiState.addDraft?.let { draft ->
        AddDownloadDialog(
            draft = draft,
            outputFolderLabel = viewModel.currentOutputDirectoryLabel(),
            onUpdate = viewModel::updateAddDraft,
            onProbe = viewModel::probeDraftUrl,
            onStart = { viewModel.startDraftDownload(startImmediately = true) },
            onQueueOnly = { viewModel.startDraftDownload(startImmediately = false) },
            onDismiss = viewModel::dismissAddDialog
        )
    }

    uiState.selectedDetailTask?.let { task ->
        DownloadDetailsDialog(
            task = task,
            onPause = { viewModel.pause(task.id) },
            onResume = { viewModel.resume(task.id) },
            onOpen = { viewModel.openFile(task) },
            onShare = { viewModel.shareFile(task) },
            onDelete = { deleteFile -> viewModel.delete(task.id, deleteFile) },
            onDismiss = viewModel::closeDetails
        )
    }
}

@Composable
private fun SummaryStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surface
            )
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun DownloadItemCard(
    task: DownloadTask,
    darkTheme: Boolean,
    onCardClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: (Boolean) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    val statusColor = when (task.status) {
        DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.MERGING ->
            MaterialTheme.colorScheme.primary
        DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.primary
        DownloadStatus.PAUSED, DownloadStatus.QUEUED ->
            if (darkTheme) DarkStatusWarning else LightStatusWarning
        DownloadStatus.FAILED, DownloadStatus.CANCELED ->
            MaterialTheme.colorScheme.error
    }

    val extBadge = task.extension.ifBlank { "FILE" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onCardClick)
            .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = extBadge.take(4),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.filename,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                val sizeLine = if (task.totalBytes > 0) {
                    "${FormatUtils.formatBytes(task.downloadedBytes)} / ${FormatUtils.formatBytes(task.totalBytes)}"
                } else {
                    FormatUtils.formatBytes(task.downloadedBytes)
                }
                Text(
                    text = "$sizeLine · ${task.category.label}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Primary contextual action button (48dp touch target).
            when (task.status) {
                DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.QUEUED -> {
                    IconButton(onClick = onPause) {
                        Icon(
                            imageVector = ZtdmIcons.Pause,
                            contentDescription = "Pause ${task.filename}",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                DownloadStatus.PAUSED -> {
                    IconButton(onClick = onResume) {
                        Icon(
                            imageVector = ZtdmIcons.Play,
                            contentDescription = "Resume ${task.filename}",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                    IconButton(onClick = onResume) {
                        Icon(
                            imageVector = ZtdmIcons.Retry,
                            contentDescription = "Retry ${task.filename}",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                DownloadStatus.COMPLETED -> {
                    IconButton(onClick = onOpen) {
                        Icon(
                            imageVector = ZtdmIcons.OpenFile,
                            contentDescription = "Open ${task.filename}",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                DownloadStatus.MERGING -> {}
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = ZtdmIcons.MoreVert,
                        contentDescription = "More actions for ${task.filename}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Details") },
                        onClick = { menuOpen = false; onCardClick() }
                    )
                    if (task.status == DownloadStatus.COMPLETED) {
                        DropdownMenuItem(
                            text = { Text("Open file") },
                            onClick = { menuOpen = false; onOpen() }
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            onClick = { menuOpen = false; onShare() }
                        )
                    } else if (task.status in setOf(DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED, DownloadStatus.PROBING)) {
                        DropdownMenuItem(
                            text = { Text("Pause") },
                            onClick = { menuOpen = false; onPause() }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(if (task.status == DownloadStatus.FAILED) "Retry" else "Resume") },
                            onClick = { menuOpen = false; onResume() }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Remove from list") },
                        onClick = { menuOpen = false; onDelete(false) }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete file", color = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete(true) }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Identity motif: segmented linear progress bar reflecting real HTTP byte ranges.
        SegmentedProgressBar(
            progress = task.progressFraction,
            segments = task.segments,
            activeColor = statusColor,
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp)
        )

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val statusLine = when (task.status) {
                DownloadStatus.DOWNLOADING -> {
                    val conn = if (task.activeConnections > 1) " · ${task.activeConnections} conn" else ""
                    "${task.status.label} · ${(task.progressFraction * 100).toInt()}%$conn"
                }
                DownloadStatus.FAILED -> task.errorMessage?.take(48) ?: task.status.label
                DownloadStatus.COMPLETED -> "Completed"
                else -> task.status.label
            }
            Text(
                text = statusLine,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (task.status == DownloadStatus.DOWNLOADING) {
                Text(
                    text = "${FormatUtils.formatSpeed(task.speedBytesPerSec)} · ${FormatUtils.formatEta(task.etaSeconds)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            } else if (task.totalBytes > 0 && task.status != DownloadStatus.COMPLETED) {
                Text(
                    text = "${(task.progressFraction * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SegmentedProgressBar(
    progress: Float,
    segments: List<DownloadSegment>,
    activeColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    if (segments.size > 1) {
        Row(
            modifier = modifier.height(6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            segments.forEach { seg ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(seg.progressFraction)
                            .height(6.dp)
                            .background(activeColor)
                    )
                }
            }
        }
    } else {
        Box(
            modifier = modifier
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(6.dp)
                    .background(activeColor)
            )
        }
    }
}

@Composable
private fun EmptyDownloadsState(
    hasAnyDownloads: Boolean,
    filterLabel: String,
    onAddClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = ZtdmIcons.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (!hasAnyDownloads) "No downloads yet" else "Nothing in $filterLabel",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (!hasAnyDownloads) {
                    "Add a direct HTTP or HTTPS link with the + button, or send a download from 7 Browser."
                } else {
                    "Switch filters above or clear your search query to see other transfers."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (!hasAnyDownloads) {
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onAddClick) {
                    Text("Add download URL")
                }
            }
        }
    }
}
