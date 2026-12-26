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
    @Volatile var expectedSha256: String = ""
    @Volatile var shaVerified: Boolean = false

    fun start(context: Context, rawUrl: String, sha256: String = ""): Pair<Boolean, String> {
        if (!HelperCore.isOfficialApkUrl(rawUrl)) {
            return false to "download host not official/allowlisted"
        }
        if (sha256.isNotEmpty() && !sha256.matches(Regex("^[a-fA-F0-9]{64}$"))) {
            return false to "bad sha256"
        }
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
            expectedSha256 = sha256.lowercase()
            shaVerified = false
            true to "downloading $fileName to Downloads" +
                if (sha256.isNotEmpty()) " (sha256 will be verified)" else ""
        } catch (e: Exception) {
            false to "download failed to start: ${e.message}"
        }
    }

    /** Status of the last download, for GET /result and /info. */
    fun status(context: Context): JSONObject {
        val out = JSONObject().put("file", lastFileName).put("id", lastDownloadId)
            .put("expectedSha256", expectedSha256).put("shaVerified", shaVerified)
            .put("canInstall", context.packageManager.canRequestPackageInstalls())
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

    /** Re-open the install prompt for the last verified download. */
    fun installLast(context: Context): Pair<Boolean, String> {
        if (lastDownloadId < 0) return false to "no download yet"
        val state = status(context).optString("state")
        if (state != "complete") return false to "download not complete: $state"
        if (expectedSha256.isNotEmpty() && !shaVerified) {
            // Verify now in case the completion broadcast was missed.
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val uri = dm.getUriForDownloadedFile(lastDownloadId)
                ?: return false to "downloaded file uri missing"
            shaVerified = sha256Of(context, uri).equals(expectedSha256, ignoreCase = true)
            if (!shaVerified) return false to "SHA-256 mismatch; install blocked"
        }
        promptInstall(context, lastDownloadId)
        return true to "install prompt opened for $lastFileName; confirm on TV"
    }

    fun sha256Of(context: Context, uri: Uri): String = try {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    } catch (_: Exception) {
        ""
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
        if (expectedSha256.isNotEmpty()) {
            val actual = sha256Of(context, uri)
            shaVerified = actual.equals(expectedSha256, ignoreCase = true)
            if (!shaVerified) {
                ResultStore.record(
                    false, "download",
                    "SHA-256 mismatch for $lastFileName; install blocked"
                )
                return
            }
        } else {
            shaVerified = true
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
