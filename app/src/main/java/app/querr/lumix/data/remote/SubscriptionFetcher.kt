package app.querr.lumix.data.remote

import app.querr.lumix.core.device.DeviceIdentity
import app.querr.lumix.core.device.DeviceIdentityProvider
import app.querr.lumix.core.parser.ProxyUriParser
import app.querr.lumix.core.parser.SubscriptionHeaderParser
import app.querr.lumix.data.local.datastore.SettingsDataStore
import app.querr.lumix.domain.model.ServerProfile
import app.querr.lumix.domain.model.SubscriptionUserInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class FetchedSubscription(
    val title: String,
    val description: String?,
    val webPageUrl: String?,
    val supportUrl: String?,
    val userInfo: SubscriptionUserInfo?,
    val updateIntervalHours: Int?,
    val profiles: List<ServerProfile>,
)

@Singleton
class SubscriptionFetcher @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val proxyUriParser: ProxyUriParser,
    private val deviceIdentityProvider: DeviceIdentityProvider,
    private val settingsDataStore: SettingsDataStore,
) {
    suspend fun fetch(
        url: String,
        subscriptionId: String,
    ): Result<FetchedSubscription> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedUrl = url.trim()
            require(normalizedUrl.startsWith("http://") || normalizedUrl.startsWith("https://")) {
                "URL подписки должен начинаться с http:// или https://"
            }

            val settings = settingsDataStore.settingsFlow.first()
            val identity = if (settings.sendDeviceInfo) deviceIdentityProvider.getIdentity() else null
            val timeoutSec = settings.subRequestTimeoutSeconds.coerceIn(5, 15).toLong()
            val client = okHttpClient.newBuilder()
                .connectTimeout(timeoutSec, TimeUnit.SECONDS)
                .readTimeout(timeoutSec, TimeUnit.SECONDS)
                .writeTimeout(timeoutSec, TimeUnit.SECONDS)
                .callTimeout(timeoutSec, TimeUnit.SECONDS)
                .build()

            val userAgents = buildUserAgentCandidates(identity)
            var lastError: Throwable? = null
            for (userAgent in userAgents) {
                val attempt = fetchWithHeaders(
                    client = client,
                    normalizedUrl = normalizedUrl,
                    subscriptionId = subscriptionId,
                    userAgent = userAgent,
                    identity = identity,
                )
                if (attempt.isSuccess) {
                    return@runCatching attempt.getOrThrow()
                }
                lastError = attempt.exceptionOrNull()
            }

            throw lastError
                ?: IOException("В подписке не найдено поддерживаемых серверов")
        }
    }

    private fun fetchWithHeaders(
        client: OkHttpClient,
        normalizedUrl: String,
        subscriptionId: String,
        userAgent: String,
        identity: DeviceIdentity?,
    ): Result<FetchedSubscription> = runCatching {
        val requestBuilder = Request.Builder()
            .url(normalizedUrl)
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")
            .get()

        if (identity != null) {
            requestBuilder
                .header("x-hwid", identity.hwid)
                .header("x-device-os", identity.deviceOs)
                .header("x-ver-os", identity.safeOsVersionHeader)
                .header("x-device-model", identity.safeDeviceModelHeader)
                .header("x-device-name", identity.safeDeviceModelHeader)
                .header("x-app-version", identity.safeAppVersionHeader)
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Ошибка загрузки подписки: HTTP ${response.code}")
            }

            val bodyString = response.body?.string().orEmpty()
            if (bodyString.isBlank()) {
                throw IOException("Сервер вернул пустой список серверов")
            }

            val userInfo = SubscriptionHeaderParser.parseUserInfo(
                response.header("Subscription-Userinfo")
                    ?: response.header("subscription-userinfo"),
            )
            val title = SubscriptionHeaderParser.parseTitle(
                profileTitleHeader = response.header("Profile-Title")
                    ?: response.header("profile-title"),
                contentDispositionHeader = response.header("Content-Disposition"),
                fallbackUrl = normalizedUrl,
            )
            val description = SubscriptionHeaderParser.parseDescription(
                response.header("announce")
                    ?: response.header("Announce")
                    ?: response.header("profile-description")
                    ?: response.header("x-profile-description"),
            )
            val webPageUrl = SubscriptionHeaderParser.parseOptionalUrl(
                response.header("profile-web-page-url")
                    ?: response.header("Profile-Web-Page-Url"),
            )
            val supportUrl = SubscriptionHeaderParser.parseOptionalUrl(
                response.header("support-url")
                    ?: response.header("Support-Url"),
            )
            val intervalHours = SubscriptionHeaderParser.parseUpdateIntervalHours(
                response.header("Profile-Update-Interval"),
            )

            val profiles = proxyUriParser.parseBatch(
                rawContent = bodyString,
                subscriptionId = subscriptionId,
            )
            if (profiles.isEmpty()) {
                throw IOException("В подписке не найдено поддерживаемых серверов")
            }

            FetchedSubscription(
                title = title,
                description = description,
                webPageUrl = webPageUrl,
                supportUrl = supportUrl,
                userInfo = userInfo,
                updateIntervalHours = intervalHours,
                profiles = profiles,
            )
        }
    }

    private fun buildUserAgentCandidates(identity: DeviceIdentity?): List<String> {
        val primaryUa = if (identity != null) {
            "Lumix/${identity.safeAppVersionHeader} (${identity.deviceOs} ${identity.safeOsVersionHeader}; ${identity.safeDeviceModelHeader}) v2rayNG/1.9.16"
        } else {
            "v2rayNG/1.9.16"
        }
        return listOf(
            primaryUa,
            "Happ/2.0.0 (Android)",
            "HiddifyNext/2.5.7 (android)",
        )
    }
}
