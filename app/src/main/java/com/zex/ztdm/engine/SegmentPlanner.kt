package com.zex.ztdm.engine

import com.zex.ztdm.data.DownloadSegment

object SegmentPlanner {
    const val DEFAULT_MIN_SEGMENT_BYTES = 256L * 1024L

    fun planSegments(
        downloadId: Long,
        totalBytes: Long,
        supportsRange: Boolean,
        requestedConnections: Int,
        minSegmentBytes: Long = DEFAULT_MIN_SEGMENT_BYTES
    ): List<DownloadSegment> {
        if (!supportsRange || totalBytes <= 0L) {
            return listOf(
                DownloadSegment(
                    downloadId = downloadId,
                    segmentIndex = 0,
                    startByte = 0L,
                    endByte = if (totalBytes > 0L) totalBytes - 1L else -1L
                )
            )
        }

        val cappedConnections = requestedConnections.coerceIn(1, 16)
        val maxBySize = (totalBytes / minSegmentBytes.coerceAtLeast(1L)).toInt().coerceAtLeast(1)
        val segmentCount = minOf(cappedConnections, maxBySize)

        if (segmentCount <= 1) {
            return listOf(
                DownloadSegment(
                    downloadId = downloadId,
                    segmentIndex = 0,
                    startByte = 0L,
                    endByte = totalBytes - 1L
                )
            )
        }

        val baseSize = totalBytes / segmentCount
        val remainder = totalBytes % segmentCount
        val result = ArrayList<DownloadSegment>(segmentCount)
        var cursor = 0L
        for (i in 0 until segmentCount) {
            val size = baseSize + if (i < remainder) 1L else 0L
            val end = cursor + size - 1L
            result.add(
                DownloadSegment(
                    downloadId = downloadId,
                    segmentIndex = i,
                    startByte = cursor,
                    endByte = end
                )
            )
            cursor = end + 1L
        }
        return result
    }
}
