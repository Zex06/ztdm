package com.zex.ztdm

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.zex.ztdm.data.DownloadSegment
import com.zex.ztdm.data.DownloadTask
import com.zex.ztdm.data.ZtdmDatabase
import com.zex.ztdm.data.ZtdmSettingsStore
import com.zex.ztdm.engine.DownloadEngine
import com.zex.ztdm.engine.DownloadEngineListener
import com.zex.ztdm.engine.DownloadPersistence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ZtdmApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: ZtdmDatabase
        private set
    lateinit var settingsStore: ZtdmSettingsStore
        private set
    lateinit var engine: DownloadEngine
        private set

    private val _tasksFlow = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasksFlow: StateFlow<List<DownloadTask>> = _tasksFlow.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        database = ZtdmDatabase(this)
        settingsStore = ZtdmSettingsStore(this)

        val persistence = object : DownloadPersistence {
            override fun loadAll(): List<DownloadTask> = database.getAllDownloads()
            override fun insert(task: DownloadTask): Long = database.insertDownload(task)
            override fun update(task: DownloadTask) = database.updateDownload(task)
            override fun replaceSegments(downloadId: Long, segments: List<DownloadSegment>) =
                database.replaceSegments(downloadId, segments)
            override fun updateSegmentProgress(
                downloadId: Long,
                segmentIndex: Int,
                downloadedBytes: Long,
                completed: Boolean
            ) = database.updateSegmentProgress(downloadId, segmentIndex, downloadedBytes, completed)
            override fun delete(downloadId: Long) = database.deleteDownload(downloadId)
        }

        engine = DownloadEngine(
            persistence = persistence,
            scope = appScope,
            listener = object : DownloadEngineListener {
                override fun onTasksUpdated(tasks: List<DownloadTask>) {
                    _tasksFlow.value = tasks
                }
            },
            maxConcurrentProvider = { settingsStore.settings.value.maxConcurrentDownloads },
            autoRetryProvider = {
                val s = settingsStore.settings.value
                s.autoRetryEnabled to s.maxRetries
            },
            networkAllowedProvider = { isNetworkAllowed() }
        )
    }

    private fun isNetworkAllowed(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        val connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!connected) return false
        if (settingsStore.settings.value.wifiOnly) {
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
        return true
    }
}
