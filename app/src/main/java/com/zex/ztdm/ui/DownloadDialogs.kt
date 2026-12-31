package com.zex.ztdm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zex.ztdm.data.DownloadPriority
import com.zex.ztdm.data.DownloadStatus
import com.zex.ztdm.data.DownloadTask
import com.zex.ztdm.data.FormatUtils
import java.io.File

@Composable
fun AddDownloadDialog(
    draft: AddDownloadDraft,
    outputFolderLabel: String,
    onUpdate: ((AddDownloadDraft) -> AddDownloadDraft) -> Unit,
    onProbe: () -> Unit,
    onStart: () -> Unit,
    onQueueOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    var showAdvanced by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New download") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = draft.url,
                    onValueChange = { url -> onUpdate { it.copy(url = url, probeError = null) } },
                    label = { Text("Download URL") },
                    placeholder = { Text("https://example.com/file.zip") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Folder: $outputFolderLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onProbe, enabled = !draft.isProbing && draft.url.isNotBlank()) {
                        if (draft.isProbing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Checking")
                        } else {
                            Text("Check server")
                        }
                    }
                }

                if (draft.probeResult != null) {
                    val p = draft.probeResult
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Size: ${FormatUtils.formatBytes(p.totalBytes)} · HTTP ${p.statusCode}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (p.supportsRange) {
                                    "Server supports resume and multi-connection downloads."
                                } else {
                                    "Single-connection download (range requests unavailable)."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                draft.duplicateTask?.let { dup ->
                    Text(
                        text = "This URL is already in your list as \"${dup.filename}\" (${dup.status.label}). Downloading again will save a numbered copy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                draft.probeError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                OutlinedTextField(
                    value = draft.filename,
                    onValueChange = { name -> onUpdate { it.copy(filename = name) } },
                    label = { Text("Filename (optional)") },
                    placeholder = { Text("Detected automatically") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Connections",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${draft.connections}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = draft.connections.toFloat(),
                        onValueChange = { v -> onUpdate { it.copy(connections = v.toInt().coerceIn(1, 16)) } },
                        valueRange = 1f..16f,
                        steps = 14
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DownloadPriority.entries.forEach { prio ->
                        val selected = draft.priority == prio
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { onUpdate { it.copy(priority = prio) } },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = prio.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                TextButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Text(if (showAdvanced) "Hide checksum option" else "Add SHA-256 verification")
                }

                if (showAdvanced) {
                    OutlinedTextField(
                        value = draft.expectedSha256,
                        onValueChange = { sha -> onUpdate { it.copy(expectedSha256 = sha) } },
                        label = { Text("Expected SHA-256 (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!draft.sourceApp.isNullOrBlank()) {
                    Text(
                        text = "Requested by ${draft.sourceApp}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onStart,
                enabled = FormatUtils.isValidHttpUrl(draft.url)
            ) {
                Text("Download now")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onQueueOnly,
                    enabled = FormatUtils.isValidHttpUrl(draft.url)
                ) {
                    Text("Queue later")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun DownloadDetailsDialog(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = task.filename,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailLine("Status", task.status.label)
                DetailLine("Category", task.category.label)
                DetailLine("Size", FormatUtils.formatBytes(task.totalBytes))
                DetailLine("Downloaded", FormatUtils.formatBytes(task.downloadedBytes))
                if (task.remainingBytes >= 0 && task.status != DownloadStatus.COMPLETED) {
                    DetailLine("Remaining", FormatUtils.formatBytes(task.remainingBytes))
                }
                if (task.status == DownloadStatus.DOWNLOADING) {
                    DetailLine("Speed", FormatUtils.formatSpeed(task.speedBytesPerSec))
                    DetailLine("ETA", FormatUtils.formatEta(task.etaSeconds))
                }
                DetailLine(
                    "Transfer mode",
                    if (task.supportsRange && task.segments.size > 1) {
                        "Multi-connection (${task.segments.size} segments)"
                    } else {
                        "Single connection"
                    }
                )
                DetailLine("Priority", task.priority.label)
                DetailLine("MIME type", task.mimeType)
                DetailLine("Location", File(task.directoryPath, task.filename).absolutePath)
                DetailLine("URL", task.url)
                task.errorMessage?.let { err ->
                    DetailLine("Error", err, isError = true)
                }
                task.actualSha256?.let { sha ->
                    DetailLine("SHA-256", sha)
                }

                if (task.segments.size > 1) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Segment progress",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    task.segments.forEach { seg ->
                        val pct = (seg.progressFraction * 100).toInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "#${seg.segmentIndex + 1}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(24.dp)
                            )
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
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(36.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (task.status == DownloadStatus.COMPLETED) {
                        Button(onClick = onOpen, modifier = Modifier.weight(1f)) {
                            Text("Open")
                        }
                        OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                            Text("Share")
                        }
                    } else if (task.status in setOf(DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.QUEUED)) {
                        OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                            Text("Pause")
                        }
                    } else {
                        Button(onClick = onResume, modifier = Modifier.weight(1f)) {
                            Text(if (task.status == DownloadStatus.FAILED) "Retry" else "Resume")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { confirmDelete = true }) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove download") },
            text = { Text("Remove \"${task.filename}\" from the list only, or delete the file from storage as well?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete(true)
                    }
                ) {
                    Text("Delete file", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            confirmDelete = false
                            onDelete(false)
                        }
                    ) {
                        Text("List only")
                    }
                    TextButton(onClick = { confirmDelete = false }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String, isError: Boolean = false) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (isError) FontWeight.Medium else FontWeight.Normal,
                fontFeatureSettings = "tnum"
            ),
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
