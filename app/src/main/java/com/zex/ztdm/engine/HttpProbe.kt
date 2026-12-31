package com.zex.ztdm.engine

import com.zex.ztdm.data.FormatUtils
import com.zex.ztdm.data.ProbeResult
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object HttpProbe {
    private const val MAX_REDIRECTS = 10
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    const val DEFAULT_USER_AGENT = "ZTDM/1.0.0 (Android)"

    fun openFollowingRedirects(
        rawUrl: String,
        method: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS
    ): Pair<HttpURLConnection, String> {
        var currentUrl = rawUrl
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            if (!FormatUtils.isValidHttpUrl(currentUrl)) {
                throw IOException("Invalid redirect URL: $currentUrl")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = method
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("User-Agent", headers["User-Agent"] ?: DEFAULT_USER_AGENT)
                setRequestProperty("Accept-Encoding", "identity")
                headers.forEach { (k, v) ->
                    if (!k.equals("User-Agent", ignoreCase = true) && v.isNotBlank()) {
                        setRequestProperty(k, v)
                    }
                }
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect response missing Location header (HTTP $code)")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                redirects++
                continue
            }
            return conn to currentUrl
        }
        throw IOException("Too many redirects (more than $MAX_REDIRECTS)")
    }

    fun probe(
        rawUrl: String,
        referer: String? = null,
        userAgent: String? = null
    ): ProbeResult {
        val headers = mutableMapOf<String, String>()
        if (!referer.isNullOrBlank()) headers["Referer"] = referer
        if (!userAgent.isNullOrBlank()) headers["User-Agent"] = userAgent

        // Try HEAD first; fall back to ranged GET (bytes=0-0) when HEAD is rejected.
        val headResult = runCatching {
            val (conn, finalUrl) = openFollowingRedirects(rawUrl, "HEAD", headers)
            try {
                val code = conn.responseCode
                if (code in 200..299 || code == 401 || code == 403 || code == 404 || code == 410) {
                    val contentLength = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                    val acceptRanges = conn.getHeaderField("Accept-Ranges")?.lowercase() ?: ""
                    val supportsRange = acceptRanges.contains("bytes") && contentLength > 0L
                    val mime = conn.contentType?.substringBefore(';')?.trim() ?: "application/octet-stream"
                    val disp = conn.getHeaderField("Content-Disposition")
                    val name = FormatUtils.extractFilenameFromContentDisposition(disp)
                    ProbeResult(
                        finalUrl = finalUrl,
                        totalBytes = contentLength,
                        supportsRange = supportsRange,
                        mimeType = mime,
                        suggestedFilename = name,
                        eTag = conn.getHeaderField("ETag"),
                        lastModified = conn.getHeaderField("Last-Modified"),
                        statusCode = code,
                        requiresAuth = code == 401
                    )
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()

        if (headResult != null && (headResult.statusCode !in 200..299 || headResult.supportsRange || headResult.totalBytes > 0)) {
            if (headResult.statusCode in 200..299 && !headResult.supportsRange && headResult.totalBytes > 0) {
                // Verify Range support explicitly because some servers omit Accept-Ranges on HEAD.
                return verifyRangeWithGet(headResult, headers)
            }
            return headResult
        }

        val rangeHeaders = headers.toMutableMap().apply { put("Range", "bytes=0-0") }
        val (conn, finalUrl) = openFollowingRedirects(rawUrl, "GET", rangeHeaders)
        return try {
            val code = conn.responseCode
            val disp = conn.getHeaderField("Content-Disposition")
            val mime = conn.contentType?.substringBefore(';')?.trim() ?: "application/octet-stream"
            val contentRange = conn.getHeaderField("Content-Range")
            val supportsRange = code == HttpURLConnection.HTTP_PARTIAL && !contentRange.isNullOrBlank()
            val totalFromRange = parseTotalFromContentRange(contentRange)
            val total = if (totalFromRange > 0) {
                totalFromRange
            } else {
                conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
            }
            ProbeResult(
                finalUrl = finalUrl,
                totalBytes = total,
                supportsRange = supportsRange && total > 0L,
                mimeType = mime,
                suggestedFilename = FormatUtils.extractFilenameFromContentDisposition(disp),
                eTag = conn.getHeaderField("ETag"),
                lastModified = conn.getHeaderField("Last-Modified"),
                statusCode = code,
                requiresAuth = code == 401
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun verifyRangeWithGet(initial: ProbeResult, headers: Map<String, String>): ProbeResult {
        return runCatching {
            val rangeHeaders = headers.toMutableMap().apply { put("Range", "bytes=0-0") }
            val (conn, finalUrl) = openFollowingRedirects(initial.finalUrl, "GET", rangeHeaders)
            try {
                val code = conn.responseCode
                val contentRange = conn.getHeaderField("Content-Range")
                val supportsRange = code == HttpURLConnection.HTTP_PARTIAL && !contentRange.isNullOrBlank()
                val total = parseTotalFromContentRange(contentRange).takeIf { it > 0 } ?: initial.totalBytes
                initial.copy(
                    finalUrl = finalUrl,
                    totalBytes = total,
                    supportsRange = supportsRange && total > 0L,
                    eTag = conn.getHeaderField("ETag") ?: initial.eTag,
                    lastModified = conn.getHeaderField("Last-Modified") ?: initial.lastModified
                )
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(initial)
    }

    fun parseTotalFromContentRange(header: String?): Long {
        if (header.isNullOrBlank()) return -1L
        val totalPart = header.substringAfter('/', missingDelimiterValue = "").trim()
        return if (totalPart == "*") -1L else totalPart.toLongOrNull() ?: -1L
    }
}
