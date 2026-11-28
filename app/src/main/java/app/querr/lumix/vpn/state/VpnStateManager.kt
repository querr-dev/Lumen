package app.querr.lumix.vpn.state

import android.net.TrafficStats as AndroidTrafficStats
import app.querr.lumix.domain.model.TrafficStats
import app.querr.lumix.domain.model.VpnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VpnStateManager @Inject constructor() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _vpnState = MutableStateFlow<VpnState>(VpnState.Disconnected)
    val vpnState: StateFlow<VpnState> = _vpnState.asStateFlow()

    private val _trafficStats = MutableStateFlow(TrafficStats())
    val trafficStats: StateFlow<TrafficStats> = _trafficStats.asStateFlow()

    private var trafficMonitorJob: Job? = null

    fun setConnecting(profileId: String) {
        stopTrafficMonitor()
        _trafficStats.value = TrafficStats()
        _vpnState.value = VpnState.Connecting(profileId)
    }

    fun setConnected(profileId: String, connectedSinceMillis: Long = System.currentTimeMillis()) {
        _vpnState.value = VpnState.Connected(
            profileId = profileId,
            connectedSinceMillis = connectedSinceMillis,
        )
        startTrafficMonitor()
    }

    fun setDisconnecting() {
        stopTrafficMonitor()
        _vpnState.value = VpnState.Disconnecting
    }

    fun setDisconnected() {
        stopTrafficMonitor()
        _trafficStats.value = TrafficStats()
        _vpnState.value = VpnState.Disconnected
    }

    fun setError(message: String) {
        stopTrafficMonitor()
        _trafficStats.value = TrafficStats()
        _vpnState.value = VpnState.Error(message)
    }

    private fun startTrafficMonitor() {
        stopTrafficMonitor()
        trafficMonitorJob = scope.launch {
            var prevRx = safeTotalRxBytes()
            var prevTx = safeTotalTxBytes()
            var sessionRx = 0L
            var sessionTx = 0L

            while (isActive) {
                delay(1_000L)
                val currRx = safeTotalRxBytes()
                val currTx = safeTotalTxBytes()
                val deltaRx = (currRx - prevRx).coerceAtLeast(0L)
                val deltaTx = (currTx - prevTx).coerceAtLeast(0L)
                prevRx = currRx
                prevTx = currTx
                sessionRx += deltaRx
                sessionTx += deltaTx

                _trafficStats.value = TrafficStats(
                    downloadSpeedBps = deltaRx,
                    uploadSpeedBps = deltaTx,
                    sessionDownloadBytes = sessionRx,
                    sessionUploadBytes = sessionTx,
                )
            }
        }
    }

    private fun stopTrafficMonitor() {
        trafficMonitorJob?.cancel()
        trafficMonitorJob = null
    }

    private fun safeTotalRxBytes(): Long =
        AndroidTrafficStats.getTotalRxBytes().let { if (it == AndroidTrafficStats.UNSUPPORTED.toLong()) 0L else it }

    private fun safeTotalTxBytes(): Long =
        AndroidTrafficStats.getTotalTxBytes().let { if (it == AndroidTrafficStats.UNSUPPORTED.toLong()) 0L else it }
}
