package com.zex.ztdm

import com.zex.ztdm.data.DownloadSegment
import com.zex.ztdm.data.DownloadStatus
import com.zex.ztdm.data.DownloadTask
import com.zex.ztdm.data.FormatUtils
import com.zex.ztdm.engine.DownloadEngine
import com.zex.ztdm.engine.DownloadEngineListener
import com.zex.ztdm.engine.DownloadPersistence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class DownloadEngineIntegrationTest {
    private lateinit var serverSocket: ServerSocket
    private val serverRunning = AtomicBoolean(true)
    private val executor = Executors.newCachedThreadPool()
    private lateinit var tempDir: File
    private lateinit var payload: ByteArray
    private lateinit var payloadSha256: String
    private val rangeHitCount = AtomicInteger(0)
    private var port: Int = 0

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("ztdm_engine_test").toFile()
        payload = ByteArray(128 * 1024) { idx -> ((idx * 31 + 17) and 0xFF).toByte() }
        payloadSha256 = MessageDigest.getInstance("SHA-256").digest(payload)
            .joinToString("") { "%02x".format(it) }
        rangeHitCount.set(0)

        serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        port = serverSocket.localPort

        executor.execute {
            while (serverRunning.get()) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                executor.execute { handleClient(client) }
            }
        }
    }

    @After
    fun tearDown() {
        serverRunning.set(false)
        runCatching { serverSocket.close() }
        executor.shutdownNow()
        tempDir.deleteRecursively()
    }

    private fun handleClient(socket: java.net.Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1]

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val out = s.getOutputStream()
            when (path) {
                "/ranged.bin" -> {
                    val range = headers["range"]
                    val extra = "Accept-Ranges: bytes\r\nETag: \"etag-v1\"\r\nContent-Disposition: attachment; filename=\"ranged-test.bin\"\r\n"
                    if (method == "HEAD") {
                        out.write(
                            ("HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\n${extra}Connection: close\r\n\r\n")
                                .toByteArray()
                        )
                    } else if (range != null && range.startsWith("bytes=")) {
                        val spec = range.removePrefix("bytes=").split("-")
                        val start = spec[0].toInt()
                        val end = if (spec.size > 1 && spec[1].isNotBlank()) spec[1].toInt() else payload.lastIndex
                        val clampedEnd = end.coerceAtMost(payload.lastIndex)
                        val slice = payload.copyOfRange(start, clampedEnd + 1)
                        rangeHitCount.incrementAndGet()
                        out.write(
                            ("HTTP/1.1 206 Partial Content\r\nContent-Length: ${slice.size}\r\n" +
                                "Content-Range: bytes $start-$clampedEnd/${payload.size}\r\n${extra}Connection: close\r\n\r\n")
                                .toByteArray()
                        )
                        out.write(slice)
                    } else {
                        out.write(
                            ("HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\n${extra}Connection: close\r\n\r\n")
                                .toByteArray()
                        )
                        out.write(payload)
                    }
                }
                "/single.bin" -> {
                    out.write(
                        ("HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n")
                            .toByteArray()
                    )
                    if (method != "HEAD") {
                        out.write(payload)
                    }
                }
                else -> {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            }
            out.flush()
        }
    }

    private fun createEngine(scope: CoroutineScope): Pair<DownloadEngine, InMemoryPersistence> {
        val persistence = InMemoryPersistence()
        val engine = DownloadEngine(
            persistence = persistence,
            scope = scope,
            listener = object : DownloadEngineListener {
                override fun onTasksUpdated(tasks: List<DownloadTask>) {}
            },
            minSegmentBytes = 16L * 1024L,
            maxConcurrentProvider = { 2 },
            autoRetryProvider = { false to 0 }
        )
        return engine to persistence
    }

    private suspend fun awaitTerminal(engine: DownloadEngine, id: Long): DownloadTask {
        return withTimeout(10_000L) {
            while (true) {
                val task = engine.getTask(id)
                if (task != null && task.status in setOf(DownloadStatus.COMPLETED, DownloadStatus.FAILED)) {
                    return@withTimeout task
                }
                delay(50)
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
    }

    @Test
    fun downloadsMultiConnectionSegmentedFileAndVerifiesSha256() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val (engine, _) = createEngine(scope)
            val task = engine.enqueue(
                DownloadTask(
                    url = "http://127.0.0.1:$port/ranged.bin",
                    filename = "multi.bin",
                    directoryPath = tempDir.absolutePath,
                    requestedConnections = 4,
                    expectedSha256 = payloadSha256
                )
            )
            val done = awaitTerminal(engine, task.id)
            assertEquals(DownloadStatus.COMPLETED, done.status)
            assertTrue("Expected multiple range requests, got ${rangeHitCount.get()}", rangeHitCount.get() >= 4)
            assertEquals(payloadSha256, done.actualSha256)
            assertArrayEquals(payload, File(tempDir, "multi.bin").readBytes())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun fallsBackSafelyToSingleConnectionWhenRangeUnsupported() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val (engine, _) = createEngine(scope)
            val task = engine.enqueue(
                DownloadTask(
                    url = "http://127.0.0.1:$port/single.bin",
                    filename = "single.bin",
                    directoryPath = tempDir.absolutePath,
                    requestedConnections = 4
                )
            )
            val done = awaitTerminal(engine, task.id)
            assertEquals(DownloadStatus.COMPLETED, done.status)
            assertArrayEquals(payload, File(tempDir, "single.bin").readBytes())
            assertEquals(payloadSha256, FormatUtils.computeSha256(File(tempDir, "single.bin")))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun failsCleanlyOnSha256MismatchWithoutKeepingCorruptFile() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val (engine, _) = createEngine(scope)
            val task = engine.enqueue(
                DownloadTask(
                    url = "http://127.0.0.1:$port/ranged.bin",
                    filename = "badhash.bin",
                    directoryPath = tempDir.absolutePath,
                    requestedConnections = 2,
                    expectedSha256 = "0000000000000000000000000000000000000000000000000000000000000000"
                )
            )
            val done = awaitTerminal(engine, task.id)
            assertEquals(DownloadStatus.FAILED, done.status)
            assertTrue(done.errorMessage?.contains("SHA-256") == true)
            assertTrue(!File(tempDir, "badhash.bin").exists())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun reportsHttp404Cleanly() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val (engine, _) = createEngine(scope)
            val task = engine.enqueue(
                DownloadTask(
                    url = "http://127.0.0.1:$port/missing.bin",
                    filename = "missing.bin",
                    directoryPath = tempDir.absolutePath
                )
            )
            val done = awaitTerminal(engine, task.id)
            assertEquals(DownloadStatus.FAILED, done.status)
            assertTrue(done.errorMessage?.contains("404") == true)
        } finally {
            scope.cancel()
        }
    }

    private class InMemoryPersistence : DownloadPersistence {
        private val seq = AtomicLong(1)
        private val rows = ConcurrentHashMap<Long, DownloadTask>()
        private val segments = ConcurrentHashMap<Long, MutableList<DownloadSegment>>()

        override fun loadAll(): List<DownloadTask> = rows.values.toList()
        override fun insert(task: DownloadTask): Long {
            val id = seq.getAndIncrement()
            rows[id] = task.copy(id = id)
            return id
        }
        override fun update(task: DownloadTask) {
            rows[task.id] = task
        }
        override fun replaceSegments(downloadId: Long, segments: List<DownloadSegment>) {
            this.segments[downloadId] = segments.toMutableList()
        }
        override fun updateSegmentProgress(
            downloadId: Long,
            segmentIndex: Int,
            downloadedBytes: Long,
            completed: Boolean
        ) {
            val list = segments[downloadId] ?: return
            val idx = list.indexOfFirst { it.segmentIndex == segmentIndex }
            if (idx >= 0) {
                list[idx] = list[idx].copy(downloadedBytes = downloadedBytes, completed = completed)
            }
        }
        override fun delete(downloadId: Long) {
            rows.remove(downloadId)
            segments.remove(downloadId)
        }
    }
}
