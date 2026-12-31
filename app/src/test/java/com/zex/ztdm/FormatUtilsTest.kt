package com.zex.ztdm

import com.zex.ztdm.data.FileCategory
import com.zex.ztdm.data.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FormatUtilsTest {

    @Test
    fun validatesHttpUrlsOnly() {
        assertTrue(FormatUtils.isValidHttpUrl("https://example.com/file.zip"))
        assertTrue(FormatUtils.isValidHttpUrl("http://127.0.0.1:8080/a"))
        assertFalse(FormatUtils.isValidHttpUrl("file:///etc/passwd"))
        assertFalse(FormatUtils.isValidHttpUrl("javascript:alert(1)"))
        assertFalse(FormatUtils.isValidHttpUrl("not a url"))
    }

    @Test
    fun extractsContentDispositionFilenames() {
        assertEquals(
            "archive-v2.tar.gz",
            FormatUtils.extractFilenameFromContentDisposition("attachment; filename=\"archive-v2.tar.gz\"")
        )
        assertEquals(
            "hello world.pdf",
            FormatUtils.extractFilenameFromContentDisposition("attachment; filename*=UTF-8''hello%20world.pdf")
        )
        assertNull(FormatUtils.extractFilenameFromContentDisposition("inline"))
    }

    @Test
    fun extractsFilenameFromUrlAndMime() {
        assertEquals(
            "installer.apk",
            FormatUtils.extractFilenameFromUrl("https://example.com/releases/installer.apk?token=123")
        )
        assertTrue(
            FormatUtils.extractFilenameFromUrl("https://example.com/", mimeType = "application/pdf")
                .endsWith(".pdf")
        )
    }

    @Test
    fun detectsCategoriesAccurately() {
        assertEquals(FileCategory.COMPRESSED, FormatUtils.detectCategory("backup.tar.gz"))
        assertEquals(FileCategory.DOCUMENTS, FormatUtils.detectCategory("report.pdf"))
        assertEquals(FileCategory.VIDEO, FormatUtils.detectCategory("clip.mp4"))
        assertEquals(FileCategory.AUDIO, FormatUtils.detectCategory("track.flac"))
        assertEquals(FileCategory.PROGRAMS, FormatUtils.detectCategory("app.apk"))
        assertEquals(FileCategory.IMAGES, FormatUtils.detectCategory("photo.webp"))
        assertEquals(FileCategory.OTHER, FormatUtils.detectCategory("blob.bin"))
    }

    @Test
    fun deduplicatesExistingFilenames() {
        val dir = Files.createTempDirectory("ztdm_dedup").toFile()
        try {
            File(dir, "sample.zip").writeText("a")
            assertEquals("sample (1).zip", FormatUtils.deduplicateFilename(dir, "sample.zip"))
            File(dir, "sample (1).zip").writeText("b")
            assertEquals("sample (2).zip", FormatUtils.deduplicateFilename(dir, "sample.zip"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun formatsBytesSpeedAndEta() {
        assertEquals("0 B", FormatUtils.formatBytes(0))
        assertEquals("1.0 KB", FormatUtils.formatBytes(1024))
        assertEquals("2.0 MB", FormatUtils.formatBytes(2L * 1024 * 1024))
        assertEquals("1.0 MB/s", FormatUtils.formatSpeed(1024L * 1024))
        assertEquals("Unknown", FormatUtils.formatEta(-1))
        assertEquals("1m 5s", FormatUtils.formatEta(65))
        assertEquals("10s", FormatUtils.formatEta(FormatUtils.computeEtaSeconds(1000, 100)))
    }
}
