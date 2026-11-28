package app.querr.lumix.domain.model

data class SubscriptionUserInfo(
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireTimestampSec: Long? = null,
) {
    val usedBytes: Long
        get() = (uploadBytes + downloadBytes).coerceAtLeast(0L)

    val isUnlimited: Boolean
        get() = totalBytes <= 0L

    val remainingBytes: Long
        get() = if (isUnlimited) Long.MAX_VALUE else (totalBytes - usedBytes).coerceAtLeast(0L)

    val usageFraction: Float
        get() = if (isUnlimited) {
            0f
        } else {
            (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        }

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val expSec = expireTimestampSec ?: return false
        if (expSec <= 0L) return false
        return nowMillis >= expSec * 1000L
    }
}

data class Subscription(
    val id: String,
    val name: String,
    val url: String,
    val description: String? = null,
    val webPageUrl: String? = null,
    val supportUrl: String? = null,
    val userInfo: SubscriptionUserInfo? = null,
    val updateIntervalHours: Int? = null,
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val autoUpdate: Boolean = true,
)
