package com.zex.ztdm.engine

import com.zex.ztdm.data.DownloadSegment
import com.zex.ztdm.data.DownloadStatus
import com.zex.ztdm.data.DownloadTask
import com.zex.ztdm.data.FormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

interface DownloadPersistence {
    fun loadAll(): List<DownloadTask>
    fun insert(task: DownloadTask): Long
    fun update(task: DownloadTask)
    fun replaceSegments(downloadId: Long, segments: List<DownloadSegment>)
    fun updateSegmentProgress(downloadId: Long, segmentIndex: Int, downloadedBytes: Long, completed: Boolean)
    fun delete(downloadId: Long)
}

interface DownloadEngineListener {
    fun onTasksUpdated(tasks: List<DownloadTask>)
}

class DownloadEngine(
    private val persistence: DownloadPersistence,
    private val scope: CoroutineScope,
    private val listener: DownloadEngineListener,
    private val minSegmentBytes: Long = SegmentPlanner.DEFAULT_MIN_SEGMENT_BYTES,
    private val maxConcurrentProvider: () -> Int = { 3 },
    private val autoRetryProvider: () -> Pair<Boolean, Int> = { true to 3 },
    private val networkAllowedProvider: () -> Boolean = { true }
) {
    private val mutex = Mutex()
    private val tasks = ConcurrentHashMap<Long, DownloadTask>()
    private val activeJobs = ConcurrentHashMap<Long, Job>()

    init {
        val loaded = persistence.loadAll()
        loaded.forEach { task ->
            // Recover interrupted active transfers cleanly into PAUSED state on restart.
            val recovered = if (task.status in setOf(
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.PROBING,
                    DownloadStatus.MERGING
                )
            ) {
                task.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, etaSeconds = -1L, activeConnections = 0)
            } else {
                task.copy(speedBytesPerSec = 0L, etaSeconds = -1L, activeConnections = 0)
            }
            if (recovered.status != task.status) {
                persistence.update(recovered)
            }
            tasks[recovered.id] = recovered
        }
        emitSnapshot()
    }

    fun getAllTasks(): List<DownloadTask> = sortedTasks()

    fun getTask(id: Long): DownloadTask? = tasks[id]

    fun hasActiveWork(): Boolean = activeJobs.any { it.value.isActive }

    suspend fun enqueue(task: DownloadTask, startImmediately: Boolean = true): DownloadTask {
        val inserted = mutex.withLock {
            val id = persistence.insert(task)
            val saved = task.copy(id = id, status = DownloadStatus.QUEUED)
            tasks[id] = saved
            saved
        }
        emitSnapshot()
        if (startImmediately) {
            pumpQueue()
        }
        return inserted
    }

    suspend fun resumeOrStart(downloadId: Long) {
        val task = tasks[downloadId] ?: return
        if (activeJobs[downloadId]?.isActive == true) return
        if (task.status == DownloadStatus.COMPLETED) return
        val updated = task.copy(
            status = DownloadStatus.QUEUED,
            errorMessage = null,
            retryCount = 0,
            speedBytesPerSec = 0L,
            etaSeconds = -1L
        )
        persistAndPut(updated)
        emitSnapshot()
        pumpQueue()
    }

    suspend fun pause(downloadId: Long) {
        val job = activeJobs.remove(downloadId)
        job?.cancel()
        val task = tasks[downloadId] ?: return
        if (task.status == DownloadStatus.COMPLETED || task.status == DownloadStatus.CANCELED) return
        val updated = task.copy(
            status = DownloadStatus.PAUSED,
            speedBytesPerSec = 0L,
            etaSeconds = -1L,
            activeConnections = 0
        )
        persistAndPut(updated)
        emitSnapshot()
        pumpQueue()
    }

    suspend fun pauseAll() {
        val ids = tasks.values
            .filter {
                it.status in setOf(
                    DownloadStatus.QUEUED,
                    DownloadStatus.PROBING,
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.MERGING
                )
            }
            .map { it.id }
        ids.forEach { pause(it) }
    }

    suspend fun cancelAndDelete(downloadId: Long, deleteFile: Boolean) {
        activeJobs.remove(downloadId)?.cancel()
        val task = mutex.withLock { tasks.remove(downloadId) }
        persistence.delete(downloadId)
        if (task != null) {
            withContext(Dispatchers.IO) {
                tempDirFor(task).deleteRecursively()
                if (deleteFile) {
                    File(task.directoryPath, task.filename).delete()
                }
            }
        }
        emitSnapshot()
        pumpQueue()
    }

    suspend fun pumpQueue() {
        if (!networkAllowedProvider()) return
        val maxConcurrent = maxConcurrentProvider().coerceIn(1, 8)
        val toStart = mutex.withLock {
            activeJobs.entries.removeIf { !it.value.isActive }
            val availableSlots = (maxConcurrent - activeJobs.size).coerceAtLeast(0)
            if (availableSlots == 0) {
                emptyList()
            } else {
                sortedTasks()
                    .filter { it.status == DownloadStatus.QUEUED && !activeJobs.containsKey(it.id) }
                    .take(availableSlots)
            }
        }
        toStart.forEach { task ->
            val job = scope.launch(Dispatchers.IO) {
                runDownload(task.id)
            }
            activeJobs[task.id] = job
        }
    }

    private suspend fun runDownload(downloadId: Long) {
        val (autoRetry, maxRetries) = autoRetryProvider()
        try {
            var current = tasks[downloadId] ?: return
            if (!networkAllowedProvider()) {
                persistAndPut(
                    current.copy(
                        status = DownloadStatus.PAUSED,
                        errorMessage = "Waiting for Wi-Fi connection"
                    )
                )
                emitSnapshot()
                return
            }

            current = current.copy(
                status = DownloadStatus.PROBING,
                errorMessage = null,
                speedBytesPerSec = 0L,
                etaSeconds = -1L
            )
            persistAndPut(current)
            emitSnapshot()

            val probe = HttpProbe.probe(current.url, current.referer, current.userAgent)
            if (probe.requiresAuth) {
                failTask(current, "Authentication required (HTTP 401)")
                return
            }
            if (probe.statusCode >= 400) {
                val msg = when (probe.statusCode) {
                    403 -> "Access denied (HTTP 403)"
                    404 -> "File not found or link expired (HTTP 404)"
                    410 -> "Download link expired (HTTP 410)"
                    else -> "Server returned HTTP ${probe.statusCode}"
                }
                handleRetryOrFail(current, msg, autoRetry, maxRetries, retryable = probe.statusCode >= 500 || probe.statusCode == 429)
                return
            }

            val resolvedFilename = if (current.filename.startsWith("download_") && !probe.suggestedFilename.isNullOrBlank()) {
                FormatUtils.deduplicateFilename(File(current.directoryPath), probe.suggestedFilename)
            } else {
                current.filename
            }

            val remoteChanged = !current.eTag.isNullOrBlank() &&
                !probe.eTag.isNullOrBlank() &&
                current.eTag != probe.eTag

            val tempDir = tempDirFor(current)
            if (remoteChanged) {
                tempDir.deleteRecursively()
            }
            tempDir.mkdirs()

            val existingSegments = if (remoteChanged) emptyList() else current.segments
            val segments = if (
                existingSegments.isNotEmpty() &&
                probe.supportsRange &&
                probe.totalBytes == current.totalBytes &&
                existingSegments.all { it.endByte >= it.startByte }
            ) {
                existingSegments
            } else {
                tempDir.listFiles()?.forEach { it.delete() }
                SegmentPlanner.planSegments(
                    downloadId = current.id,
                    totalBytes = probe.totalBytes,
                    supportsRange = probe.supportsRange,
                    requestedConnections = current.requestedConnections,
                    minSegmentBytes = minSegmentBytes
                )
            }

            persistence.replaceSegments(current.id, segments)

            current = current.copy(
                finalUrl = probe.finalUrl,
                filename = resolvedFilename,
                mimeType = probe.mimeType.ifBlank { current.mimeType },
                category = FormatUtils.detectCategory(resolvedFilename, probe.mimeType),
                totalBytes = probe.totalBytes,
                supportsRange = probe.supportsRange && segments.size > 1,
                eTag = probe.eTag ?: current.eTag,
                lastModified = probe.lastModified ?: current.lastModified,
                segments = segments,
                downloadedBytes = segments.sumOf { it.downloadedBytes },
                status = DownloadStatus.DOWNLOADING,
                activeConnections = segments.count { !it.completed }
            )
            persistAndPut(current)
            emitSnapshot()

            val fallbackNeeded = if (segments.size > 1 && current.supportsRange) {
                !downloadSegmented(current, tempDir)
            } else {
                false
            }

            if (fallbackNeeded) {
                // Server ignored Range header and sent 200; switch safely to single stream.
                tempDir.listFiles()?.forEach { it.delete() }
                val singleSegment = SegmentPlanner.planSegments(
                    downloadId = current.id,
                    totalBytes = current.totalBytes,
                    supportsRange = false,
                    requestedConnections = 1
                )
                persistence.replaceSegments(current.id, singleSegment)
                current = current.copy(
                    supportsRange = false,
                    segments = singleSegment,
                    downloadedBytes = 0L,
                    activeConnections = 1
                )
                persistAndPut(current)
                emitSnapshot()
                downloadSingleStream(current, tempDir)
            } else if (segments.size == 1) {
                downloadSingleStream(current, tempDir)
            }

            val latest = tasks[downloadId] ?: return
            persistAndPut(
                latest.copy(
                    status = DownloadStatus.MERGING,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    activeConnections = 0
                )
            )
            emitSnapshot()

            val targetDir = File(latest.directoryPath).apply { mkdirs() }
            val outputFile = File(targetDir, latest.filename)
            mergeSegments(latest.segments, tempDir, outputFile)

            if (latest.totalBytes > 0 && outputFile.length() != latest.totalBytes) {
                outputFile.delete()
                throw IOException(
                    "Merged file size mismatch (expected ${latest.totalBytes} bytes, got ${outputFile.length()})"
                )
            }

            val computedSha = FormatUtils.computeSha256(outputFile)
            if (!latest.expectedSha256.isNullOrBlank() &&
                !computedSha.equals(latest.expectedSha256.trim(), ignoreCase = true)
            ) {
                outputFile.delete()
                failTask(latest, "Integrity check failed (SHA-256 mismatch)")
                return
            }

            tempDir.deleteRecursively()
            val completed = latest.copy(
                downloadedBytes = outputFile.length(),
                totalBytes = if (latest.totalBytes > 0) latest.totalBytes else outputFile.length(),
                actualSha256 = computedSha,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                activeConnections = 0,
                status = DownloadStatus.COMPLETED,
                completedAt = System.currentTimeMillis(),
                errorMessage = null
            )
            persistAndPut(completed)
            emitSnapshot()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val latest = tasks[downloadId] ?: return
            if (latest.status == DownloadStatus.PAUSED || latest.status == DownloadStatus.CANCELED) return
            handleRetryOrFail(
                task = latest,
                message = e.message?.takeIf { it.isNotBlank() } ?: "Download interrupted",
                autoRetry = autoRetry,
                maxRetries = maxRetries,
                retryable = true
            )
        } finally {
            activeJobs.remove(downloadId)
            scope.launch { pumpQueue() }
        }
    }

    private suspend fun downloadSegmented(task: DownloadTask, tempDir: File): Boolean = coroutineScope {
        val segmentProgress = ConcurrentHashMap<Int, AtomicLong>()
        val segmentDone = ConcurrentHashMap<Int, Boolean>()
        task.segments.forEach { seg ->
            val partFile = segmentFile(tempDir, seg.segmentIndex)
            val diskBytes = if (partFile.exists()) partFile.length() else 0L
            val clamped = if (seg.totalBytes > 0) diskBytes.coerceAtMost(seg.totalBytes) else diskBytes
            if (partFile.exists() && diskBytes > clamped) {
                FileOutputStream(partFile, true).channel.use { it.truncate(clamped) }
            }
            segmentProgress[seg.segmentIndex] = AtomicLong(clamped)
            segmentDone[seg.segmentIndex] = seg.totalBytes > 0 && clamped == seg.totalBytes
        }

        val reporterJob = launchProgressReporter(task.id, segmentProgress, segmentDone)
        var rangeRejected = false
        try {
            val results = task.segments.filter { segmentDone[it.segmentIndex] != true }.map { seg ->
                async(Dispatchers.IO) {
                    val existing = segmentProgress[seg.segmentIndex]?.get() ?: 0L
                    val reqStart = seg.startByte + existing
                    val headers = buildRequestHeaders(task).toMutableMap().apply {
                        put("Range", "bytes=$reqStart-${seg.endByte}")
                    }
                    val (conn, _) = HttpProbe.openFollowingRedirects(task.finalUrl, "GET", headers)
                    try {
                        val code = conn.responseCode
                        if (code == HttpURLConnection.HTTP_OK) {
                            return@async false
                        }
                        if (code != HttpURLConnection.HTTP_PARTIAL) {
                            throw IOException("Segment ${seg.segmentIndex + 1} failed with HTTP $code")
                        }
                        val partFile = segmentFile(tempDir, seg.segmentIndex)
                        BufferedInputStream(conn.inputStream, BUFFER_BYTES).use { input ->
                            FileOutputStream(partFile, existing > 0L).use { output ->
                                val buf = ByteArray(BUFFER_BYTES)
                                var written = existing
                                val maxLen = seg.totalBytes
                                while (isActive && written < maxLen) {
                                    val toRead = minOf(buf.size.toLong(), maxLen - written).toInt()
                                    val read = input.read(buf, 0, toRead)
                                    if (read == -1) break
                                    output.write(buf, 0, read)
                                    written += read
                                    segmentProgress[seg.segmentIndex]?.set(written)
                                }
                                output.flush()
                                if (isActive && written != maxLen) {
                                    throw IOException("Connection closed early on segment ${seg.segmentIndex + 1}")
                                }
                                segmentDone[seg.segmentIndex] = written == maxLen
                                persistence.updateSegmentProgress(task.id, seg.segmentIndex, written, written == maxLen)
                            }
                        }
                        true
                    } finally {
                        conn.disconnect()
                    }
                }
            }.awaitAll()
            rangeRejected = results.any { !it }
        } finally {
            reporterJob.cancel()
        }
        !rangeRejected
    }

    private suspend fun downloadSingleStream(task: DownloadTask, tempDir: File) = coroutineScope {
        val seg = task.segments.first()
        val partFile = segmentFile(tempDir, seg.segmentIndex)
        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        val resumeAllowed = task.supportsRange && existingBytes > 0L
        val headers = buildRequestHeaders(task).toMutableMap()
        if (resumeAllowed) {
            headers["Range"] = "bytes=$existingBytes-"
        }

        val segmentProgress = ConcurrentHashMap<Int, AtomicLong>().apply {
            put(seg.segmentIndex, AtomicLong(if (resumeAllowed) existingBytes else 0L))
        }
        val segmentDone = ConcurrentHashMap<Int, Boolean>().apply {
            put(seg.segmentIndex, false)
        }

        val reporterJob = launchProgressReporter(task.id, segmentProgress, segmentDone)
        try {
            val (conn, _) = HttpProbe.openFollowingRedirects(task.finalUrl, "GET", headers)
            try {
                val code = conn.responseCode
                val append = resumeAllowed && code == HttpURLConnection.HTTP_PARTIAL
                if (code !in 200..299 && code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IOException("Server returned HTTP $code")
                }
                var written = if (append) existingBytes else 0L
                segmentProgress[seg.segmentIndex]?.set(written)
                BufferedInputStream(conn.inputStream, BUFFER_BYTES).use { input ->
                    FileOutputStream(partFile, append).use { output ->
                        val buf = ByteArray(BUFFER_BYTES)
                        while (isActive) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            written += read
                            segmentProgress[seg.segmentIndex]?.set(written)
                        }
                        output.flush()
                    }
                }
                segmentDone[seg.segmentIndex] = true
                persistence.updateSegmentProgress(task.id, seg.segmentIndex, written, true)
            } finally {
                conn.disconnect()
            }
        } finally {
            reporterJob.cancel()
        }
    }

    private fun CoroutineScope.launchProgressReporter(
        downloadId: Long,
        progressMap: Map<Int, AtomicLong>,
        doneMap: Map<Int, Boolean>
    ): Job = launch(Dispatchers.Default) {
        var lastBytes = progressMap.values.sumOf { it.get() }
        var lastTime = System.currentTimeMillis()
        var smoothedSpeed = 0.0
        var tickCount = 0

        while (isActive) {
            delay(PROGRESS_INTERVAL_MS)
            val now = System.currentTimeMillis()
            val dtMs = (now - lastTime).coerceAtLeast(1L)
            val currentBytes = progressMap.values.sumOf { it.get() }
            val deltaBytes = (currentBytes - lastBytes).coerceAtLeast(0L)
            val instantSpeed = (deltaBytes * 1000.0) / dtMs
            smoothedSpeed = if (smoothedSpeed == 0.0) instantSpeed else (smoothedSpeed * 0.6 + instantSpeed * 0.4)
            lastBytes = currentBytes
            lastTime = now
            tickCount++

            val current = tasks[downloadId] ?: break
            val updatedSegments = current.segments.map { seg ->
                seg.copy(
                    downloadedBytes = progressMap[seg.segmentIndex]?.get() ?: seg.downloadedBytes,
                    completed = doneMap[seg.segmentIndex] == true
                )
            }
            val speed = smoothedSpeed.toLong()
            val remaining = if (current.totalBytes > 0) (current.totalBytes - currentBytes).coerceAtLeast(0L) else -1L
            val eta = FormatUtils.computeEtaSeconds(remaining, speed)

            val updated = current.copy(
                downloadedBytes = currentBytes,
                speedBytesPerSec = speed,
                etaSeconds = eta,
                activeConnections = updatedSegments.count { !it.completed },
                segments = updatedSegments
            )
            tasks[downloadId] = updated
            if (tickCount % 4 == 0) {
                persistence.update(updated)
                updatedSegments.forEach {
                    persistence.updateSegmentProgress(downloadId, it.segmentIndex, it.downloadedBytes, it.completed)
                }
            }
            emitSnapshot()
        }
    }

    private fun mergeSegments(segments: List<DownloadSegment>, tempDir: File, outputFile: File) {
        val tempMerged = File(outputFile.parentFile, "${outputFile.name}.ztdm_merging")
        FileOutputStream(tempMerged).use { out ->
            val buf = ByteArray(BUFFER_BYTES)
            segments.sortedBy { it.segmentIndex }.forEach { seg ->
                val part = segmentFile(tempDir, seg.segmentIndex)
                if (!part.exists()) {
                    throw IOException("Missing temporary segment file ${part.name}")
                }
                FileInputStream(part).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                    }
                }
            }
            out.flush()
        }
        if (outputFile.exists()) outputFile.delete()
        if (!tempMerged.renameTo(outputFile)) {
            tempMerged.copyTo(outputFile, overwrite = true)
            tempMerged.delete()
        }
    }

    private suspend fun handleRetryOrFail(
        task: DownloadTask,
        message: String,
        autoRetry: Boolean,
        maxRetries: Int,
        retryable: Boolean
    ) {
        if (autoRetry && retryable && task.retryCount < maxRetries) {
            val nextAttempt = task.retryCount + 1
            val queued = task.copy(
                status = DownloadStatus.QUEUED,
                retryCount = nextAttempt,
                errorMessage = "Retry $nextAttempt/$maxRetries: $message",
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                activeConnections = 0
            )
            persistAndPut(queued)
            emitSnapshot()
            delay(1_500L * nextAttempt)
        } else {
            failTask(task, message)
        }
    }

    private fun failTask(task: DownloadTask, message: String) {
        val failed = task.copy(
            status = DownloadStatus.FAILED,
            errorMessage = message,
            speedBytesPerSec = 0L,
            etaSeconds = -1L,
            activeConnections = 0
        )
        persistAndPut(failed)
        emitSnapshot()
    }

    private fun buildRequestHeaders(task: DownloadTask): Map<String, String> = buildMap {
        if (!task.referer.isNullOrBlank()) put("Referer", task.referer)
        if (!task.userAgent.isNullOrBlank()) put("User-Agent", task.userAgent)
    }

    private fun tempDirFor(task: DownloadTask): File =
        File(task.directoryPath, ".ztdm_tmp_${task.id}")

    private fun segmentFile(tempDir: File, segmentIndex: Int): File =
        File(tempDir, "seg_$segmentIndex.part")

    private fun persistAndPut(task: DownloadTask) {
        tasks[task.id] = task
        persistence.update(task)
    }

    private fun sortedTasks(): List<DownloadTask> =
        tasks.values.sortedWith(
            compareByDescending<DownloadTask> { it.priority.value }
                .thenByDescending { it.createdAt }
        )

    private fun emitSnapshot() {
        listener.onTasksUpdated(sortedTasks())
    }

    companion object {
        private const val BUFFER_BYTES = 32 * 1024
        private const val PROGRESS_INTERVAL_MS = 350L
    }
}
