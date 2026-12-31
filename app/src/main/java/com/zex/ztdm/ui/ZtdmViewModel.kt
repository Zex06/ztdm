package com.zex.ztdm.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zex.ztdm.ZtdmApp
import com.zex.ztdm.data.DownloadFilter
import com.zex.ztdm.data.DownloadPriority
import com.zex.ztdm.data.DownloadStatus
import com.zex.ztdm.data.DownloadTask
import com.zex.ztdm.data.FileCategory
import com.zex.ztdm.data.FormatUtils
import com.zex.ztdm.data.ProbeResult
import com.zex.ztdm.data.ZtdmSettings
import com.zex.ztdm.engine.DownloadForegroundService
import com.zex.ztdm.engine.HttpProbe
import com.zex.ztdm.util.FileActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class AddDownloadDraft(
    val url: String = "",
    val filename: String = "",
    val mimeType: String = "application/octet-stream",
    val referer: String? = null,
    val userAgent: String? = null,
    val sourceApp: String? = null,
    val connections: Int = 4,
    val priority: DownloadPriority = DownloadPriority.NORMAL,
    val expectedSha256: String = "",
    val probeResult: ProbeResult? = null,
    val isProbing: Boolean = false,
    val probeError: String? = null,
    val duplicateTask: DownloadTask? = null
)

data class ZtdmUiState(
    val tasks: List<DownloadTask> = emptyList(),
    val filter: DownloadFilter = DownloadFilter.ALL,
    val categoryFilter: FileCategory = FileCategory.ALL,
    val searchQuery: String = "",
    val showSettings: Boolean = false,
    val addDraft: AddDownloadDraft? = null,
    val selectedDetailTaskId: Long? = null
) {
    val selectedDetailTask: DownloadTask?
        get() = selectedDetailTaskId?.let { id -> tasks.firstOrNull { it.id == id } }

    val filteredTasks: List<DownloadTask>
        get() = tasks.filter { task ->
            val matchesStatus = when (filter) {
                DownloadFilter.ALL -> true
                DownloadFilter.DOWNLOADING -> task.status in setOf(
                    DownloadStatus.PROBING,
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.MERGING
                )
                DownloadFilter.QUEUED -> task.status == DownloadStatus.QUEUED || task.status == DownloadStatus.PAUSED
                DownloadFilter.COMPLETED -> task.status == DownloadStatus.COMPLETED
                DownloadFilter.FAILED -> task.status == DownloadStatus.FAILED || task.status == DownloadStatus.CANCELED
            }
            val matchesCategory = categoryFilter == FileCategory.ALL || task.category == categoryFilter
            val q = searchQuery.trim().lowercase(Locale.US)
            val matchesQuery = q.isEmpty() ||
                task.filename.lowercase(Locale.US).contains(q) ||
                task.url.lowercase(Locale.US).contains(q)
            matchesStatus && matchesCategory && matchesQuery
        }

    val activeCount: Int
        get() = tasks.count {
            it.status in setOf(DownloadStatus.PROBING, DownloadStatus.DOWNLOADING, DownloadStatus.MERGING)
        }

    val queuedCount: Int
        get() = tasks.count { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.PAUSED }

    val completedCount: Int
        get() = tasks.count { it.status == DownloadStatus.COMPLETED }

    val failedCount: Int
        get() = tasks.count { it.status == DownloadStatus.FAILED }

    val aggregateSpeedBytesPerSec: Long
        get() = tasks
            .filter { it.status == DownloadStatus.DOWNLOADING }
            .sumOf { it.speedBytesPerSec }
}

class ZtdmViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ZtdmApp
    private val engine = app.engine
    private val db = app.database
    val settingsStore = app.settingsStore

    val settings: StateFlow<ZtdmSettings> = settingsStore.settings

    private val _uiState = MutableStateFlow(ZtdmUiState(tasks = engine.getAllTasks()))
    val uiState: StateFlow<ZtdmUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            app.tasksFlow.collect { list ->
                _uiState.update { it.copy(tasks = list) }
            }
        }
    }

    fun setFilter(filter: DownloadFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun setCategoryFilter(category: FileCategory) {
        _uiState.update { it.copy(categoryFilter = category) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setShowSettings(show: Boolean) {
        _uiState.update { it.copy(showSettings = show) }
    }

    fun openDetails(taskId: Long) {
        _uiState.update { it.copy(selectedDetailTaskId = taskId) }
    }

    fun closeDetails() {
        _uiState.update { it.copy(selectedDetailTaskId = null) }
    }

    fun openAddDialog(
        url: String = "",
        filename: String = "",
        mimeType: String = "application/octet-stream",
        referer: String? = null,
        userAgent: String? = null,
        sourceApp: String? = null,
        autoProbe: Boolean = false
    ) {
        val dup = if (FormatUtils.isValidHttpUrl(url)) db.findDuplicateByUrl(url) else null
        val draft = AddDownloadDraft(
            url = url,
            filename = filename,
            mimeType = mimeType,
            referer = referer,
            userAgent = userAgent,
            sourceApp = sourceApp,
            connections = settings.value.defaultConnections,
            duplicateTask = dup
        )
        _uiState.update { it.copy(addDraft = draft) }
        if (autoProbe && FormatUtils.isValidHttpUrl(url)) {
            probeDraftUrl()
        }
    }

    fun updateAddDraft(transform: (AddDownloadDraft) -> AddDownloadDraft) {
        _uiState.update { state ->
            val current = state.addDraft ?: return@update state
            state.copy(addDraft = transform(current))
        }
    }

    fun dismissAddDialog() {
        _uiState.update { it.copy(addDraft = null) }
    }

    fun probeDraftUrl() {
        val draft = _uiState.value.addDraft ?: return
        val url = draft.url.trim()
        if (!FormatUtils.isValidHttpUrl(url)) {
            updateAddDraft { it.copy(probeError = "Enter a valid HTTP or HTTPS URL") }
            return
        }
        val dup = db.findDuplicateByUrl(url)
        updateAddDraft { it.copy(isProbing = true, probeError = null, duplicateTask = dup) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { HttpProbe.probe(url, draft.referer, draft.userAgent) }
            }
            result.onSuccess { probe ->
                val guessedName = probe.suggestedFilename
                    ?: draft.filename.takeIf { it.isNotBlank() }
                    ?: FormatUtils.extractFilenameFromUrl(probe.finalUrl, mimeType = probe.mimeType)
                updateAddDraft {
                    it.copy(
                        isProbing = false,
                        probeResult = probe,
                        filename = guessedName,
                        mimeType = probe.mimeType,
                        probeError = when {
                            probe.requiresAuth -> "Server requires authentication (HTTP 401)."
                            probe.statusCode >= 400 -> "Server responded with HTTP ${probe.statusCode}."
                            else -> null
                        }
                    )
                }
            }.onFailure { err ->
                updateAddDraft {
                    it.copy(
                        isProbing = false,
                        probeError = err.message ?: "Could not reach the server."
                    )
                }
            }
        }
    }

    fun startDraftDownload(startImmediately: Boolean = true) {
        val draft = _uiState.value.addDraft ?: return
        val url = draft.url.trim()
        if (!FormatUtils.isValidHttpUrl(url)) {
            updateAddDraft { it.copy(probeError = "Enter a valid HTTP or HTTPS URL") }
            return
        }

        val targetDir = resolveOutputDirectory()
        val rawName = draft.filename.trim().ifBlank {
            draft.probeResult?.suggestedFilename
                ?: FormatUtils.extractFilenameFromUrl(url, mimeType = draft.mimeType)
        }
        val uniqueName = FormatUtils.deduplicateFilename(targetDir, rawName)
        val mime = draft.probeResult?.mimeType?.ifBlank { draft.mimeType } ?: draft.mimeType

        val task = DownloadTask(
            url = url,
            finalUrl = draft.probeResult?.finalUrl ?: url,
            filename = uniqueName,
            directoryPath = targetDir.absolutePath,
            mimeType = mime,
            category = FormatUtils.detectCategory(uniqueName, mime),
            totalBytes = draft.probeResult?.totalBytes ?: -1L,
            supportsRange = draft.probeResult?.supportsRange ?: false,
            requestedConnections = draft.connections.coerceIn(1, 16),
            priority = draft.priority,
            eTag = draft.probeResult?.eTag,
            lastModified = draft.probeResult?.lastModified,
            referer = draft.referer,
            userAgent = draft.userAgent,
            sourceApp = draft.sourceApp,
            expectedSha256 = draft.expectedSha256.trim().takeIf { it.isNotEmpty() },
            status = if (startImmediately) DownloadStatus.QUEUED else DownloadStatus.PAUSED
        )

        _uiState.update { it.copy(addDraft = null) }
        viewModelScope.launch {
            engine.enqueue(task, startImmediately = startImmediately)
            if (startImmediately) {
                DownloadForegroundService.ensureStarted(app)
                _messages.tryEmit("Queued $uniqueName")
            } else {
                _messages.tryEmit("Saved $uniqueName to queue")
            }
        }
    }

    fun pause(taskId: Long) {
        viewModelScope.launch { engine.pause(taskId) }
    }

    fun resume(taskId: Long) {
        viewModelScope.launch {
            engine.resumeOrStart(taskId)
            DownloadForegroundService.ensureStarted(app)
        }
    }

    fun pauseAll() {
        viewModelScope.launch {
            engine.pauseAll()
            _messages.tryEmit("Paused active downloads")
        }
    }

    fun delete(taskId: Long, deleteFile: Boolean) {
        if (_uiState.value.selectedDetailTaskId == taskId) {
            closeDetails()
        }
        viewModelScope.launch {
            engine.cancelAndDelete(taskId, deleteFile)
            _messages.tryEmit(if (deleteFile) "Removed task and deleted file" else "Removed task")
        }
    }

    fun openFile(task: DownloadTask) {
        FileActions.openFile(app, task).onFailure { err ->
            _messages.tryEmit(err.message ?: "No app available to open this file")
        }
    }

    fun shareFile(task: DownloadTask) {
        FileActions.shareFile(app, task).onFailure { err ->
            _messages.tryEmit(err.message ?: "Could not share this file")
        }
    }

    fun updateSettings(transform: (ZtdmSettings) -> ZtdmSettings) {
        settingsStore.update(transform)
    }

    fun currentOutputDirectoryLabel(): String {
        return settings.value.customDownloadDirectory?.let { File(it).name.ifBlank { it } }
            ?: settings.value.downloadDirectoryLabel
    }

    private fun resolveOutputDirectory(): File {
        val custom = settings.value.customDownloadDirectory
        if (!custom.isNullOrBlank()) {
            val dir = File(custom)
            if (dir.exists() || dir.mkdirs()) return dir
        }
        return FileActions.defaultDownloadDirectory(app)
    }
}
