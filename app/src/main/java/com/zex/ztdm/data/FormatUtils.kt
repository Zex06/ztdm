package com.zex.ztdm.data

import java.io.File
import java.io.FileInputStream
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

object FormatUtils {

    fun isValidHttpUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            val uri = URI(raw.trim())
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun extractFirstHttpUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = Regex("https?://[^\\s<>\"']+").find(text) ?: return null
        val candidate = match.value.trimEnd('.', ',', ';', ')')
        return candidate.takeIf { isValidHttpUrl(it) }
    }

    fun extractFilenameFromContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        // RFC 5987 filename*=UTF-8''... takes precedence over quoted filename=.
        val extMatch = Regex("filename\\*\\s*=\\s*[^']*'[^']*'([^;\\r\\n]+)", RegexOption.IGNORE_CASE)
            .find(header)
        if (extMatch != null) {
            val decoded = runCatching {
                URLDecoder.decode(extMatch.groupValues[1].trim().trim('"'), StandardCharsets.UTF_8.name())
            }.getOrNull()
            if (!decoded.isNullOrBlank()) return sanitizeFilename(decoded)
        }
        val quoted = Regex("filename\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(header)
        if (quoted != null) return sanitizeFilename(quoted.groupValues[1])

        val bare = Regex("filename\\s*=\\s*([^;\\r\\n]+)", RegexOption.IGNORE_CASE).find(header)
        if (bare != null) return sanitizeFilename(bare.groupValues[1].trim())
        return null
    }

    fun extractFilenameFromUrl(url: String, contentDisposition: String? = null, mimeType: String? = null): String {
        extractFilenameFromContentDisposition(contentDisposition)?.let { return it }
        val fromPath = runCatching {
            val path = URI(url).path.orEmpty()
            val last = path.substringAfterLast('/')
            if (last.isNotBlank()) URLDecoder.decode(last, StandardCharsets.UTF_8.name()) else ""
        }.getOrDefault("")
        if (fromPath.isNotBlank()) return sanitizeFilename(fromPath)

        val ext = guessExtensionFromMime(mimeType)
        return sanitizeFilename("download_${System.currentTimeMillis()}$ext")
    }

    fun sanitizeFilename(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
            .trim('.')
        return base.ifBlank { "download_${System.currentTimeMillis()}" }.take(140)
    }

    fun deduplicateFilename(directory: File, desired: String): String {
        val clean = sanitizeFilename(desired)
        if (!File(directory, clean).exists()) return clean
        val dot = clean.lastIndexOf('.')
        val stem = if (dot > 0) clean.substring(0, dot) else clean
        val ext = if (dot > 0) clean.substring(dot) else ""
        var counter = 1
        while (counter < 10_000) {
            val candidate = "$stem ($counter)$ext"
            if (!File(directory, candidate).exists()) return candidate
            counter++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    fun detectCategory(filename: String, mimeType: String? = null): FileCategory {
        val ext = filename.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        return when {
            ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "epub") ||
                mime.startsWith("text/") || mime == "application/pdf" -> FileCategory.DOCUMENTS
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso") ||
                mime.contains("zip") || mime.contains("compressed") || mime.contains("tar") -> FileCategory.COMPRESSED
            ext in setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "wmv", "3gp") ||
                mime.startsWith("video/") -> FileCategory.VIDEO
            ext in setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus") ||
                mime.startsWith("audio/") -> FileCategory.AUDIO
            ext in setOf("apk", "xapk", "exe", "msi", "dmg", "deb", "appimage") ||
                mime == "application/vnd.android.package-archive" -> FileCategory.PROGRAMS
            ext in setOf("jpg", "jpeg", "png", "gif", "webp", "svg", "bmp", "heic") ||
                mime.startsWith("image/") -> FileCategory.IMAGES
            else -> FileCategory.OTHER
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "Unknown"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0) return "Unknown"
        if (seconds == 0L) return "0s"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> String.format(Locale.US, "%dh %dm", h, m)
            m > 0 -> String.format(Locale.US, "%dm %ds", m, s)
            else -> "${s}s"
        }
    }

    fun computeEtaSeconds(remainingBytes: Long, speedBytesPerSec: Long): Long {
        if (remainingBytes < 0 || speedBytesPerSec <= 0) return -1L
        return remainingBytes / speedBytesPerSec
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun guessExtensionFromMime(mimeType: String?): String {
        val clean = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        return when (clean) {
            "application/pdf" -> ".pdf"
            "application/zip" -> ".zip"
            "application/vnd.android.package-archive" -> ".apk"
            "video/mp4" -> ".mp4"
            "audio/mpeg" -> ".mp3"
            "image/jpeg" -> ".jpg"
            "image/png" -> ".png"
            "text/plain" -> ".txt"
            "text/html" -> ".html"
            "application/json" -> ".json"
            else -> ""
        }
    }
}
