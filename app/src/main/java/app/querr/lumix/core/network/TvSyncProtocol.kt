package app.querr.lumix.core.network

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class TvSyncPayload(
    val session: String,
    val url: String,
    val name: String? = null,
)

data class TvPairTarget(
    val host: String,
    val port: Int,
    val session: String,
) {
    fun toQrUri(): String =
        "lumix-tv://pair?host=$host&port=$port&session=$session"

    companion object {
        fun parse(rawQr: String): TvPairTarget? {
            val trimmed = rawQr.trim()
            if (!trimmed.startsWith("lumix-tv://pair", ignoreCase = true)) return null
            val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
            val host = uri.getQueryParameter("host")?.takeIf { it.isNotBlank() } ?: return null
            val port = uri.getQueryParameter("port")?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val session = uri.getQueryParameter("session")?.takeIf { it.isNotBlank() } ?: return null
            return TvPairTarget(host = host, port = port, session = session)
        }
    }
}

object QrCodeGenerator {
    fun generate(content: String, sizePx: Int = 512): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()
}

data class TvListeningSession(
    val target: TvPairTarget,
    val qrUri: String,
)

/**
 * Lightweight local LAN HTTP server running on Android TV to receive a subscription URL or proxy key
 * scanned from the Lumix smartphone app.
 */
@Singleton
class TvSyncServer @Inject constructor() {

    private val json = Json { ignoreUnknownKeys = true }
    private var activeSocket: ServerSocket? = null

    fun createSessionAndOpenSocket(): Result<TvListeningSession> = runCatching {
        stop()
        val ip = findLocalIpv4Address()
            ?: error("Нет подключения к локальной сети (Wi-Fi / Ethernet)")
        val socket = ServerSocket(0).apply {
            soTimeout = 1_500
        }
        activeSocket = socket
        val sessionId = generateSessionId()
        val target = TvPairTarget(host = ip, port = socket.localPort, session = sessionId)
        TvListeningSession(target = target, qrUri = target.toQrUri())
    }

    /**
     * Suspends until a valid [TvSyncPayload] matching [expectedSession] is received or cancelled.
     */
    suspend fun awaitSubscription(expectedSession: String): Result<TvSyncPayload> =
        withContext(Dispatchers.IO) {
            runCatching {
                val server = activeSocket ?: error("Сервер приёма не запущен")
                while (currentCoroutineContext().isActive && !server.isClosed) {
                    val client = try {
                        server.accept()
                    } catch (_: SocketTimeoutException) {
                        continue
                    }

                    client.use { conn ->
                        conn.soTimeout = 5_000
                        val reader = BufferedReader(InputStreamReader(conn.getInputStream(), Charsets.UTF_8))
                        val requestLine = reader.readLine() ?: return@use
                        var contentLength = 0
                        while (true) {
                            val headerLine = reader.readLine() ?: break
                            if (headerLine.isEmpty()) break
                            if (headerLine.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLength = headerLine.substringAfter(":").trim().toIntOrNull() ?: 0
                            }
                        }

                        if (!requestLine.startsWith("POST ") || contentLength <= 0 || contentLength > 65_536) {
                            writeHttpResponse(conn, 400, """{"ok":false,"error":"bad_request"}""")
                            return@use
                        }

                        val buffer = CharArray(contentLength)
                        var readTotal = 0
                        while (readTotal < contentLength) {
                            val n = reader.read(buffer, readTotal, contentLength - readTotal)
                            if (n <= 0) break
                            readTotal += n
                        }
                        val body = String(buffer, 0, readTotal)
                        val payload = runCatching {
                            json.decodeFromString(TvSyncPayload.serializer(), body)
                        }.getOrNull()

                        if (payload == null || payload.session != expectedSession || payload.url.isBlank()) {
                            writeHttpResponse(conn, 403, """{"ok":false,"error":"invalid_session"}""")
                            return@use
                        }

                        writeHttpResponse(conn, 200, """{"ok":true}""")
                        return@runCatching payload
                    }
                }
                error("Приём подписки отменён")
            }
        }

    fun stop() {
        runCatching { activeSocket?.close() }
        activeSocket = null
    }

    private fun writeHttpResponse(socket: java.net.Socket, code: Int, body: String) {
        val statusText = if (code == 200) "OK" else "Error"
        val bytes = body.toByteArray(Charsets.UTF_8)
        val response = buildString {
            append("HTTP/1.1 $code $statusText\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
            append(body)
        }
        runCatching {
            socket.getOutputStream().write(response.toByteArray(Charsets.UTF_8))
            socket.getOutputStream().flush()
        }
    }

    private fun findLocalIpv4Address(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        val candidates = mutableListOf<String>()
        while (interfaces.hasMoreElements()) {
            val nif = interfaces.nextElement()
            if (!nif.isUp || nif.isLoopback) continue
            if (nif.name.startsWith("tun") || nif.name.startsWith("dummy")) continue
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    addr.hostAddress?.let { candidates.add(it) }
                }
            }
        }
        candidates.firstOrNull { it.startsWith("192.168.") }
            ?: candidates.firstOrNull { it.startsWith("10.") }
            ?: candidates.firstOrNull()
    }.getOrNull()

    private fun generateSessionId(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789"
        val rnd = SecureRandom()
        return CharArray(12) { chars[rnd.nextInt(chars.length)] }.concatToString()
    }
}

/**
 * Mobile-side client that sends a subscription URL or proxy key to Android TV over LAN.
 */
@Singleton
class TvSyncClient @Inject constructor(
    private val baseOkHttpClient: OkHttpClient,
) {
    private val json = Json { encodeDefaults = true }

    suspend fun sendToTv(
        target: TvPairTarget,
        subscriptionUrl: String,
        subscriptionName: String?,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val client = baseOkHttpClient.newBuilder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .writeTimeout(6, TimeUnit.SECONDS)
                .build()

            val payload = TvSyncPayload(
                session = target.session,
                url = subscriptionUrl.trim(),
                name = subscriptionName?.takeIf { it.isNotBlank() },
            )
            val bodyJson = json.encodeToString(TvSyncPayload.serializer(), payload)
            val request = Request.Builder()
                .url("http://${target.host}:${target.port}/sync")
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("ТВ отклонил передачу: HTTP ${response.code}")
                }
            }
        }
    }
}
