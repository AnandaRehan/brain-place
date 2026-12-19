package com.ehan.brainplace.data.download

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import java.io.File

enum class DownloadPhase { PENDING, RUNNING, PAUSED, SUCCESSFUL, FAILED, MISSING }

data class DownloadState(
    val phase: DownloadPhase,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = -1,
)

/** Thin wrapper around the system DownloadManager (handles notifications and background). */
class ModelDownloadManager(private val context: Context) {
    private val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    /** App-specific external downloads directory; no storage permission is needed. */
    val modelsDir: File
        get() = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "models").also { it.mkdirs() }

    fun fileFor(fileName: String): File = File(modelsDir, fileName)

    fun enqueue(url: String, fileName: String, title: String): Long {
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(title)
            .setDescription("Brain Place")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setMimeType("application/octet-stream")
        return manager.enqueue(request)
    }

    fun cancel(downloadId: Long) {
        runCatching { manager.remove(downloadId) }
    }

    fun query(downloadId: Long): DownloadState? {
        var cursor: Cursor? = null
        return try {
            cursor = manager.query(DownloadManager.Query().setFilterById(downloadId))
            if (cursor == null || !cursor.moveToFirst()) return null
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val downloaded = cursor.getLong(
                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
            ).coerceAtLeast(0)
            val total = cursor.getLong(
                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES),
            )
            val phase = when (status) {
                DownloadManager.STATUS_PENDING -> DownloadPhase.PENDING
                DownloadManager.STATUS_RUNNING -> DownloadPhase.RUNNING
                DownloadManager.STATUS_PAUSED -> DownloadPhase.PAUSED
                DownloadManager.STATUS_SUCCESSFUL -> DownloadPhase.SUCCESSFUL
                DownloadManager.STATUS_FAILED -> DownloadPhase.FAILED
                else -> DownloadPhase.MISSING
            }
            DownloadState(phase, downloaded, total)
        } catch (_: Exception) {
            null
        } finally {
            cursor?.close()
        }
    }

    companion object {
        private val SUPPORTED_EXTENSIONS = listOf(".gguf", ".litertlm")

        /** Extracts a safe .gguf or .litertlm filename from a direct download URL. */
        fun fileNameFromUrl(rawUrl: String): String? {
            val normalized = normalizeHuggingFaceUrl(rawUrl.trim())
            val decoded = try {
                java.net.URI(normalized).path
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            } ?: return null
            if (SUPPORTED_EXTENSIONS.none { decoded.endsWith(it, ignoreCase = true) }) return null
            return sanitizeFileName(decoded)
        }

        /** Direct links on Hugging Face use /resolve/; accept pasted /blob/ links too. */
        fun normalizeHuggingFaceUrl(url: String): String {
            if (url.contains("huggingface.co/") && url.contains("/blob/")) {
                return url.replace("/blob/", "/resolve/")
            }
            return url
        }

        fun sanitizeFileName(name: String): String {
            val cleaned = name.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('.', '_')
            val base = cleaned.ifBlank { "model.gguf" }
            return if (SUPPORTED_EXTENSIONS.any { base.endsWith(it, ignoreCase = true) }) {
                base
            } else {
                "$base.gguf"
            }
        }

        fun uniqueFileName(desired: String, exists: (String) -> Boolean): String {
            if (!exists(desired)) return desired
            val dot = desired.lastIndexOf('.')
            val stem = if (dot > 0) desired.substring(0, dot) else desired
            val extension = if (dot > 0) desired.substring(dot) else ".gguf"
            var index = 1
            while (true) {
                val candidate = "${stem}_$index$extension"
                if (!exists(candidate)) return candidate
                index++
            }
        }
    }
}
