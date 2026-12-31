package com.zex.ztdm.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ZtdmDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE downloads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                final_url TEXT NOT NULL,
                filename TEXT NOT NULL,
                directory_path TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                category TEXT NOT NULL,
                total_bytes INTEGER NOT NULL,
                downloaded_bytes INTEGER NOT NULL,
                status TEXT NOT NULL,
                priority INTEGER NOT NULL,
                supports_range INTEGER NOT NULL,
                requested_connections INTEGER NOT NULL,
                etag TEXT,
                last_modified TEXT,
                referer TEXT,
                user_agent TEXT,
                source_app TEXT,
                expected_sha256 TEXT,
                actual_sha256 TEXT,
                retry_count INTEGER NOT NULL,
                error_message TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                completed_at INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE segments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                download_id INTEGER NOT NULL,
                segment_index INTEGER NOT NULL,
                start_byte INTEGER NOT NULL,
                end_byte INTEGER NOT NULL,
                downloaded_bytes INTEGER NOT NULL,
                completed INTEGER NOT NULL,
                UNIQUE(download_id, segment_index),
                FOREIGN KEY(download_id) REFERENCES downloads(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_downloads_status ON downloads(status)")
        db.execSQL("CREATE INDEX idx_segments_download ON segments(download_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema version 1.
    }

    fun insertDownload(task: DownloadTask): Long {
        val values = task.toContentValues()
        return writableDatabase.insert("downloads", null, values)
    }

    fun updateDownload(task: DownloadTask) {
        writableDatabase.update(
            "downloads",
            task.copy(updatedAt = System.currentTimeMillis()).toContentValues(),
            "id = ?",
            arrayOf(task.id.toString())
        )
    }

    fun replaceSegments(downloadId: Long, segments: List<DownloadSegment>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("segments", "download_id = ?", arrayOf(downloadId.toString()))
            segments.forEach { seg ->
                val cv = ContentValues().apply {
                    put("download_id", downloadId)
                    put("segment_index", seg.segmentIndex)
                    put("start_byte", seg.startByte)
                    put("end_byte", seg.endByte)
                    put("downloaded_bytes", seg.downloadedBytes)
                    put("completed", if (seg.completed) 1 else 0)
                }
                db.insert("segments", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun updateSegmentProgress(downloadId: Long, segmentIndex: Int, downloadedBytes: Long, completed: Boolean) {
        val cv = ContentValues().apply {
            put("downloaded_bytes", downloadedBytes)
            put("completed", if (completed) 1 else 0)
        }
        writableDatabase.update(
            "segments",
            cv,
            "download_id = ? AND segment_index = ?",
            arrayOf(downloadId.toString(), segmentIndex.toString())
        )
    }

    fun deleteDownload(downloadId: Long) {
        writableDatabase.delete("downloads", "id = ?", arrayOf(downloadId.toString()))
    }

    fun findDuplicateByUrl(url: String): DownloadTask? {
        readableDatabase.query(
            "downloads",
            null,
            "url = ? AND status != ?",
            arrayOf(url, DownloadStatus.CANCELED.name),
            null,
            null,
            "created_at DESC",
            "1"
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                val task = cursor.toDownloadTask()
                return task.copy(segments = getSegments(task.id))
            }
        }
        return null
    }

    fun getAllDownloads(): List<DownloadTask> {
        val list = mutableListOf<DownloadTask>()
        val segmentMap = getAllSegmentsGrouped()
        readableDatabase.query("downloads", null, null, null, null, null, "priority DESC, created_at DESC").use { c ->
            while (c.moveToNext()) {
                val task = c.toDownloadTask()
                list.add(task.copy(segments = segmentMap[task.id].orEmpty()))
            }
        }
        return list
    }

    fun getDownload(id: Long): DownloadTask? {
        readableDatabase.query("downloads", null, "id = ?", arrayOf(id.toString()), null, null, null).use { c ->
            if (c.moveToFirst()) {
                val task = c.toDownloadTask()
                return task.copy(segments = getSegments(id))
            }
        }
        return null
    }

    fun getSegments(downloadId: Long): List<DownloadSegment> {
        val list = mutableListOf<DownloadSegment>()
        readableDatabase.query(
            "segments",
            null,
            "download_id = ?",
            arrayOf(downloadId.toString()),
            null,
            null,
            "segment_index ASC"
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    DownloadSegment(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        downloadId = c.getLong(c.getColumnIndexOrThrow("download_id")),
                        segmentIndex = c.getInt(c.getColumnIndexOrThrow("segment_index")),
                        startByte = c.getLong(c.getColumnIndexOrThrow("start_byte")),
                        endByte = c.getLong(c.getColumnIndexOrThrow("end_byte")),
                        downloadedBytes = c.getLong(c.getColumnIndexOrThrow("downloaded_bytes")),
                        completed = c.getInt(c.getColumnIndexOrThrow("completed")) == 1
                    )
                )
            }
        }
        return list
    }

    private fun getAllSegmentsGrouped(): Map<Long, List<DownloadSegment>> {
        val map = mutableMapOf<Long, MutableList<DownloadSegment>>()
        readableDatabase.query("segments", null, null, null, null, null, "download_id ASC, segment_index ASC").use { c ->
            while (c.moveToNext()) {
                val seg = DownloadSegment(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    downloadId = c.getLong(c.getColumnIndexOrThrow("download_id")),
                    segmentIndex = c.getInt(c.getColumnIndexOrThrow("segment_index")),
                    startByte = c.getLong(c.getColumnIndexOrThrow("start_byte")),
                    endByte = c.getLong(c.getColumnIndexOrThrow("end_byte")),
                    downloadedBytes = c.getLong(c.getColumnIndexOrThrow("downloaded_bytes")),
                    completed = c.getInt(c.getColumnIndexOrThrow("completed")) == 1
                )
                map.getOrPut(seg.downloadId) { mutableListOf() }.add(seg)
            }
        }
        return map
    }

    private fun DownloadTask.toContentValues(): ContentValues = ContentValues().apply {
        put("url", url)
        put("final_url", finalUrl)
        put("filename", filename)
        put("directory_path", directoryPath)
        put("mime_type", mimeType)
        put("category", category.name)
        put("total_bytes", totalBytes)
        put("downloaded_bytes", downloadedBytes)
        put("status", status.name)
        put("priority", priority.value)
        put("supports_range", if (supportsRange) 1 else 0)
        put("requested_connections", requestedConnections)
        put("etag", eTag)
        put("last_modified", lastModified)
        put("referer", referer)
        put("user_agent", userAgent)
        put("source_app", sourceApp)
        put("expected_sha256", expectedSha256)
        put("actual_sha256", actualSha256)
        put("retry_count", retryCount)
        put("error_message", errorMessage)
        put("created_at", createdAt)
        put("updated_at", updatedAt)
        put("completed_at", completedAt)
    }

    private fun android.database.Cursor.toDownloadTask(): DownloadTask = DownloadTask(
        id = getLong(getColumnIndexOrThrow("id")),
        url = getString(getColumnIndexOrThrow("url")),
        finalUrl = getString(getColumnIndexOrThrow("final_url")),
        filename = getString(getColumnIndexOrThrow("filename")),
        directoryPath = getString(getColumnIndexOrThrow("directory_path")),
        mimeType = getString(getColumnIndexOrThrow("mime_type")),
        category = runCatching { FileCategory.valueOf(getString(getColumnIndexOrThrow("category"))) }
            .getOrDefault(FileCategory.OTHER),
        totalBytes = getLong(getColumnIndexOrThrow("total_bytes")),
        downloadedBytes = getLong(getColumnIndexOrThrow("downloaded_bytes")),
        status = runCatching { DownloadStatus.valueOf(getString(getColumnIndexOrThrow("status"))) }
            .getOrDefault(DownloadStatus.PAUSED),
        priority = DownloadPriority.fromValue(getInt(getColumnIndexOrThrow("priority"))),
        supportsRange = getInt(getColumnIndexOrThrow("supports_range")) == 1,
        requestedConnections = getInt(getColumnIndexOrThrow("requested_connections")),
        eTag = getString(getColumnIndexOrThrow("etag")),
        lastModified = getString(getColumnIndexOrThrow("last_modified")),
        referer = getString(getColumnIndexOrThrow("referer")),
        userAgent = getString(getColumnIndexOrThrow("user_agent")),
        sourceApp = getString(getColumnIndexOrThrow("source_app")),
        expectedSha256 = getString(getColumnIndexOrThrow("expected_sha256")),
        actualSha256 = getString(getColumnIndexOrThrow("actual_sha256")),
        retryCount = getInt(getColumnIndexOrThrow("retry_count")),
        errorMessage = getString(getColumnIndexOrThrow("error_message")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        updatedAt = getLong(getColumnIndexOrThrow("updated_at")),
        completedAt = if (isNull(getColumnIndexOrThrow("completed_at"))) null else getLong(getColumnIndexOrThrow("completed_at"))
    )

    companion object {
        private const val DB_NAME = "ztdm_downloads.db"
        private const val DB_VERSION = 1
    }
}
