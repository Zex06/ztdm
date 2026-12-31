package com.zex.ztdm

import com.zex.ztdm.engine.SegmentPlanner
import org.junit.Assert.assertEquals
import org.junit.Test

class SegmentPlannerTest {

    @Test
    fun fallsBackToSingleSegmentWhenRangeUnsupported() {
        val segments = SegmentPlanner.planSegments(
            downloadId = 1,
            totalBytes = 10_000_000L,
            supportsRange = false,
            requestedConnections = 8
        )
        assertEquals(1, segments.size)
        assertEquals(0L, segments.first().startByte)
        assertEquals(9_999_999L, segments.first().endByte)
    }

    @Test
    fun dividesExactByteRangesWithoutGapsOrOverlap() {
        val total = 10_003L
        val segments = SegmentPlanner.planSegments(
            downloadId = 2,
            totalBytes = total,
            supportsRange = true,
            requestedConnections = 4,
            minSegmentBytes = 100L
        )
        assertEquals(4, segments.size)
        assertEquals(0L, segments.first().startByte)
        assertEquals(total - 1L, segments.last().endByte)
        for (i in 1 until segments.size) {
            assertEquals(segments[i - 1].endByte + 1L, segments[i].startByte)
        }
        assertEquals(total, segments.sumOf { it.totalBytes })
    }

    @Test
    fun reducesSegmentsForSmallFiles() {
        val segments = SegmentPlanner.planSegments(
            downloadId = 3,
            totalBytes = 100_000L,
            supportsRange = true,
            requestedConnections = 8,
            minSegmentBytes = 256L * 1024L
        )
        assertEquals(1, segments.size)
    }
}
