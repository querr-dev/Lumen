package app.querr.lumix.core.device

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import app.querr.lumix.BuildConfig
import app.querr.lumix.data.local.datastore.SettingsDataStore
import kotlinx.coroutines.flow.first
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

data class DeviceIdentity(
    val hwid: String,
    val deviceName: String,
    val deviceOs: String,
    val osVersion: String,
    val sdkInt: Int,
    val appVersion: String,
) {
    val safeDeviceModelHeader: String
        get() = DeviceIdentityFormatter.sanitizeHeaderValue(deviceName)

    val safeOsVersionHeader: String
        get() = DeviceIdentityFormatter.sanitizeHeaderValue(osVersion)

    val safeAppVersionHeader: String
        get() = DeviceIdentityFormatter.sanitizeHeaderValue(appVersion)
}

@Singleton
class DeviceIdentityProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsDataStore: SettingsDataStore,
) {
    /**
     * Returns the persistent [DeviceIdentity]. On first run, derives a stable HWID from
     * `Settings.Secure.ANDROID_ID` (hashed with SHA-256, falling back to random bytes) and
     * persists it in DataStore so it never changes across restarts or app updates.
     */
    suspend fun getIdentity(): DeviceIdentity {
        val storedHwid = settingsDataStore.settingsFlow.first().deviceHwid
        val hwid = if (storedHwid.isNullOrBlank()) {
            deriveDefaultHwid().also { settingsDataStore.setDeviceHwid(it) }
        } else {
            storedHwid
        }
        return buildIdentity(hwid)
    }

    /**
     * Generates a fresh random HWID and persists it to DataStore.
     */
    suspend fun regenerateHwid(): DeviceIdentity {
        val newHwid = generateRandomHwid()
        settingsDataStore.setDeviceHwid(newHwid)
        return buildIdentity(newHwid)
    }

    fun getReadableDeviceName(): String =
        DeviceIdentityFormatter.formatDeviceName(Build.MANUFACTURER, Build.MODEL)

    @SuppressLint("HardwareIds")
    private fun deriveDefaultHwid(): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.trim()

        if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("lumix:$androidId".toByteArray(StandardCharsets.UTF_8))
            return digest.take(16).joinToString(separator = "") { "%02x".format(it) }
        }
        return generateRandomHwid()
    }

    private fun buildIdentity(hwid: String): DeviceIdentity = DeviceIdentity(
        hwid = hwid,
        deviceName = getReadableDeviceName(),
        deviceOs = "Android",
        osVersion = Build.VERSION.RELEASE.orEmpty().ifBlank { Build.VERSION.SDK_INT.toString() },
        sdkInt = Build.VERSION.SDK_INT,
        appVersion = BuildConfig.VERSION_NAME,
    )

    companion object {
        private val secureRandom = SecureRandom()

        fun generateRandomHwid(): String {
            val bytes = ByteArray(16)
            secureRandom.nextBytes(bytes)
            return bytes.joinToString(separator = "") { byte -> "%02x".format(byte) }
        }
    }
}

/**
 * Pure-Kotlin helpers for formatting device names and sanitizing HTTP header values for OkHttp.
 */
object DeviceIdentityFormatter {

    private val cyrillicMap = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e",
        'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m",
        'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
        'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "sch",
        'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
    )

    fun formatDeviceName(manufacturer: String?, model: String?): String {
        val cleanMan = manufacturer.orEmpty().trim()
        val cleanModel = model.orEmpty().trim()

        if (cleanMan.isEmpty() && cleanModel.isEmpty()) return "Android Device"
        if (cleanMan.isEmpty()) return capitalizeBrand(cleanModel)
        if (cleanModel.isEmpty()) return capitalizeBrand(cleanMan)

        return if (cleanModel.startsWith(cleanMan, ignoreCase = true)) {
            capitalizeFirstChar(cleanModel)
        } else {
            "${capitalizeBrand(cleanMan)} $cleanModel"
        }
    }

    /**
     * Ensures [raw] only contains printable ASCII characters (0x20..0x7E) safe for OkHttp headers.
     */
    fun sanitizeHeaderValue(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.trim()) {
            when {
                ch.code in 0x20..0x7E -> sb.append(ch)
                cyrillicMap.containsKey(ch.lowercaseChar()) -> {
                    val mapped = cyrillicMap[ch.lowercaseChar()].orEmpty()
                    if (ch.isUpperCase() && mapped.isNotEmpty()) {
                        sb.append(mapped.replaceFirstChar { it.uppercaseChar() })
                    } else {
                        sb.append(mapped)
                    }
                }
                ch == '\t' -> sb.append(' ')
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim().ifEmpty { "Unknown" }
    }

    private fun capitalizeBrand(brand: String): String {
        if (brand.all { it.isUpperCase() || !it.isLetter() } && brand.length <= 4) {
            return brand
        }
        return brand.lowercase().replaceFirstChar { it.uppercaseChar() }
    }

    private fun capitalizeFirstChar(value: String): String =
        value.replaceFirstChar { if (it.isLowerCase()) it.uppercaseChar() else it }
}
