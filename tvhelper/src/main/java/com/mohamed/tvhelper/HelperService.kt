package com.mohamed.tvhelper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.app.DownloadManager
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.StatFs
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * LAN HTTP control + results for the TV helper.
 *
 * The remote protocol (Android TV Remote v2) is one-way: the phone never
 * learns whether an app actually opened. This service closes the loop on
 * the home network:
 *
 *   GET  /ping                     -> {"ok":true}            (no token)
 *   GET  /info                     -> model, Android, storage, download
 *   GET  /apps                     -> [{label, package, activity}]
 *   GET  /channels                 -> TvContract channels (id/name/number/input)
 *   GET  /result                   -> last command outcome + download state
 *   GET  /check                    -> canInstall, download state, SHA state
 *   GET  /screenshot               -> JPEG of the TV screen (needs the
 *                                     accessibility service enabled once
 *                                     by Mohamed; 503 until then)
 *   GET  /command?type=&arg=       -> run a command, returns its result
 *   POST /command {"type","arg"}   -> same, JSON body
 *
 * Command types: start (canonical app name), app/label, pkg, settings,
 * browse/url (allowlisted https), search/details/play (Play Store first),
 * sources (unknown-sources screen), download (official .apk only, optional
 * sha256 verified before the install prompt), check, install (re-open the
 * install prompt; Mohamed confirms).
 *
 * Every endpoint except /ping needs the pairing token shown on the TV
 * screen, as header X-Token or ?token=. The server binds the LAN only in
 * practice (home Wi-Fi); never port-forward it.
 */
class HelperService : Service() {

    @Volatile private var running = false
    private var server: ServerSocket? = null

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id >= 0) Downloader.promptInstall(context, id)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, buildNotification())
        registerReceiver(
            downloadReceiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            Context.RECEIVER_EXPORTED
        )
        running = true
        thread(name = "tvhelper-http", isDaemon = true) { serve() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int =
        START_STICKY

    override fun onDestroy() {
        running = false
        try { unregisterReceiver(downloadReceiver) } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "مساعد الشاشة", NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("مساعد الشاشة شغّال")
            .setContentText("بيستقبل أوامر الريموت على الشبكة المحلية")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()
    }

    private fun serve() {
        try {
            server = ServerSocket(PORT)
            while (running) {
                val socket = try {
                    server?.accept() ?: break
                } catch (_: Exception) {
                    break
                }
                thread(isDaemon = true) { handle(socket) }
            }
        } catch (_: Exception) {
            // Port busy (another instance): the sticky service stays up for
            // download prompts; HTTP simply is not served twice.
        }
    }

    private fun handle(socket: Socket) {
        try {
            socket.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), "UTF-8"))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val target = parts[1]

            var contentLength = 0
            var tokenHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val lower = line.lowercase()
                if (lower.startsWith("content-length:")) {
                    contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                } else if (lower.startsWith("x-token:")) {
                    tokenHeader = line.substringAfter(':').trim()
                }
            }
            val body = if (contentLength in 1..65536) {
                val buf = CharArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = reader.read(buf, read, contentLength - read)
                    if (n < 0) break
                    read += n
                }
                String(buf, 0, read)
            } else ""

            val path = target.substringBefore('?')
            val query = parseQuery(target.substringAfter('?', ""))
            val token = tokenHeader ?: query["token"]
            val authorized = token != null && token == HelperToken.get(this)

            val out = socket.getOutputStream()
            if (path == "/screenshot") {
                // Binary route, same token rule as everything but /ping.
                if (!authorized) {
                    writeJson(out, 401, JSONObject().put("ok", false).put("error", "bad token"))
                } else when (val shot = ScreenshotService.capture()) {
                    is ScreenshotService.Companion.Result.Ok -> {
                        val head = "HTTP/1.1 200\r\nContent-Type: image/jpeg\r\n" +
                            "Content-Length: ${shot.jpeg.size}\r\nConnection: close\r\n\r\n"
                        out.write(head.toByteArray(Charsets.UTF_8))
                        out.write(shot.jpeg)
                    }
                    is ScreenshotService.Companion.Result.Failed -> writeJson(
                        out,
                        if (shot.error == "accessibility_not_enabled") 503 else 422,
                        JSONObject().put("ok", false)
                            .put("error", shot.error).put("detail", shot.detail)
                    )
                }
                out.flush()
                return
            }
            val (code, json) = route(method, path, query, body, authorized)
            writeJson(out, code, json)
            out.flush()
        } catch (_: Exception) {
            // One bad request must not kill the server.
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun writeJson(out: java.io.OutputStream, code: Int, json: JSONObject) {
        val payload = json.toString().toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code\r\nContent-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.UTF_8))
        out.write(payload)
    }

    private fun route(
        method: String, path: String, query: Map<String, String>,
        body: String, authorized: Boolean
    ): Pair<Int, JSONObject> {
        if (path == "/ping") return 200 to JSONObject().put("ok", true).put("service", "tvhelper")
        if (!authorized) return 401 to JSONObject().put("ok", false).put("error", "bad token")
        return when (path) {
            "/info" -> 200 to info()
            "/apps" -> 200 to JSONObject().put("ok", true).put("apps", appsJson())
            "/channels" -> {
                val json = ChannelStore.channelsJson(this)
                (if (json.optBoolean("ok")) 200 else 422) to json
            }
            "/result" -> 200 to JSONObject()
                .put("ok", true)
                .put("result", ResultStore.last)
                .put("download", Downloader.status(this))
            "/check" -> 200 to JSONObject()
                .put("ok", true)
                .put("detail", HelperCore.checkDetail(this))
                .put("download", Downloader.status(this))
                .put("result", ResultStore.last)
            "/command" -> {
                var type = query["type"].orEmpty()
                var arg = query["arg"].orEmpty()
                var sha256 = query["sha256"].orEmpty()
                if (method == "POST" && body.isNotEmpty()) {
                    try {
                        val json = JSONObject(body)
                        type = json.optString("type", type)
                        arg = json.optString("arg", arg)
                        sha256 = json.optString("sha256", sha256)
                    } catch (_: Exception) {
                        return 400 to JSONObject().put("ok", false).put("error", "bad json")
                    }
                }
                if (type.isEmpty()) {
                    400 to JSONObject().put("ok", false).put("error", "missing type")
                } else {
                    val (ok, detail) = HelperCore.execute(this, type, arg, sha256)
                    (if (ok) 200 else 422) to JSONObject()
                        .put("ok", ok).put("detail", detail).put("result", ResultStore.last)
                }
            }
            else -> 404 to JSONObject().put("ok", false).put("error", "unknown path")
        }
    }

    private fun info(): JSONObject {
        val stat = StatFs(Environment.getDataDirectory().path)
        return JSONObject()
            .put("ok", true)
            .put("model", Build.MODEL)
            .put("manufacturer", Build.MANUFACTURER)
            .put("android", Build.VERSION.RELEASE)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("helperVersion", "1.7")
            .put("voiceAvailable", try {
                android.speech.SpeechRecognizer.isRecognitionAvailable(this)
            } catch (_: Exception) { false })
            .put("voiceServices", try {
                JSONArray(packageManager.queryIntentServices(
                    Intent("android.speech.RecognitionService"), 0
                ).map { it.serviceInfo.packageName })
            } catch (_: Exception) { JSONArray() })
            .put("microphoneInput", try {
                val audio = getSystemService(AUDIO_SERVICE)
                    as? android.media.AudioManager
                audio?.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS)
                    ?.any { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC ||
                        it.type == android.media.AudioDeviceInfo.TYPE_USB_DEVICE ||
                        it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO } == true
            } catch (_: Exception) { false })
            .put("channelsAvailable", try {
                val read = ChannelStore.read(this)
                read.error == null && read.channels.isNotEmpty()
            } catch (_: Exception) { false })
            .put("screenshotReady", ScreenshotService.isReady)
            .put("ip", localIp())
            .put("port", PORT)
            .put("storageTotalBytes", stat.totalBytes)
            .put("storageFreeBytes", stat.availableBytes)
            .put("download", Downloader.status(this))
            .put("result", ResultStore.last)
    }

    private fun appsJson(): JSONArray {
        val array = JSONArray()
        for (app in AppLauncher.installedApps(this).sortedBy { it.label.lowercase() }) {
            array.put(
                JSONObject()
                    .put("label", app.label)
                    .put("package", app.packageName)
                    .put("activity", app.activity)
            )
        }
        return array
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        return raw.split('&').mapNotNull { pair ->
            val key = pair.substringBefore('=')
            if (key.isEmpty()) null
            else key to URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
        }.toMap()
    }

    companion object {
        const val PORT = 8765
        private const val CHANNEL_ID = "tvhelper"
        private const val NOTIFICATION_ID = 1

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, HelperService::class.java))
            } catch (_: Exception) {
                try {
                    context.startService(Intent(context, HelperService::class.java))
                } catch (_: Exception) {
                }
            }
        }

        fun localIp(): String {
            try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces.hasMoreElements()) {
                    val addresses = interfaces.nextElement().inetAddresses
                    while (addresses.hasMoreElements()) {
                        val address = addresses.nextElement()
                        if (!address.isLoopbackAddress && address is Inet4Address) {
                            return address.hostAddress ?: ""
                        }
                    }
                }
            } catch (_: Exception) {
            }
            return ""
        }
    }
}
