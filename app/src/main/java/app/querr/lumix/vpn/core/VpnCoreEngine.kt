package app.querr.lumix.vpn.core

import android.content.Context
import android.os.ParcelFileDescriptor

/**
 * Abstraction over the native proxy/VPN core (sing-box libbox or Xray libv2ray).
 */
interface VpnCoreEngine {
    /**
     * Starts the native core attached to the established [tunFd] and JSON [configJson].
     * [protectSocket] delegates to [android.net.VpnService.protect] to prevent routing loops.
     */
    suspend fun start(
        context: Context,
        tunFd: ParcelFileDescriptor,
        configJson: String,
        protectSocket: (Int) -> Boolean,
    ): Result<Unit>

    suspend fun stop()

    fun isRunning(): Boolean
}
