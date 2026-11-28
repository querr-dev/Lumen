package app.querr.lumix.core.parser

import app.querr.lumix.domain.model.SubscriptionUserInfo
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Parses standard VPN subscription HTTP response headers:
 * - `Subscription-Userinfo: upload=...; download=...; total=...; expire=...`
 * - `Profile-Title` (supports `base64:<encoded>` prefix used by Marzban / Remnawave / Happ)
 * - `Profile-Update-Interval` (hours)
 * - `Content-Disposition` (fallback filename)
 */
object SubscriptionHeaderParser {

    fun parseUserInfo(headerValue: String?): SubscriptionUserInfo? {
        if (headerValue.isNullOrBlank()) return null

        var upload = 0L
        var download = 0L
        var total = 0L
        var expire: Long? = null
        var matchedAny = false

        headerValue.split(";").forEach { part ->
            val kv = part.split("=", limit = 2)
            if (kv.size == 2) {
                val key = kv[0].trim().lowercase()
                val num = kv[1].trim().toLongOrNull() ?: return@forEach
                matchedAny = true
                when (key) {
                    "upload" -> upload = num.coerceAtLeast(0L)
                    "download" -> download = num.coerceAtLeast(0L)
                    "total" -> total = num.coerceAtLeast(0L)
                    "expire" -> expire = num.takeIf { it > 0L }
                }
            }
        }

        return if (matchedAny) {
            SubscriptionUserInfo(
                uploadBytes = upload,
                downloadBytes = download,
                totalBytes = total,
                expireTimestampSec = expire,
            )
        } else {
            null
        }
    }

    fun parseTitle(
        profileTitleHeader: String?,
        contentDispositionHeader: String?,
        fallbackUrl: String,
    ): String {
        profileTitleHeader?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            if (raw.startsWith("base64:", ignoreCase = true)) {
                val b64 = raw.substringAfter(":").trim()
                decodeBase64Title(b64)?.takeIf { it.isNotBlank() }?.let { return it }
            }
            return raw
        }

        contentDispositionHeader?.let { header ->
            val utf8Match = Regex("""filename\*=UTF-8''([^;\s]+)""", RegexOption.IGNORE_CASE).find(header)
            if (utf8Match != null) {
                val decoded = runCatching {
                    URLDecoder.decode(utf8Match.groupValues[1], StandardCharsets.UTF_8.name())
                }.getOrNull()
                if (!decoded.isNullOrBlank()) return decoded
            }
            val plainMatch = Regex("""filename="?([^";]+)"?""", RegexOption.IGNORE_CASE).find(header)
            if (plainMatch != null) {
                val name = plainMatch.groupValues[1].trim()
                if (name.isNotEmpty()) return name
            }
        }

        return runCatching { URI(fallbackUrl).host?.removePrefix("www.") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Подписка"
    }

    fun parseUpdateIntervalHours(headerValue: String?): Int? =
        headerValue?.trim()?.toIntOrNull()?.takeIf { it > 0 }

    fun parseDescription(headerValue: String?): String? {
        val raw = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (raw.startsWith("base64:", ignoreCase = true)) {
            val b64 = raw.substringAfter(":").trim()
            return decodeBase64Title(b64)?.takeIf { it.isNotBlank() }
        }
        return raw
    }

    fun parseOptionalUrl(headerValue: String?): String? {
        val raw = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
            raw
        } else {
            null
        }
    }

    private fun decodeBase64Title(input: String): String? {
        val normalized = input
            .replace("-", "+")
            .replace("_", "/")
            .let { s -> s + "=".repeat((4 - s.length % 4) % 4) }
        return runCatching {
            String(Base64.getDecoder().decode(normalized), StandardCharsets.UTF_8).trim()
        }.getOrNull()
    }
}
