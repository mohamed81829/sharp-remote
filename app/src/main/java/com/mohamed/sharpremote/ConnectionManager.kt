package com.mohamed.sharpremote

import android.content.Context
import com.mohamed.sharpremote.tv.CertStore
import com.mohamed.sharpremote.tv.LinkState
import com.mohamed.sharpremote.tv.RemoteClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * App-scoped owner of the single TV connection.
 *
 * Why this exists: deep-link commands used to open MainActivity, and with
 * singleTop a background task got a *second* activity + ViewModel, whose
 * init opened a *second* RemoteClient to the TV. Android TV Remote serves
 * one client, so the two connections kicked each other and commands were
 * lost ("opening the remote loses the connection").
 *
 * Now commands arrive through a no-UI CommandActivity and land here. There
 * is exactly one client no matter how often activities come and go, a lost
 * socket reconnects automatically with backoff, and commands queue until
 * the link is READY (with an expiry so a stale POWER never fires late).
 */
object ConnectionManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val runMutex = Mutex()

    private lateinit var appContext: Context
    private val store: CertStore by lazy { CertStore(appContext) }
    private val prefs by lazy {
        appContext.getSharedPreferences("remote", Context.MODE_PRIVATE)
    }

    private val _link = MutableStateFlow(LinkState.IDLE)
    val link: StateFlow<LinkState> = _link.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    @Volatile private var host: String? = null
    @Volatile private var client: RemoteClient? = null
    @Volatile private var generation = 0
    @Volatile private var userStopped = true
    private var reconnectJob: Job? = null
    private var attempt = 0

    private data class Queued(val cmd: MuseCommand, val expiresAt: Long)
    private val queue = ArrayDeque<Queued>()

    fun init(context: Context) {
        synchronized(lock) {
            if (::appContext.isInitialized) return
            appContext = context.applicationContext
            host = prefs.getString("host", null)
        }
    }

    fun savedHost(): String? {
        if (!::appContext.isInitialized) return null
        return host ?: prefs.getString("host", null).also { host = it }
    }

    /** After successful pairing: remember the TV and connect right away. */
    fun setHostAndConnect(newHost: String) {
        synchronized(lock) {
            host = newHost
            prefs.edit().putString("host", newHost).apply()
            userStopped = false
            attempt = 0
        }
        forceReconnect()
    }

    /** Connect if not already connecting/ready. Safe to call repeatedly. */
    fun ensureConnected() {
        val h = host ?: savedHost() ?: return
        synchronized(lock) {
            userStopped = false
            if (_link.value == LinkState.READY || _link.value == LinkState.CONNECTING) return
            reconnectJob?.cancel()
            reconnectJob = null
        }
        startClient(h)
    }

    /** User explicitly left the remote screen / started pairing elsewhere. */
    fun stop() {
        synchronized(lock) {
            userStopped = true
            reconnectJob?.cancel()
            reconnectJob = null
            generation++
            client?.close()
            client = null
            queue.clear()
            _link.value = LinkState.IDLE
            _message.value = null
        }
    }

    private fun forceReconnect() {
        val h = host ?: return
        synchronized(lock) {
            reconnectJob?.cancel()
            reconnectJob = null
            generation++
            client?.close()
            client = null
            _link.value = LinkState.IDLE
        }
        startClient(h)
    }

    private fun startClient(h: String) {
        val gen: Int
        synchronized(lock) {
            if (_link.value == LinkState.READY || _link.value == LinkState.CONNECTING) return
            client?.close()
            client = null
            gen = ++generation
            _link.value = LinkState.CONNECTING
            _message.value = null
        }
        scope.launch {
            val c = RemoteClient(store) { state, msg -> onClientState(gen, state, msg) }
            synchronized(lock) {
                if (gen != generation) {
                    c.close()
                    return@launch
                }
                client = c
            }
            c.run(h)
            synchronized(lock) {
                if (gen == generation && client === c) client = null
            }
        }
    }

    private fun onClientState(gen: Int, state: LinkState, msg: String?) {
        synchronized(lock) {
            if (gen != generation) return
            _link.value = state
            if (msg != null) _message.value = msg
            when (state) {
                LinkState.READY -> {
                    attempt = 0
                    reconnectJob?.cancel()
                    reconnectJob = null
                    _message.value = null
                }
                LinkState.CLOSED, LinkState.FAILED -> scheduleReconnectLocked()
                else -> Unit // NEEDS_PAIRING: wait for the user, never loop
            }
        }
        if (state == LinkState.READY) flushQueue()
    }

    /** Caller must hold [lock]. Backoff 1s, 2s, 4s … capped at 30s. */
    private fun scheduleReconnectLocked() {
        if (userStopped || host == null) return
        if (reconnectJob?.isActive == true) return
        val waitMs = minOf(30_000L, 1_000L shl minOf(attempt, 5))
        attempt++
        reconnectJob = scope.launch {
            delay(waitMs)
            synchronized(lock) { reconnectJob = null }
            if (!userStopped) ensureConnected()
        }
    }

    // ---------- commands ----------
    fun executeCommand(cmd: MuseCommand) {
        if (cmd is MuseCommand.SaveChannel) {
            val map = ChannelMap.decode(prefs.getString("channelMap", null)).toMutableMap()
            map[ChannelMap.normalize(cmd.name)] = cmd.number
            prefs.edit().putString("channelMap", ChannelMap.encode(map)).apply()
            _notice.value = "اتحفظت ${cmd.name} على رقم ${cmd.number} ✅"
            return
        }
        if (cmd is MuseCommand.HelperToken) {
            prefs.edit().putString("helperToken", cmd.token).apply()
            _notice.value = "اتحفظ توكن مساعد الشاشة ✅"
            return
        }
        if (cmd is MuseCommand.Screenshot) {
            // LAN HTTP to the helper; does not need the remote link.
            fetchScreenshot()
            return
        }
        if (savedHost() == null) {
            _notice.value = "أمر Muse وصل، بس الشاشة لسه مش مربوطة. اربطها الأول."
            return
        }
        if (_link.value == LinkState.READY && client?.isReady() == true) {
            runCommand(cmd)
        } else {
            enqueue(cmd)
            _notice.value = MuseCommands.describe(cmd) + " — بيتصل بالشاشة…"
            ensureConnected()
        }
    }

    fun rejectCommand() {
        _notice.value = "أمر غير معروف — اترفض."
    }

    private fun enqueue(cmd: MuseCommand) {
        synchronized(lock) {
            while (queue.size >= MAX_QUEUED) queue.removeFirst()
            queue.addLast(Queued(cmd, System.currentTimeMillis() + QUEUE_TTL_MS))
        }
    }

    private fun flushQueue() {
        while (true) {
            val next = synchronized(lock) {
                var q: Queued? = null
                while (queue.isNotEmpty()) {
                    val head = queue.removeFirst()
                    if (head.expiresAt >= System.currentTimeMillis()) {
                        q = head
                        break
                    } // expired: drop it, a late command is worse than none
                }
                q
            } ?: return
            runCommand(next.cmd)
        }
    }

    private fun ready(): Boolean =
        _link.value == LinkState.READY && client?.isReady() == true

    /**
     * Runs one command, serialized. If the link drops mid-command, the
     * remaining part is re-queued and executed after reconnect instead of
     * being silently lost.
     */
    private fun runCommand(cmd: MuseCommand) {
        _notice.value = MuseCommands.describe(cmd)
        scope.launch {
            runMutex.withLock {
                when (cmd) {
                    is MuseCommand.Key -> {
                        var remaining = cmd.repeat
                        while (remaining > 0) {
                            if (!ready()) {
                                enqueue(MuseCommand.Key(cmd.code, remaining))
                                ensureConnected()
                                return@withLock
                            }
                            client?.sendKey(cmd.code)
                            remaining--
                            if (remaining > 0) delay(250)
                        }
                    }
                    is MuseCommand.Open -> {
                        // Single tvhelper:// link; the helper app on the TV
                        // resolves the name to the installed app by label.
                        if (!ready()) {
                            enqueue(cmd)
                            ensureConnected()
                            return@withLock
                        }
                        client?.openLink(cmd.url)
                        queryHelperResult(cmd.label)
                    }
                    is MuseCommand.LiveTv -> {
                        // KEYCODE_TV (170) first. No feedback channel exists,
                        // so follow with the SOURCE menu + OK fallback that
                        // worked on this TV: if KEYCODE_TV already landed on
                        // Live TV, the source menu highlights Live TV and OK
                        // simply re-selects it.
                        val steps = listOf(
                            android.view.KeyEvent.KEYCODE_TV to 2000L,
                            android.view.KeyEvent.KEYCODE_TV_INPUT to 900L,
                            android.view.KeyEvent.KEYCODE_DPAD_CENTER to 0L
                        )
                        for ((i, step) in steps.withIndex()) {
                            if (!ready()) {
                                enqueue(
                                    MuseCommand.Sequence(steps.drop(i).map { it.first })
                                )
                                ensureConnected()
                                return@withLock
                            }
                            client?.sendKey(step.first)
                            if (step.second > 0) delay(step.second)
                        }
                    }
                    is MuseCommand.HelperToken, is MuseCommand.SaveChannel,
                    is MuseCommand.Screenshot -> Unit
                    is MuseCommand.ChannelByName -> {
                        val number = ChannelMap.decode(prefs.getString("channelMap", null))[
                            ChannelMap.normalize(cmd.name)]
                        if (number == null) {
                            // No learned number: TvContract fallback on the
                            // helper (empty on this Sharp, shows why clearly).
                            if (!ready()) { enqueue(cmd); ensureConnected(); return@withLock }
                            client?.openLink("tvhelper://channel/" +
                                android.net.Uri.encode(cmd.name))
                            _notice.value = "لسه معرفش رقم ${cmd.name}. قولي رقمها أحفظه."
                            queryHelperResult("قناة: ${cmd.name}")
                        } else {
                            if (!ready()) { enqueue(cmd); ensureConnected(); return@withLock }
                            client?.openLink("tvhelper://openlabel/Live%20TV")
                            delay(2500)
                            for (code in ChannelMap.digitKeys(number)) {
                                if (!ready()) { enqueue(cmd); ensureConnected(); return@withLock }
                                client?.sendKey(code); delay(350)
                            }
                            client?.sendKey(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
                            _notice.value = "بعت ${cmd.name} رقم $number — أكدلي من الشاشة"
                        }
                    }
                    is MuseCommand.Sequence -> {
                        for ((i, code) in cmd.keys.withIndex()) {
                            if (!ready()) {
                                enqueue(MuseCommand.Sequence(cmd.keys.drop(i)))
                                ensureConnected()
                                return@withLock
                            }
                            client?.sendKey(code)
                            delay(350)
                        }
                    }
                }
            }
        }
    }

    /**
     * Screenshot flow: GET /screenshot from the TV helper (token header),
     * save the JPEG to Pictures/SharpRemote, then open the share sheet so
     * Mohamed can send it to Muse in one tap. There is no API that drops
     * an image straight into the Muse conversation, so the share sheet
     * (or attaching from the gallery) is the honest last step.
     */
    private fun fetchScreenshot() {
        val tvHost = savedHost()
        val token = prefs.getString("helperToken", null)
        if (tvHost == null) {
            _notice.value = "الشاشة لسه مش مربوطة. اربطها الأول."
            return
        }
        if (token == null) {
            _notice.value = "توكن مساعد الشاشة مش محفوظ. ابعته لـ Muse مرة واحدة."
            return
        }
        _notice.value = "بطلب صورة من الشاشة…"
        scope.launch {
            try {
                val conn = java.net.URL("http://$tvHost:8765/screenshot")
                    .openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 4000
                conn.readTimeout = 10000
                conn.setRequestProperty("X-Token", token)
                val code = conn.responseCode
                if (code != 200) {
                    val body = conn.errorStream?.bufferedReader()?.readText().orEmpty()
                    conn.disconnect()
                    val detail = try {
                        org.json.JSONObject(body).optString("detail")
                    } catch (_: Exception) { "" }
                    _notice.value = when (code) {
                        401 -> "توكن مساعد الشاشة غلط. افتح المساعد على الشاشة وابعت التوكن من جديد."
                        503 -> detail.ifEmpty {
                            "خدمة تصوير الشاشة مش مفعّلة على التلفزيون."
                        }
                        else -> detail.ifEmpty { "الشاشة رفضت التصوير (كود $code)." }
                    }
                    return@launch
                }
                val bytes = conn.inputStream.readBytes()
                conn.disconnect()
                val uri = saveScreenshot(bytes)
                if (uri == null) {
                    _notice.value = "الصورة وصلت بس ما اتحفظتش على الموبايل."
                    return@launch
                }
                _notice.value = "صورة الشاشة اتحفظت في المعرض ✅ ابعتها لـ Muse"
                shareScreenshot(uri)
            } catch (e: Exception) {
                _notice.value =
                    "ما وصلتش لمساعد الشاشة (${e.javaClass.simpleName}: ${e.message}). " +
                    "اتأكد إن الشاشة شغالة وعلى نفس الواي فاي."
            }
        }
    }

    /** MediaStore insert (no storage permission needed on Android 10+). */
    private fun saveScreenshot(bytes: ByteArray): android.net.Uri? {
        val name = "tv-" + java.text.SimpleDateFormat(
            "yyyyMMdd-HHmmss", java.util.Locale.US
        ).format(java.util.Date()) + ".jpg"
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                put(
                    android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                    "Pictures/SharpRemote"
                )
            }
        }
        val resolver = appContext.contentResolver
        val uri = resolver.insert(
            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
        return uri
    }

    private fun shareScreenshot(uri: android.net.Uri) {
        try {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = android.content.Intent.createChooser(send, "ابعت صورة الشاشة").apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
        } catch (_: Exception) {
            // Saved already; Mohamed can attach it from the gallery.
        }
    }

    /**
     * The remote protocol is one-way, so after an open/settings/play/url/
     * download command ask the TV helper over the LAN what actually
     * happened (GET /result with the pairing token) and surface it.
     */
    private fun queryHelperResult(label: String) {
        val token = prefs.getString("helperToken", null) ?: return
        val tvHost = savedHost() ?: return
        scope.launch {
            delay(2500)
            try {
                val conn = java.net.URL("http://$tvHost:8765/result")
                    .openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 3000
                conn.readTimeout = 3000
                conn.setRequestProperty("X-Token", token)
                val body = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val detail = org.json.JSONObject(body)
                    .optJSONObject("result")?.optString("detail").orEmpty()
                if (detail.isNotEmpty()) {
                    _notice.value = "$label — الشاشة ردت: $detail"
                }
            } catch (_: Exception) {
                // Helper not installed/reachable yet: stay silent, the
                // command itself was already sent over the remote link.
            }
        }
    }

    // ---------- manual remote presses (not queued: a late manual press
    // would surprise; just make sure we are reconnecting) ----------
    fun sendKeyNow(code: Int) {
        if (ready()) client?.sendKey(code) else ensureConnected()
    }

    fun openLinkNow(url: String) {
        if (ready()) client?.openLink(url) else ensureConnected()
    }

    private const val MAX_QUEUED = 10
    private const val QUEUE_TTL_MS = 30_000L
}
