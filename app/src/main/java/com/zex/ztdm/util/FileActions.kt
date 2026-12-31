package com.zex.ztdm.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import com.zex.ztdm.data.DownloadTask
import java.io.File

object FileActions {
    fun defaultDownloadDirectory(context: Context): File {
        val external = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val target = external ?: File(context.filesDir, "downloads")
        if (!target.exists()) target.mkdirs()
        return target
    }

    fun publicDownloadsDirectory(): File {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun fileFor(task: DownloadTask): File = File(task.directoryPath, task.filename)

    fun uriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun openFile(context: Context, task: DownloadTask): Result<Unit> {
        val file = fileFor(task)
        if (!file.exists()) {
            return Result.failure(IllegalStateException("File no longer exists on storage"))
        }
        return runCatching {
            val uri = uriForFile(context, file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, task.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open ${task.filename}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    fun shareFile(context: Context, task: DownloadTask): Result<Unit> {
        val file = fileFor(task)
        if (!file.exists()) {
            return Result.failure(IllegalStateException("File no longer exists on storage"))
        }
        return runCatching {
            val uri = uriForFile(context, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = task.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${task.filename}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
}
