package com.zex.ztdm.data

enum class DownloadStatus(val label: String) {
    QUEUED("Queued"),
    PROBING("Checking server"),
    DOWNLOADING("Downloading"),
    MERGING("Merging"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELED("Canceled")
}

enum class DownloadFilter(val label: String) {
    ALL("All"),
    DOWNLOADING("Downloading"),
    QUEUED("Queued"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

enum class DownloadPriority(val value: Int, val label: String) {
    HIGH(3, "High"),
    NORMAL(2, "Normal"),
    LOW(1, "Low");

    companion object {
        fun fromValue(value: Int): DownloadPriority =
            entries.firstOrNull { it.value == value } ?: NORMAL
    }
}

enum class FileCategory(val label: String) {
    ALL("All types"),
    DOCUMENTS("Documents"),
    COMPRESSED("Archives"),
    VIDEO("Video"),
    AUDIO("Audio"),
    PROGRAMS("Apps"),
    IMAGES("Images"),
    OTHER("Other")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark")
}

data class DownloadSegment(
    val id: Long = 0,
    val downloadId: Long,
    val segmentIndex: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long = 0,
    val completed: Boolean = false
) {
    val totalBytes: Long
        get() = if (endByte >= startByte && endByte >= 0) (endByte - startByte + 1) else -1L

    val progressFraction: Float
        get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class DownloadTask(
    val id: Long = 0,
    val url: String,
    val finalUrl: String = url,
    val filename: String,
    val directoryPath: String,
    val mimeType: String = "application/octet-stream",
    val category: FileCategory = FileCategory.OTHER,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val priority: DownloadPriority = DownloadPriority.NORMAL,
    val supportsRange: Boolean = false,
    val requestedConnections: Int = 4,
    val activeConnections: Int = 0,
    val eTag: String? = null,
    val lastModified: String? = null,
    val referer: String? = null,
    val userAgent: String? = null,
    val sourceApp: String? = null,
    val expectedSha256: String? = null,
    val actualSha256: String? = null,
    val retryCount: Int = 0,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val segments: List<DownloadSegment> = emptyList()
) {
    val extension: String
        get() = filename.substringAfterLast('.', missingDelimiterValue = "").uppercase().take(8)

    val progressFraction: Float
        get() = when {
            status == DownloadStatus.COMPLETED -> 1f
            totalBytes > 0 -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val remainingBytes: Long
        get() = if (totalBytes > 0) (totalBytes - downloadedBytes).coerceAtLeast(0L) else -1L
}

data class ZtdmSettings(
    val defaultConnections: Int = 4,
    val maxConcurrentDownloads: Int = 3,
    val autoRetryEnabled: Boolean = true,
    val maxRetries: Int = 3,
    val notificationsEnabled: Boolean = true,
    val wifiOnly: Boolean = false,
    val downloadDirectoryLabel: String = "App Downloads",
    val customDownloadDirectory: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
)

data class ProbeResult(
    val finalUrl: String,
    val totalBytes: Long,
    val supportsRange: Boolean,
    val mimeType: String,
    val suggestedFilename: String?,
    val eTag: String?,
    val lastModified: String?,
    val statusCode: Int,
    val requiresAuth: Boolean = false
)
