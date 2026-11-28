package app.querr.lumix.domain.model

sealed interface VpnState {
    data object Disconnected : VpnState
    data class Connecting(val profileId: String) : VpnState
    data class Connected(
        val profileId: String,
        val connectedSinceMillis: Long,
    ) : VpnState
    data object Disconnecting : VpnState
    data class Error(val message: String) : VpnState
}

data class TrafficStats(
    val downloadSpeedBps: Long = 0L,
    val uploadSpeedBps: Long = 0L,
    val sessionDownloadBytes: Long = 0L,
    val sessionUploadBytes: Long = 0L,
)
