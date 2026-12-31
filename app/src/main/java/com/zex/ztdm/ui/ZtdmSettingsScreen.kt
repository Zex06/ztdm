package com.zex.ztdm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zex.ztdm.BuildConfig
import com.zex.ztdm.data.ThemeMode
import com.zex.ztdm.data.ZtdmSettings
import com.zex.ztdm.ui.components.ZtdmIcons
import com.zex.ztdm.util.FileActions

@Composable
fun ZtdmSettingsScreen(
    settings: ZtdmSettings,
    onUpdateSettings: ((ZtdmSettings) -> ZtdmSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showThemeDialog by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = ZtdmIcons.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            ZtdmSectionTitle("Storage")
            ZtdmSettingsRow(
                title = "Download directory",
                subtitle = settings.customDownloadDirectory ?: settings.downloadDirectoryLabel,
                onClick = { showFolderDialog = true }
            )

            ZtdmSectionDivider()
            ZtdmSectionTitle("Engine and queue")
            SliderSetting(
                title = "Max concurrent downloads",
                value = settings.maxConcurrentDownloads,
                range = 1..8,
                onValueChange = { v -> onUpdateSettings { it.copy(maxConcurrentDownloads = v) } }
            )
            SliderSetting(
                title = "Default connections per download",
                value = settings.defaultConnections,
                range = 1..16,
                onValueChange = { v -> onUpdateSettings { it.copy(defaultConnections = v) } }
            )
            ZtdmToggleRow(
                title = "Automatic retry on transient errors",
                subtitle = "Retry dropped connections and HTTP 5xx responses",
                checked = settings.autoRetryEnabled,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(autoRetryEnabled = checked) } }
            )
            if (settings.autoRetryEnabled) {
                SliderSetting(
                    title = "Maximum retry attempts",
                    value = settings.maxRetries,
                    range = 1..10,
                    onValueChange = { v -> onUpdateSettings { it.copy(maxRetries = v) } }
                )
            }
            ZtdmToggleRow(
                title = "Download on Wi-Fi only",
                subtitle = "Pause transfers when on metered mobile data",
                checked = settings.wifiOnly,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(wifiOnly = checked) } }
            )

            ZtdmSectionDivider()
            ZtdmSectionTitle("Notifications and appearance")
            ZtdmToggleRow(
                title = "Transfer notifications",
                subtitle = "Show live progress and pause controls in the shade",
                checked = settings.notificationsEnabled,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(notificationsEnabled = checked) } }
            )
            ZtdmSettingsRow(
                title = "Theme",
                subtitle = settings.themeMode.label,
                onClick = { showThemeDialog = true }
            )

            ZtdmSectionDivider()
            ZtdmSectionTitle("About")
            ZtdmSettingsRow(
                title = "ZTDM (Zex Turbo Download Manager)",
                subtitle = "Version ${BuildConfig.VERSION_NAME} · MIT License · ZEX (zex06)",
                onClick = {}
            )
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings { it.copy(themeMode = mode) }
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.themeMode == mode,
                                onClick = {
                                    onUpdateSettings { it.copy(themeMode = mode) }
                                    showThemeDialog = false
                                }
                            )
                            Text(mode.label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showFolderDialog) {
        val publicDir = remember { FileActions.publicDownloadsDirectory() }
        val options = listOf(
            "App Downloads (Android scoped, no extra permissions)" to (null to "App Downloads"),
            "Shared Download folder (${publicDir.absolutePath})" to (publicDir.absolutePath to "Shared Download")
        )
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = { Text("Download directory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { (label, pair) ->
                        val isSelected = settings.customDownloadDirectory == pair.first
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings {
                                        it.copy(
                                            customDownloadDirectory = pair.first,
                                            downloadDirectoryLabel = pair.second
                                        )
                                    }
                                    showFolderDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    onUpdateSettings {
                                        it.copy(
                                            customDownloadDirectory = pair.first,
                                            downloadDirectoryLabel = pair.second
                                        )
                                    }
                                    showFolderDialog = false
                                }
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SliderSetting(
    title: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt().coerceIn(range.first, range.last)) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0)
        )
    }
}

@Composable
private fun ZtdmSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun ZtdmSectionDivider() {
    Spacer(Modifier.height(6.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

@Composable
private fun ZtdmSettingsRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ZtdmToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
