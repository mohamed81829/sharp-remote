package com.mohamed.tvhelper

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import org.json.JSONObject

/**
 * Downloads an APK to the TV's Downloads folder via DownloadManager and,
 * when it finishes, opens the system installer. Mohamed confirms the
 * install on the TV — there is no silent install path.
 * Only allowlisted HTTPS hosts (see HelperCore) and .apk files.
 */
object Downloader {

    @Volatile var lastDownloadId: Long = -1L
    @Volatile var lastFileName: String = ""

    fun start(context: Context, rawUrl: String): Pair<Boolean, String> {
        if (!HelperCore.isAllowedUrl(rawUrl)) return false to "download host not allowlisted"
        val uri = Uri.parse(rawUrl)
        val fileName = uri.lastPathSegment?.takeIf { it.endsWith(".apk", ignoreCase = true) }
            ?: return false to "download url must end with .apk"
        return try {
            val request = DownloadManager.Request(uri)
                .setTitle(fileName)
                .setDescription("مساعد الشاشة بيحمّل $fileName")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            lastDownloadId = dm.enqueue(request)
            lastFileName = fileName
            true to "downloading $fileName to Downloads"
        } catch (e: Exception) {
            false to "download failed to start: ${e.message}"
        }
    }

    /** Status of the last download, for GET /result and /info. */
    fun status(context: Context): JSONObject {
        val out = JSONObject().put("file", lastFileName).put("id", lastDownloadId)
        if (lastDownloadId < 0) return out.put("state", "none")
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        var cursor: Cursor? = null
        try {
            cursor = dm.query(DownloadManager.Query().setFilterById(lastDownloadId))
            if (cursor != null && cursor.moveToFirst()) {
                val state = cursor.getInt(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                )
                out.put(
                    "state", when (state) {
                        DownloadManager.STATUS_SUCCESSFUL -> "complete"
                        DownloadManager.STATUS_RUNNING -> "running"
                        DownloadManager.STATUS_PENDING -> "pending"
                        DownloadManager.STATUS_PAUSED -> "paused"
                        DownloadManager.STATUS_FAILED -> "failed"
                        else -> "unknown"
                    }
                )
                val done = cursor.getLong(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                )
                val total = cursor.getLong(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                )
                out.put("bytesDownloaded", done).put("bytesTotal", total)
            } else {
                out.put("state", "unknown")
            }
        } catch (_: Exception) {
            out.put("state", "unknown")
        } finally {
            cursor?.close()
        }
        return out
    }

    /**
     * Called when DownloadManager reports completion: open the system
     * installer for the downloaded APK. Mohamed taps Install himself.
     */
    fun promptInstall(context: Context, downloadId: Long) {
        if (downloadId != lastDownloadId) return
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri: Uri = dm.getUriForDownloadedFile(downloadId) ?: run {
            ResultStore.record(false, "download", "downloaded file uri missing")
            return
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(intent)
            ResultStore.record(true, "download", "downloaded $lastFileName; install prompt opened")
        } catch (e: Exception) {
            ResultStore.record(false, "download", "install prompt failed: ${e.message}")
        }
    }
}
