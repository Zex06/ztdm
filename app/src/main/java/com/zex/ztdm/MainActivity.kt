package com.zex.ztdm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zex.ztdm.data.FormatUtils
import com.zex.ztdm.data.ThemeMode
import com.zex.ztdm.ui.ZtdmScreen
import com.zex.ztdm.ui.ZtdmViewModel
import com.zex.ztdm.ui.theme.ZtdmTheme

class MainActivity : ComponentActivity() {
    private val viewModel: ZtdmViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Transfer still works when notifications are denied. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        handleIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val useDark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(Unit) {
                viewModel.messages.collect { msg ->
                    snackbarHostState.showSnackbar(msg)
                }
            }

            ZtdmTheme(darkTheme = useDark) {
                ZtdmScreen(
                    uiState = uiState,
                    settings = settings,
                    darkTheme = useDark,
                    snackbarHostState = snackbarHostState,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            ACTION_ENQUEUE_DOWNLOAD -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: intent.dataString
                if (!FormatUtils.isValidHttpUrl(url)) return
                viewModel.openAddDialog(
                    url = url.orEmpty(),
                    filename = intent.getStringExtra(EXTRA_FILENAME).orEmpty(),
                    mimeType = intent.getStringExtra(EXTRA_MIME_TYPE) ?: "application/octet-stream",
                    referer = intent.getStringExtra(EXTRA_REFERER),
                    userAgent = intent.getStringExtra(EXTRA_USER_AGENT),
                    sourceApp = intent.getStringExtra(EXTRA_SOURCE_APP),
                    autoProbe = true
                )
            }
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val url = FormatUtils.extractFirstHttpUrl(text) ?: return
                viewModel.openAddDialog(url = url, autoProbe = true)
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val ACTION_ENQUEUE_DOWNLOAD = "com.zex.ztdm.action.ENQUEUE_DOWNLOAD"
        const val EXTRA_URL = "com.zex.ztdm.extra.URL"
        const val EXTRA_FILENAME = "com.zex.ztdm.extra.FILENAME"
        const val EXTRA_MIME_TYPE = "com.zex.ztdm.extra.MIME_TYPE"
        const val EXTRA_REFERER = "com.zex.ztdm.extra.REFERER"
        const val EXTRA_USER_AGENT = "com.zex.ztdm.extra.USER_AGENT"
        const val EXTRA_SOURCE_APP = "com.zex.ztdm.extra.SOURCE_APP"
    }
}
