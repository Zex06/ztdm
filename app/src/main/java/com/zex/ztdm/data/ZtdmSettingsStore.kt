package com.zex.ztdm.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ZtdmSettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<ZtdmSettings> = _settings.asStateFlow()

    private fun read(): ZtdmSettings {
        val theme = prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM
        return ZtdmSettings(
            defaultConnections = prefs.getInt(KEY_CONNECTIONS, 4).coerceIn(1, 16),
            maxConcurrentDownloads = prefs.getInt(KEY_MAX_CONCURRENT, 3).coerceIn(1, 8),
            autoRetryEnabled = prefs.getBoolean(KEY_AUTO_RETRY, true),
            maxRetries = prefs.getInt(KEY_MAX_RETRIES, 3).coerceIn(1, 10),
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS, true),
            wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, false),
            downloadDirectoryLabel = prefs.getString(KEY_DIR_LABEL, "App Downloads") ?: "App Downloads",
            customDownloadDirectory = prefs.getString(KEY_DIR_PATH, null),
            themeMode = theme
        )
    }

    fun update(transform: (ZtdmSettings) -> ZtdmSettings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putInt(KEY_CONNECTIONS, next.defaultConnections.coerceIn(1, 16))
            .putInt(KEY_MAX_CONCURRENT, next.maxConcurrentDownloads.coerceIn(1, 8))
            .putBoolean(KEY_AUTO_RETRY, next.autoRetryEnabled)
            .putInt(KEY_MAX_RETRIES, next.maxRetries.coerceIn(1, 10))
            .putBoolean(KEY_NOTIFICATIONS, next.notificationsEnabled)
            .putBoolean(KEY_WIFI_ONLY, next.wifiOnly)
            .putString(KEY_DIR_LABEL, next.downloadDirectoryLabel)
            .putString(KEY_DIR_PATH, next.customDownloadDirectory)
            .putString(KEY_THEME, next.themeMode.name)
            .apply()
        _settings.value = next
    }

    companion object {
        private const val PREFS_NAME = "ztdm_settings"
        private const val KEY_CONNECTIONS = "default_connections"
        private const val KEY_MAX_CONCURRENT = "max_concurrent"
        private const val KEY_AUTO_RETRY = "auto_retry"
        private const val KEY_MAX_RETRIES = "max_retries"
        private const val KEY_NOTIFICATIONS = "notifications"
        private const val KEY_WIFI_ONLY = "wifi_only"
        private const val KEY_DIR_LABEL = "dir_label"
        private const val KEY_DIR_PATH = "dir_path"
        private const val KEY_THEME = "theme_mode"
    }
}
