package com.mohamed.sharpremote

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mohamed.sharpremote.tv.CertStore
import com.mohamed.sharpremote.tv.LinkState
import com.mohamed.sharpremote.tv.PairResult
import com.mohamed.sharpremote.tv.PairingSession
import com.mohamed.sharpremote.tv.RemoteClient
import com.mohamed.sharpremote.tv.TvDevice
import com.mohamed.sharpremote.tv.TvDiscovery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Screen { SETUP, PAIRING, REMOTE }
enum class PairState { CONNECTING, WAIT_CODE, VERIFYING, ERROR }

data class UiState(
    val screen: Screen = Screen.SETUP,
    val devices: List<TvDevice> = emptyList(),
    val host: String? = null,
    val link: LinkState = LinkState.IDLE,
    val pairState: PairState = PairState.CONNECTING,
    val message: String? = null,
    val notice: String? = null
)

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("remote", Context.MODE_PRIVATE)
    private val store by lazy { CertStore(app) }

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    @Volatile private var client: RemoteClient? = null
    @Volatile private var generation = 0
    private var pairing: PairingSession? = null
    private var discovery: TvDiscovery? = null

    init {
        val saved = prefs.getString("host", null)
        if (saved != null) {
            _ui.value = UiState(screen = Screen.REMOTE, host = saved)
            connect()
        } else {
            startDiscovery()
        }
    }

    // ---------- discovery ----------
    fun startDiscovery() {
        discovery?.stop()
        _ui.update { it.copy(devices = emptyList()) }
        discovery = TvDiscovery(getApplication()) { dev ->
            _ui.update { st -> st.copy(devices = st.devices.filter { it.host != dev.host } + dev) }
        }.also { it.start() }
    }

    private fun stopDiscovery() {
        discovery?.stop()
        discovery = null
    }

    fun selectDevice(host: String) {
        val h = host.trim()
        if (h.isEmpty()) return
        stopDiscovery()
        if (prefs.getString("host", null) == h) {
            _ui.update { it.copy(screen = Screen.REMOTE, host = h, link = LinkState.IDLE, message = null) }
            connect()
        } else {
            startPairing(h)
        }
    }

    fun toSetup() {
        generation++
        client?.close()
        client = null
        pairing?.close()
        pairing = null
        _ui.update { it.copy(screen = Screen.SETUP, link = LinkState.IDLE, message = null) }
        startDiscovery()
    }

    // ---------- pairing ----------
    fun startPairing(host: String) {
        stopDiscovery()
        generation++
        client?.close()
        client = null
        pairing?.close()
        _ui.update {
            it.copy(screen = Screen.PAIRING, host = host, pairState = PairState.CONNECTING, message = null)
        }
        val session = PairingSession(store, host)
        pairing = session
        viewModelScope.launch(Dispatchers.IO) {
            try {
                session.start()
                _ui.update { it.copy(pairState = PairState.WAIT_CODE) }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        pairState = PairState.ERROR,
                        message = "تعذّر الاتصال بالشاشة. اتأكد إنها شغّالة وعلى نفس الواي فاي."
                    )
                }
            }
        }
    }

    fun submitCode(code: String) {
        val session = pairing ?: return
        val host = _ui.value.host ?: return
        _ui.update { it.copy(pairState = PairState.VERIFYING) }
        viewModelScope.launch(Dispatchers.IO) {
            val result = try {
                session.finish(code)
            } catch (e: Exception) {
                PairResult.ERROR
            }
            when (result) {
                PairResult.OK -> {
                    prefs.edit().putString("host", host).apply()
                    _ui.update { it.copy(screen = Screen.REMOTE, link = LinkState.IDLE, message = null) }
                    connect()
                }
                PairResult.WRONG_CODE -> _ui.update {
                    it.copy(pairState = PairState.ERROR, message = "الكود غلط. حاول تاني.")
                }
                PairResult.ERROR -> _ui.update {
                    it.copy(
                        pairState = PairState.ERROR,
                        message = "فشل الربط. اتأكد إن الشاشة شغّالة وعلى نفس الواي فاي."
                    )
                }
            }
        }
    }

    // ---------- remote link ----------
    fun connect() {
        val host = _ui.value.host ?: return
        val cur = _ui.value.link
        if (cur == LinkState.CONNECTING || cur == LinkState.READY) return
        client?.close()
        client = null
        val gen = ++generation
        _ui.update { it.copy(link = LinkState.CONNECTING, message = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val c = RemoteClient(store) { state, msg ->
                if (gen == generation) {
                    _ui.update { it.copy(link = state, message = msg) }
                    if (state == LinkState.READY) flushPendingCommands()
                }
            }
            if (gen != generation) return@launch
            client = c
            c.run(host)
        }
    }

    fun onResume() {
        val st = _ui.value
        if (st.screen == Screen.REMOTE &&
            st.link != LinkState.READY &&
            st.link != LinkState.CONNECTING &&
            st.link != LinkState.NEEDS_PAIRING
        ) {
            connect()
        }
    }

    fun key(code: Int) {
        client?.sendKey(code)
    }

    fun openLink(url: String) {
        client?.openLink(url)
    }

    // ---------- Muse command interface ----------
    private val pendingCommands = ArrayDeque<MuseCommand>()

    fun executeCommand(cmd: MuseCommand) {
        if (_ui.value.host == null) {
            _ui.update { it.copy(notice = "أمر Muse وصل، بس الشاشة لسه مش مربوطة. اربطها الأول.") }
            return
        }
        if (_ui.value.link == LinkState.READY) {
            runCommand(cmd)
        } else {
            if (pendingCommands.size < 5) pendingCommands.addLast(cmd)
            _ui.update { it.copy(notice = MuseCommands.describe(cmd) + " — بيتصل بالشاشة…") }
            connect()
        }
    }

    fun rejectCommand() {
        _ui.update { it.copy(notice = "أمر غير معروف — اترفض.") }
    }

    private fun flushPendingCommands() {
        while (pendingCommands.isNotEmpty()) {
            runCommand(pendingCommands.removeFirst())
        }
    }

    private fun runCommand(cmd: MuseCommand) {
        _ui.update { it.copy(notice = MuseCommands.describe(cmd)) }
        viewModelScope.launch(Dispatchers.IO) {
            when (cmd) {
                is MuseCommand.Key -> repeat(cmd.repeat) {
                    client?.sendKey(cmd.code)
                    if (cmd.repeat > 1) delay(250)
                }
                is MuseCommand.Open -> cmd.urls.forEachIndexed { i, url ->
                    client?.openLink(url)
                    if (i < cmd.urls.lastIndex) delay(1500)
                }
                is MuseCommand.Sequence -> cmd.keys.forEach { code ->
                    client?.sendKey(code)
                    delay(350)
                }
            }
        }
    }

    override fun onCleared() {
        discovery?.stop()
        client?.close()
        pairing?.close()
        super.onCleared()
    }
}
