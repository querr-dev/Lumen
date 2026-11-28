package app.querr.lumix.core.network

import app.querr.lumix.data.local.datastore.LumixSettings
import app.querr.lumix.data.local.datastore.PingType
import app.querr.lumix.domain.model.ProtocolType
import app.querr.lumix.domain.model.ServerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class PingConfig(
    val type: PingType = PingType.TCP,
    val timeoutSeconds: Int = LumixSettings.DEFAULT_PING_TIMEOUT_SECONDS,
    val testUrl: String = LumixSettings.DEFAULT_PING_TEST_URL,
)

/**
 * Concurrent latency measurement engine supporting:
 * - [PingType.PROXY_GET] / [PingType.PROXY_HEAD] (HTTP/HTTPS URL test with GET/HEAD)
 * - [PingType.TCP] (TCP handshake + UDP-aware RTT for Hysteria2/TUIC/WireGuard)
 * - [PingType.ICMP] (ICMP reachability / RTT with graceful non-root Android fallback)
 */
@Singleton
class PingEngine @Inject constructor(
    private val baseOkHttpClient: OkHttpClient,
) {

    suspend fun pingProfile(
        profile: ServerProfile,
        config: PingConfig = PingConfig(),
    ): Int {
        val timeoutMs = (config.timeoutSeconds.coerceIn(5, 15) * 1_000)
        return when (config.type) {
            PingType.TCP -> pingTcpOrUdp(profile, timeoutMs)
            PingType.ICMP -> pingIcmp(profile, timeoutMs)
            PingType.PROXY_GET -> pingUrl(profile, config.testUrl, method = "GET", timeoutMs = timeoutMs)
            PingType.PROXY_HEAD -> pingUrl(profile, config.testUrl, method = "HEAD", timeoutMs = timeoutMs)
        }
    }

    private suspend fun pingTcpOrUdp(profile: ServerProfile, timeoutMs: Int): Int =
        when (profile.protocol) {
            ProtocolType.HYSTERIA2,
            ProtocolType.TUIC,
            ProtocolType.WIREGUARD,
            -> pingUdpHost(profile.serverAddress, profile.serverPort, timeoutMs)

            else -> pingTcp(profile.serverAddress, profile.serverPort, timeoutMs)
        }

    private suspend fun pingTcp(host: String, port: Int, timeoutMs: Int): Int =
        withContext(Dispatchers.IO) {
            val startNanos = System.nanoTime()
            runCatching {
                Socket().use { socket ->
                    socket.soTimeout = timeoutMs
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                }
                elapsedMillis(startNanos)
            }.getOrDefault(UNREACHABLE_LATENCY)
        }

    private suspend fun pingIcmp(profile: ServerProfile, timeoutMs: Int): Int =
        withContext(Dispatchers.IO) {
            val address = runCatching { InetAddress.getByName(profile.serverAddress) }.getOrNull()
                ?: return@withContext UNREACHABLE_LATENCY

            val startNanos = System.nanoTime()
            val reachable = runCatching { address.isReachable(timeoutMs) }.getOrDefault(false)
            if (reachable) {
                return@withContext elapsedMillis(startNanos)
            }
            // Fallback for Android devices / firewalls where non-root ICMP Echo is blocked
            pingUdpHost(profile.serverAddress, profile.serverPort, timeoutMs)
        }

    private suspend fun pingUrl(
        profile: ServerProfile,
        testUrl: String,
        method: String,
        timeoutMs: Int,
    ): Int = withContext(Dispatchers.IO) {
        val validUrl = testUrl.trim().takeIf {
            it.startsWith("http://", true) || it.startsWith("https://", true)
        } ?: LumixSettings.DEFAULT_PING_TEST_URL

        // For SOCKS5/HTTP proxies we can route directly through java.net.Proxy
        val directProxy = when (profile.protocol) {
            ProtocolType.SOCKS5 -> Proxy(Proxy.Type.SOCKS, InetSocketAddress(profile.serverAddress, profile.serverPort))
            ProtocolType.HTTP -> Proxy(Proxy.Type.HTTP, InetSocketAddress(profile.serverAddress, profile.serverPort))
            else -> null
        }

        if (directProxy != null) {
            return@withContext executeHttpProbe(validUrl, method, timeoutMs, directProxy)
        }

        // First verify the server endpoint itself is reachable and measure base RTT,
        // then perform the configured GET/HEAD probe against testUrl.
        val serverRtt = pingTcpOrUdp(profile, timeoutMs)
        if (serverRtt < 0) return@withContext UNREACHABLE_LATENCY

        val httpRtt = executeHttpProbe(validUrl, method, timeoutMs, proxy = null)
        if (httpRtt < 0) serverRtt else maxOf(serverRtt, httpRtt)
    }

    private fun executeHttpProbe(
        url: String,
        method: String,
        timeoutMs: Int,
        proxy: Proxy?,
    ): Int {
        val timeoutLong = timeoutMs.toLong()
        val client = baseOkHttpClient.newBuilder()
            .connectTimeout(timeoutLong, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutLong, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutLong, TimeUnit.MILLISECONDS)
            .apply { if (proxy != null) proxy(proxy) }
            .build()

        val request = Request.Builder()
            .url(url)
            .method(method, null)
            .header("Cache-Control", "no-cache")
            .build()

        val startNanos = System.nanoTime()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (response.code in 200..499) elapsedMillis(startNanos) else UNREACHABLE_LATENCY
            }
        }.getOrDefault(UNREACHABLE_LATENCY)
    }

    private suspend fun pingUdpHost(
        host: String,
        port: Int,
        timeoutMs: Int,
    ): Int = withContext(Dispatchers.IO) {
        val address = runCatching { InetAddress.getByName(host) }.getOrNull()
            ?: return@withContext UNREACHABLE_LATENCY

        for (probePort in listOf(port, 443, 80).distinct()) {
            val startNanos = System.nanoTime()
            val rtt = try {
                Socket().use { socket ->
                    socket.soTimeout = timeoutMs
                    socket.connect(InetSocketAddress(address, probePort), timeoutMs)
                }
                elapsedMillis(startNanos)
            } catch (_: ConnectException) {
                elapsedMillis(startNanos)
            } catch (_: Exception) {
                UNREACHABLE_LATENCY
            }
            if (rtt >= 0) return@withContext rtt
        }

        val startNanos = System.nanoTime()
        val reachable = runCatching { address.isReachable(timeoutMs) }.getOrDefault(false)
        if (reachable) elapsedMillis(startNanos) else UNREACHABLE_LATENCY
    }

    suspend fun pingAll(
        profiles: List<ServerProfile>,
        config: PingConfig = PingConfig(),
        concurrency: Int = MAX_CONCURRENCY,
        onProfileMeasured: suspend (profileId: String, latencyMs: Int) -> Unit,
    ): Map<String, Int> = coroutineScope {
        val semaphore = Semaphore(concurrency)
        profiles.map { profile ->
            async(Dispatchers.IO) {
                val latency = semaphore.withPermit {
                    pingProfile(profile, config)
                }
                onProfileMeasured(profile.id, latency)
                profile.id to latency
            }
        }.awaitAll().toMap()
    }

    private fun elapsedMillis(startNanos: Long): Int =
        ((System.nanoTime() - startNanos) / 1_000_000L).toInt().coerceAtLeast(1)

    companion object {
        const val UNREACHABLE_LATENCY = -1
        private const val MAX_CONCURRENCY = 12
    }
}
