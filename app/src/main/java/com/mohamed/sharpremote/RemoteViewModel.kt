package com.mohamed.sharpremote

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mohamed.sharpremote.tv.CertStore
import com.mohamed.sharpremote.tv.LinkState
import com.mohamed.sharpremote.tv.PairResult
import com.mohamed.sharpremote.tv.PairingSession
import com.mohamed.sharpremote.tv.TvDevice
import com.mohamed.sharpremote.tv.TvDiscovery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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

/**
 * UI state only. The TV connection itself lives in the app-scoped
 * [ConnectionManager] so recreating this ViewModel (or opening the app
 * again) can never spawn a second client that fights the first one.
 */
class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val store by lazy { CertStore(app) }

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var pairing: PairingSession? = null
    private var discovery: TvDiscovery? = null

    init {
        ConnectionManager.init(app)
        // Mirror the shared connection state into the UI.
        viewModelScope.launch {
            ConnectionManager.link.collect { state ->
                _ui.update { it.copy(link = state) }
            }
        }
        viewModelScope.launch {
            ConnectionManager.message.collect { msg ->
                _ui.update {
                    if (it.screen == Screen.REMOTE) it.copy(message = msg) else it
                }
            }
        }
        viewModelScope.launch {
            ConnectionManager.notice.collect { notice ->
                if (notice != null) _ui.update { it.copy(notice = notice) }
            }
        }
        val saved = ConnectionManager.savedHost()
        if (saved != null) {
            _ui.value = UiState(screen = Screen.REMOTE, host = saved, link = ConnectionManager.link.value)
            ConnectionManager.ensureConnected()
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
        if (ConnectionManager.savedHost() == h) {
            _ui.update { it.copy(screen = Screen.REMOTE, host = h, message = null) }
            ConnectionManager.ensureConnected()
        } else {
            startPairing(h)
        }
    }

    fun toSetup() {
        ConnectionManager.stop()
        pairing?.close()
        pairing = null
        _ui.update { it.copy(screen = Screen.SETUP, message = null) }
        startDiscovery()
    }

    // ---------- pairing ----------
    fun startPairing(host: String) {
        stopDiscovery()
        ConnectionManager.stop()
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
                    _ui.update { it.copy(screen = Screen.REMOTE, message = null) }
                    ConnectionManager.setHostAndConnect(host)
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

    // ---------- remote link (delegated to the shared manager) ----------
    fun connect() {
        ConnectionManager.ensureConnected()
    }

    fun onResume() {
        val st = _ui.value
        if (st.screen == Screen.REMOTE && st.link != LinkState.NEEDS_PAIRING) {
            ConnectionManager.ensureConnected()
        }
    }

    fun key(code: Int) {
        ConnectionManager.sendKeyNow(code)
    }

    fun openLink(url: String) {
        ConnectionManager.openLinkNow(url)
    }

    // ---------- Muse command interface ----------
    fun executeCommand(cmd: MuseCommand) {
        ConnectionManager.executeCommand(cmd)
    }

    fun rejectCommand() {
        ConnectionManager.rejectCommand()
    }

    override fun onCleared() {
        discovery?.stop()
        pairing?.close()
        // Deliberately NOT stopping ConnectionManager: the connection is
        // app-scoped and must survive this ViewModel.
        super.onCleared()
    }
}
