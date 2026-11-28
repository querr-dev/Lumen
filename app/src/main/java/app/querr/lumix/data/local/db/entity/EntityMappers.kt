package app.querr.lumix.data.local.db.entity

import app.querr.lumix.domain.model.ServerProfile
import app.querr.lumix.domain.model.Subscription
import app.querr.lumix.domain.model.SubscriptionUserInfo
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val mapJson = Json { ignoreUnknownKeys = true }
private val stringMapSerializer = MapSerializer(String.serializer(), String.serializer())

fun SubscriptionEntity.toDomain(): Subscription {
    val hasUserInfo = uploadBytes != null ||
        downloadBytes != null ||
        totalBytes != null ||
        expireTimestampSec != null

    return Subscription(
        id = id,
        name = name,
        url = url,
        description = description,
        webPageUrl = webPageUrl,
        supportUrl = supportUrl,
        userInfo = if (hasUserInfo) {
            SubscriptionUserInfo(
                uploadBytes = uploadBytes ?: 0L,
                downloadBytes = downloadBytes ?: 0L,
                totalBytes = totalBytes ?: 0L,
                expireTimestampSec = expireTimestampSec,
            )
        } else {
            null
        },
        updateIntervalHours = updateIntervalHours,
        lastUpdatedAt = lastUpdatedAt,
        autoUpdate = autoUpdate,
    )
}

fun Subscription.toEntity(): SubscriptionEntity = SubscriptionEntity(
    id = id,
    name = name,
    url = url,
    description = description,
    webPageUrl = webPageUrl,
    supportUrl = supportUrl,
    uploadBytes = userInfo?.uploadBytes,
    downloadBytes = userInfo?.downloadBytes,
    totalBytes = userInfo?.totalBytes,
    expireTimestampSec = userInfo?.expireTimestampSec,
    updateIntervalHours = updateIntervalHours,
    lastUpdatedAt = lastUpdatedAt,
    autoUpdate = autoUpdate,
)

fun ProfileEntity.toDomain(): ServerProfile = ServerProfile(
    id = id,
    subscriptionId = subscriptionId,
    name = name,
    protocol = protocol,
    serverAddress = serverAddress,
    serverPort = serverPort,
    countryCode = countryCode,
    countryFlag = countryFlag,
    credential = credential,
    encryption = encryption,
    flow = flow,
    alterId = alterId,
    network = network,
    headerType = headerType,
    host = host,
    path = path,
    grpcServiceName = grpcServiceName,
    grpcMode = grpcMode,
    security = security,
    sni = sni,
    fingerprint = fingerprint,
    alpn = alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() },
    allowInsecure = allowInsecure,
    realityPublicKey = realityPublicKey,
    realityShortId = realityShortId,
    realitySpiderX = realitySpiderX,
    extraParams = runCatching {
        mapJson.decodeFromString(stringMapSerializer, extraParamsJson)
    }.getOrDefault(emptyMap()),
    rawUri = rawUri,
    latencyMs = latencyMs,
    createdAt = createdAt,
)

fun ServerProfile.toEntity(): ProfileEntity = ProfileEntity(
    id = id,
    subscriptionId = subscriptionId,
    name = name,
    protocol = protocol,
    serverAddress = serverAddress,
    serverPort = serverPort,
    countryCode = countryCode,
    countryFlag = countryFlag,
    credential = credential,
    encryption = encryption,
    flow = flow,
    alterId = alterId,
    network = network,
    headerType = headerType,
    host = host,
    path = path,
    grpcServiceName = grpcServiceName,
    grpcMode = grpcMode,
    security = security,
    sni = sni,
    fingerprint = fingerprint,
    alpn = alpn.joinToString(","),
    allowInsecure = allowInsecure,
    realityPublicKey = realityPublicKey,
    realityShortId = realityShortId,
    realitySpiderX = realitySpiderX,
    extraParamsJson = if (extraParams.isEmpty()) "{}" else mapJson.encodeToString(stringMapSerializer, extraParams),
    rawUri = rawUri,
    latencyMs = latencyMs,
    createdAt = createdAt,
)
