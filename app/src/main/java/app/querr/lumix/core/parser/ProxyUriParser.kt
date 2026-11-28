package app.querr.lumix.core.parser

import app.querr.lumix.domain.model.ProtocolType
import app.querr.lumix.domain.model.ServerProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stateless multi-protocol parser supporting:
 * - VLESS (`vless://` — tcp, ws, grpc, httpupgrade, xhttp/splithttp, quic, TLS, XTLS-Vision, REALITY)
 * - VMess (`vmess://` — Base64 JSON & URI formats)
 * - Trojan (`trojan://` — tcp, ws, grpc, TLS, REALITY)
 * - Shadowsocks (`ss://` — SIP002 & legacy Base64, 2022 ciphers, plugin/plugin_opts)
 * - Hysteria2 (`hysteria2://`, `hy2://` — obfs, sni, insecure, pinSHA256, up/down mbps)
 * - TUIC v5 (`tuic://` — congestion_control, alpn, sni, udp_relay_mode)
 * - WireGuard (`wireguard://`, `wg://`, and standard INI `.conf` blocks)
 * - SOCKS5 (`socks://`, `socks5://`) & HTTP(S) (`http://`, `https://`)
 * - sing-box JSON `outbounds`
 */
@Singleton
class ProxyUriParser @Inject constructor() {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(
        rawUri: String,
        subscriptionId: String? = null,
    ): Result<ServerProfile> = runCatching {
        val trimmed = rawUri.trimStart('\uFEFF').trim()
        require(trimmed.isNotEmpty()) { "Empty URI" }

        if (looksLikeWireGuardConf(trimmed)) {
            return@runCatching parseWireGuardConf(trimmed, subscriptionId)
        }

        val schemeEnd = trimmed.indexOf("://")
        require(schemeEnd > 0) { "Invalid URI scheme: $trimmed" }

        val scheme = trimmed.substring(0, schemeEnd).lowercase()
        when (ProtocolType.fromScheme(scheme)) {
            ProtocolType.VLESS -> parseVless(trimmed, subscriptionId)
            ProtocolType.VMESS -> parseVmess(trimmed, subscriptionId)
            ProtocolType.TROJAN -> parseTrojan(trimmed, subscriptionId)
            ProtocolType.SHADOWSOCKS -> parseShadowsocks(trimmed, subscriptionId)
            ProtocolType.HYSTERIA2 -> parseHysteria2(trimmed, subscriptionId)
            ProtocolType.TUIC -> parseTuic(trimmed, subscriptionId)
            ProtocolType.WIREGUARD -> parseWireGuardUri(trimmed, subscriptionId)
            ProtocolType.SOCKS5 -> parseSocks5(trimmed, subscriptionId)
            ProtocolType.HTTP -> parseHttpProxy(trimmed, scheme == "https", subscriptionId)
            null -> error("Unsupported protocol scheme: $scheme")
        }
    }

    fun parseBatch(
        rawContent: String,
        subscriptionId: String? = null,
    ): List<ServerProfile> {
        val trimmed = rawContent.trimStart('\uFEFF').trim()
        if (trimmed.isEmpty()) return emptyList()

        // 1. Standard WireGuard INI .conf file
        if (looksLikeWireGuardConf(trimmed)) {
            return listOfNotNull(parse(trimmed, subscriptionId).getOrNull())
        }

        // 2. sing-box JSON directly
        if (trimmed.startsWith("{")) {
            val jsonProfiles = parseSingBoxJsonOutbounds(trimmed, subscriptionId)
            if (jsonProfiles.isNotEmpty()) return jsonProfiles
        }

        // 3. Plain URI list or Base64-encoded URI list
        val decodedContent = if (looksLikeProxyList(trimmed)) {
            trimmed
        } else {
            decodeBase64Safe(trimmed)?.takeIf { looksLikeProxyList(it) } ?: trimmed
        }

        return decodedContent
            .trimStart('\uFEFF')
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("://") }
            .mapNotNull { line -> parse(line, subscriptionId).getOrNull() }
            .toList()
    }

    private fun parseVless(rawUri: String, subscriptionId: String?): ServerProfile {
        val parsed = parseStandardUri(rawUri)
        val params = parsed.queryParams
        val name = parsed.fragment?.takeIf { it.isNotBlank() } ?: "${parsed.host}:${parsed.port}"
        val country = CountryFlagResolver.resolve(name)

        val network = params["type"]?.lowercase().orEmpty().ifEmpty { "tcp" }
        val security = params["security"]?.lowercase().orEmpty().ifEmpty { "none" }
        val alpn = splitCommaList(params["alpn"])

        return ServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.VLESS,
            serverAddress = parsed.host,
            serverPort = parsed.port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = parsed.userInfo,
            encryption = params["encryption"]?.ifEmpty { "none" } ?: "none",
            flow = params["flow"]?.takeIf { it.isNotBlank() },
            network = network,
            headerType = params["headerType"]?.takeIf { it.isNotBlank() },
            host = params["host"]?.takeIf { it.isNotBlank() },
            path = params["path"]?.takeIf { it.isNotBlank() },
            grpcServiceName = params["serviceName"]?.takeIf { it.isNotBlank() },
            grpcMode = params["mode"]?.takeIf { it.isNotBlank() },
            security = security,
            sni = params["sni"]?.takeIf { it.isNotBlank() },
            fingerprint = params["fp"]?.takeIf { it.isNotBlank() },
            alpn = alpn,
            allowInsecure = isTruthy(params["allowInsecure"]) || isTruthy(params["insecure"]),
            realityPublicKey = params["pbk"]?.takeIf { it.isNotBlank() },
            realityShortId = params["sid"]?.takeIf { it.isNotBlank() },
            realitySpiderX = params["spx"]?.takeIf { it.isNotBlank() },
            rawUri = rawUri,
        )
    }

    private fun parseTrojan(rawUri: String, subscriptionId: String?): ServerProfile {
        val parsed = parseStandardUri(rawUri)
        val params = parsed.queryParams
        val name = parsed.fragment?.takeIf { it.isNotBlank() } ?: "${parsed.host}:${parsed.port}"
        val country = CountryFlagResolver.resolve(name)

        val network = params["type"]?.lowercase().orEmpty().ifEmpty { "tcp" }
        val security = params["security"]?.lowercase().orEmpty().ifEmpty { "tls" }
        val alpn = splitCommaList(params["alpn"])

        return ServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.TROJAN,
            serverAddress = parsed.host,
            serverPort = parsed.port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = parsed.userInfo,
            encryption = "none",
            network = network,
            headerType = params["headerType"]?.takeIf { it.isNotBlank() },
            host = params["host"]?.takeIf { it.isNotBlank() },
            path = params["path"]?.takeIf { it.isNotBlank() },
            grpcServiceName = params["serviceName"]?.takeIf { it.isNotBlank() },
            grpcMode = params["mode"]?.takeIf { it.isNotBlank() },
            security = security,
            sni = (params["sni"] ?: params["peer"])?.takeIf { it.isNotBlank() } ?: parsed.host,
            fingerprint = params["fp"]?.takeIf { it.isNotBlank() },
            alpn = alpn,
            allowInsecure = isTruthy(params["allowInsecure"]) || isTruthy(params["insecure"]),
            realityPublicKey = params["pbk"]?.takeIf { it.isNotBlank() },
            realityShortId = params["sid"]?.takeIf { it.isNotBlank() },
            realitySpiderX = params["spx"]?.takeIf { it.isNotBlank() },
            rawUri = rawUri,
        )
    }

    private fun parseVmess(rawUri: String, subscriptionId: String?): ServerProfile {
        val afterScheme = rawUri.removePrefix("vmess://").trim()
        // Support URI-style VMess (`vmess://uuid@host:port?type=...#name`) as well as Base64 JSON
        val beforeFragment = afterScheme.substringBefore("#")
        if (beforeFragment.contains("@")) {
            val parsed = parseStandardUri(rawUri)
            val params = parsed.queryParams
            val name = parsed.fragment?.takeIf { it.isNotBlank() } ?: "${parsed.host}:${parsed.port}"
            val country = CountryFlagResolver.resolve(name)
            val network = params["type"]?.lowercase().orEmpty().ifEmpty { "tcp" }
            val security = params["security"]?.lowercase().orEmpty().ifEmpty {
                if (isTruthy(params["tls"])) "tls" else "none"
            }
            return ServerProfile(
                id = stableProfileId(subscriptionId, rawUri),
                subscriptionId = subscriptionId,
                name = name,
                protocol = ProtocolType.VMESS,
                serverAddress = parsed.host,
                serverPort = parsed.port,
                countryCode = country?.countryCode,
                countryFlag = country?.flagEmoji,
                credential = parsed.userInfo,
                encryption = params["encryption"]?.ifEmpty { "auto" } ?: "auto",
                alterId = params["aid"]?.toIntOrNull() ?: 0,
                network = network,
                headerType = params["headerType"]?.takeIf { it.isNotBlank() },
                host = params["host"]?.takeIf { it.isNotBlank() },
                path = params["path"]?.takeIf { it.isNotBlank() },
                grpcServiceName = params["serviceName"]?.takeIf { it.isNotBlank() },
                security = security,
                sni = params["sni"]?.takeIf { it.isNotBlank() },
                fingerprint = params["fp"]?.takeIf { it.isNotBlank() },
                alpn = splitCommaList(params["alpn"]),
                allowInsecure = isTruthy(params["allowInsecure"]) || isTruthy(params["insecure"]),
                rawUri = rawUri,
            )
        }

        // Standard v2rayN Base64 JSON format
        val decodedJson = decodeBase64Safe(beforeFragment)
            ?: error("Invalid Base64 in VMess URI")

        val obj = json.parseToJsonElement(decodedJson).jsonObject
        val host = obj.str("add") ?: error("VMess missing 'add' host")
        val port = obj.intVal("port") ?: error("VMess missing 'port'")
        val uuid = obj.str("id") ?: error("VMess missing 'id'")
        val name = obj.str("ps")?.takeIf { it.isNotBlank() } ?: "$host:$port"
        val country = CountryFlagResolver.resolve(name)

        val tls = obj.str("tls")?.lowercase().orEmpty()
        val security = if (tls == "tls") "tls" else "none"

        return ServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.VMESS,
            serverAddress = host,
            serverPort = port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = uuid,
            encryption = obj.str("scy")?.ifEmpty { "auto" } ?: "auto",
            alterId = obj.intVal("aid") ?: 0,
            network = obj.str("net")?.lowercase()?.ifEmpty { "tcp" } ?: "tcp",
            headerType = obj.str("type")?.takeIf { it.isNotBlank() && it != "none" },
            host = obj.str("host")?.takeIf { it.isNotBlank() },
            path = obj.str("path")?.takeIf { it.isNotBlank() },
            grpcServiceName = obj.str("path")?.takeIf { obj.str("net").equals("grpc", true) && it.isNotBlank() },
            security = security,
            sni = obj.str("sni")?.takeIf { it.isNotBlank() } ?: obj.str("host")?.takeIf { it.isNotBlank() },
            fingerprint = obj.str("fp")?.takeIf { it.isNotBlank() },
            alpn = splitCommaList(obj.str("alpn")),
            allowInsecure = obj.str("skip-cert-verify")?.let(::isTruthy) == true,
            rawUri = rawUri,
        )
    }

    private fun parseShadowsocks(rawUri: String, subscriptionId: String?): ServerProfile {
        val withoutScheme = rawUri.removePrefix("ss://")
        val fragmentPart = withoutScheme.substringAfter("#", missingDelimiterValue = "")
        val nameDecoded = fragmentPart.takeIf { it.isNotBlank() }?.let(::urlDecode)
        val beforeFragment = withoutScheme.substringBefore("#")
        val queryStr = beforeFragment.substringAfter("?", missingDelimiterValue = "")
        val mainPart = beforeFragment.substringBefore("?").substringBefore("/")
        val params = parseQueryParams(queryStr)

        val method: String
        val password: String
        val host: String
        val port: Int

        if (mainPart.contains("@")) {
            val userPart = mainPart.substringBefore("@")
            val hostPortPart = mainPart.substringAfter("@")
            val decodedUser = if (userPart.contains(":")) {
                urlDecode(userPart)
            } else {
                decodeBase64Safe(userPart) ?: error("Invalid Base64 userinfo in ss://")
            }
            val colonIdx = decodedUser.indexOf(":")
            require(colonIdx > 0) { "Invalid Shadowsocks credentials" }
            method = decodedUser.substring(0, colonIdx)
            password = decodedUser.substring(colonIdx + 1)

            val (h, p) = splitHostPort(hostPortPart)
            host = h
            port = p
        } else {
            val decoded = decodeBase64Safe(mainPart) ?: error("Invalid legacy Base64 ss://")
            val atIdx = decoded.lastIndexOf("@")
            require(atIdx > 0) { "Invalid legacy Shadowsocks format" }
            val userPart = decoded.substring(0, atIdx)
            val hostPortPart = decoded.substring(atIdx + 1)

            val colonIdx = userPart.indexOf(":")
            require(colonIdx > 0) { "Invalid Shadowsocks credentials" }
            method = userPart.substring(0, colonIdx)
            password = userPart.substring(colonIdx + 1)

            val (h, p) = splitHostPort(hostPortPart)
            host = h
            port = p
        }

        val extras = mutableMapOf<String, String>()
        params["plugin"]?.takeIf { it.isNotBlank() }?.let { pluginSpec ->
            val parts = pluginSpec.split(";", limit = 2)
            extras["plugin"] = parts[0].trim()
            if (parts.size > 1 && parts[1].isNotBlank()) {
                extras["plugin_opts"] = parts[1].trim()
            }
        }

        val name = nameDecoded ?: "$host:$port"
        val country = CountryFlagResolver.resolve(name)

        return ServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.SHADOWSOCKS,
            serverAddress = host,
            serverPort = port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = password,
            encryption = method,
            network = "tcp",
            security = "none",
            extraParams = extras,
            rawUri = rawUri,
        )
    }

    private fun parseHysteria2(rawUri: String, subscriptionId: String?): ServerProfile {
        val parsed = parseStandardUri(rawUri)
        val params = parsed.queryParams
        val name = parsed.fragment?.takeIf { it.isNotBlank() } ?: "${parsed.host}:${parsed.port}"
        val country = CountryFlagResolver.resolve(name)

        val extras = buildMap {
            params["obfs"]?.takeIf { it.isNotBlank() && !it.equals("none", true) }?.let {
                put("obfs", it)
            }
            params["obfs-password"]?.takeIf { it.isNotBlank() }?.let {
                put("obfs_password", it)
            }
            (params["pinSHA256"] ?: params["pinsha256"])?.takeIf { it.isNotBlank() }?.let {
                put("pin_sha256", it)
            }
            params["mport"]?.takeIf { it.isNotBlank() }?.let {
                put("mport", it)
            }
            (params["up"] ?: params["upmbps"])?.let { parseMbps(it) }?.let {
                put("up_mbps", it.toString())
            }
            (params["down"] ?: params["downmbps"])?.let { parseMbps(it) }?.let {
                put("down_mbps", it.toString())
            }
        }

        return ServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.HYSTERIA2,
            serverAddress = parsed.host,
            serverPort = parsed.port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = parsed.userInfo,
            network = "udp",
            security = "tls",
            sni = params["sni"]?.takeIf { it.isNotBlank() } ?: parsed.host,
            alpn = splitCommaList(params["alpn"]),
            allowInsecure = isTruthy(params["insecure"]) || isTruthy(params["allowInsecure"]),
            extraParams = extras,
            rawUri = rawUri,
        )
    }

    private fun parseTuic(rawUri: String, subscriptionId: String?): ServerProfile {
        val parsed = parseStandardUri(rawUri)
        val params = parsed.queryParams
        val name = parsed.fragment?.takeIf { it.isNotBlank() } ?: "${parsed.host}:${parsed.port}"
        val country = CountryFlagResolver.resolve(name)

        val colonIdx = parsed.userInfo.indexOf(':')
        val uuid = if (colonIdx >= 0) parsed.userInfo.substring(0, colonIdx) else parsed.userInfo
        val password = if (colonIdx >= 0) parsed.userInfo.substring(colonIdx + 1) else ""

        val extras = buildMap {
            if (password.isNotEmpty()) put("password", password)
            params["congestion_control"]?.takeIf { it.isNotBlank() }?.let {
                put("congestion_control", it.lowercase())
            }
            params["udp_relay_mode"]?.takeIf { it.isNotBlank() }?.let {
                put("udp_relay_mode", it.lowercase())
            }
        }

        return ServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.TUIC,
            serverAddress = parsed.host,
            serverPort = parsed.port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = uuid,
            network = "udp",
            security = "tls",
            sni = params["sni"]?.takeIf { it.isNotBlank() } ?: parsed.host,
            alpn = splitCommaList(params["alpn"]).ifEmpty { listOf("h3") },
            allowInsecure = isTruthy(params["allow_insecure"]) || isTruthy(params["insecure"]),
            extraParams = extras,
            rawUri = rawUri,
        )
    }

    private fun parseWireGuardUri(rawUri: String, subscriptionId: String?): ServerProfile {
        val parsed = parseStandardUri(rawUri)
        val params = parsed.queryParams
        val name = parsed.fragment?.takeIf { it.isNotBlank() } ?: "WireGuard ${parsed.host}"
        val country = CountryFlagResolver.resolve(name)

        val extras = buildMap {
            (params["publickey"] ?: params["public_key"])?.takeIf { it.isNotBlank() }?.let {
                put("peer_public_key", it)
            }
            (params["presharedkey"] ?: params["pre_shared_key"] ?: params["psk"])?.takeIf { it.isNotBlank() }?.let {
                put("pre_shared_key", it)
            }
            (params["address"] ?: params["local_address"])?.takeIf { it.isNotBlank() }?.let {
                put("local_address", it)
            }
            params["reserved"]?.takeIf { it.isNotBlank() }?.let {
                put("reserved", it)
            }
            params["mtu"]?.toIntOrNull()?.let {
                put("mtu", it.toString())
            }
        }

        return ServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.WIREGUARD,
            serverAddress = parsed.host,
            serverPort = parsed.port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = parsed.userInfo, // private key
            network = "udp",
            security = "none",
            extraParams = extras,
            rawUri = rawUri,
        )
    }

    private fun parseWireGuardConf(confText: String, subscriptionId: String?): ServerProfile {
        var section = ""
        val iface = mutableMapOf<String, String>()
        val peer = mutableMapOf<String, String>()

        for (rawLine in confText.lineSequence()) {
            val line = rawLine.substringBefore("#").trim()
            if (line.isEmpty()) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
                continue
            }
            val eq = line.indexOf('=')
            if (eq > 0) {
                val key = line.substring(0, eq).trim().lowercase()
                val value = line.substring(eq + 1).trim()
                when (section) {
                    "interface" -> iface[key] = value
                    "peer" -> peer[key] = value
                }
            }
        }

        val privateKey = iface["privatekey"] ?: error("WireGuard .conf missing PrivateKey")
        val peerPublicKey = peer["publickey"] ?: error("WireGuard .conf missing Peer PublicKey")
        val endpoint = peer["endpoint"] ?: error("WireGuard .conf missing Peer Endpoint")
        val (host, port) = splitHostPort(endpoint)

        val extras = buildMap {
            put("peer_public_key", peerPublicKey)
            peer["presharedkey"]?.takeIf { it.isNotBlank() }?.let { put("pre_shared_key", it) }
            iface["address"]?.takeIf { it.isNotBlank() }?.let { put("local_address", it) }
            iface["mtu"]?.toIntOrNull()?.let { put("mtu", it.toString()) }
            peer["reserved"]?.takeIf { it.isNotBlank() }?.let { put("reserved", it) }
        }

        val name = "WireGuard $host"
        val country = CountryFlagResolver.resolve(name)

        return ServerProfile(
            id = stableProfileId(subscriptionId, confText),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.WIREGUARD,
            serverAddress = host,
            serverPort = port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = privateKey,
            network = "udp",
            security = "none",
            extraParams = extras,
            rawUri = confText,
        )
    }

    private fun parseSocks5(rawUri: String, subscriptionId: String?): ServerProfile {
        val parsed = parseStandardUri(rawUri, allowMissingUserInfo = true)
        val name = parsed.fragment?.takeIf { it.isNotBlank() } ?: "SOCKS5 ${parsed.host}:${parsed.port}"
        val country = CountryFlagResolver.resolve(name)
        val (user, pass) = splitUsernamePassword(parsed.userInfo)

        return ServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.SOCKS5,
            serverAddress = parsed.host,
            serverPort = parsed.port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = pass,
            network = "tcp",
            security = "none",
            extraParams = if (user.isNotEmpty()) mapOf("username" to user) else emptyMap(),
            rawUri = rawUri,
        )
    }

    private fun parseHttpProxy(rawUri: String, isHttps: Boolean, subscriptionId: String?): ServerProfile {
        val parsed = parseStandardUri(rawUri, allowMissingUserInfo = true)
        val name = parsed.fragment?.takeIf { it.isNotBlank() }
            ?: "${if (isHttps) "HTTPS" else "HTTP"} ${parsed.host}:${parsed.port}"
        val country = CountryFlagResolver.resolve(name)
        val (user, pass) = splitUsernamePassword(parsed.userInfo)

        return ServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = ProtocolType.HTTP,
            serverAddress = parsed.host,
            serverPort = parsed.port,
            countryCode = country?.countryCode,
            countryFlag = country?.flagEmoji,
            credential = pass,
            network = "tcp",
            security = if (isHttps) "tls" else "none",
            sni = if (isHttps) parsed.host else null,
            extraParams = if (user.isNotEmpty()) mapOf("username" to user) else emptyMap(),
            rawUri = rawUri,
        )
    }

    private fun parseSingBoxJsonOutbounds(
        rawJson: String,
        subscriptionId: String?,
    ): List<ServerProfile> = runCatching {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val outbounds = root["outbounds"]?.jsonArray ?: return emptyList()

        outbounds.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val type = obj.str("type")?.lowercase() ?: return@mapNotNull null
            val protocol = when (type) {
                "vless" -> ProtocolType.VLESS
                "vmess" -> ProtocolType.VMESS
                "trojan" -> ProtocolType.TROJAN
                "shadowsocks" -> ProtocolType.SHADOWSOCKS
                "hysteria2" -> ProtocolType.HYSTERIA2
                "tuic" -> ProtocolType.TUIC
                "wireguard" -> ProtocolType.WIREGUARD
                "socks" -> ProtocolType.SOCKS5
                "http" -> ProtocolType.HTTP
                else -> return@mapNotNull null
            }

            val host = obj.str("server") ?: return@mapNotNull null
            val port = obj.intVal("server_port") ?: return@mapNotNull null
            val tag = obj.str("tag")?.takeIf { it.isNotBlank() } ?: "$host:$port"
            val country = CountryFlagResolver.resolve(tag)

            val tlsObj = obj["tls"] as? JsonObject
            val tlsEnabled = (tlsObj?.get("enabled") as? JsonPrimitive)?.booleanOrNull == true
            val realityObj = tlsObj?.get("reality") as? JsonObject
            val realityEnabled = (realityObj?.get("enabled") as? JsonPrimitive)?.booleanOrNull == true
            val utlsObj = tlsObj?.get("utls") as? JsonObject
            val transportObj = obj["transport"] as? JsonObject

            val security = when {
                realityEnabled -> "reality"
                tlsEnabled -> "tls"
                else -> "none"
            }
            val alpn = (tlsObj?.get("alpn") as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .orEmpty()

            val credential = when (protocol) {
                ProtocolType.VLESS, ProtocolType.VMESS, ProtocolType.TUIC -> obj.str("uuid") ?: return@mapNotNull null
                ProtocolType.TROJAN, ProtocolType.SHADOWSOCKS, ProtocolType.HYSTERIA2 -> obj.str("password") ?: ""
                ProtocolType.WIREGUARD -> obj.str("private_key") ?: return@mapNotNull null
                ProtocolType.SOCKS5, ProtocolType.HTTP -> obj.str("password") ?: ""
            }
            val encryption = when (protocol) {
                ProtocolType.SHADOWSOCKS -> obj.str("method") ?: "2022-blake3-aes-128-gcm"
                ProtocolType.VMESS -> obj.str("security") ?: "auto"
                else -> "none"
            }
            val extras = mutableMapOf<String, String>()
            obj.str("username")?.takeIf { it.isNotBlank() }?.let { extras["username"] = it }
            if (protocol == ProtocolType.TUIC) {
                obj.str("password")?.let { extras["password"] = it }
                obj.str("congestion_control")?.let { extras["congestion_control"] = it }
                obj.str("udp_relay_mode")?.let { extras["udp_relay_mode"] = it }
            }
            if (protocol == ProtocolType.HYSTERIA2) {
                val obfsObj = obj["obfs"] as? JsonObject
                obfsObj?.str("type")?.let { extras["obfs"] = it }
                obfsObj?.str("password")?.let { extras["obfs_password"] = it }
                obj.intVal("up_mbps")?.let { extras["up_mbps"] = it.toString() }
                obj.intVal("down_mbps")?.let { extras["down_mbps"] = it.toString() }
            }
            val syntheticUri = "${protocol.scheme}://$credential@$host:$port#$tag"

            ServerProfile(
                id = stableProfileId(subscriptionId, syntheticUri),
                subscriptionId = subscriptionId,
                name = tag,
                protocol = protocol,
                serverAddress = host,
                serverPort = port,
                countryCode = country?.countryCode,
                countryFlag = country?.flagEmoji,
                credential = credential,
                encryption = encryption,
                flow = obj.str("flow"),
                alterId = obj.intVal("alter_id") ?: 0,
                network = transportObj?.str("type")?.lowercase() ?: "tcp",
                host = transportObj?.str("host")
                    ?: (transportObj?.get("headers") as? JsonObject)?.str("Host"),
                path = transportObj?.str("path"),
                grpcServiceName = transportObj?.str("service_name"),
                security = security,
                sni = tlsObj?.str("server_name"),
                fingerprint = utlsObj?.str("fingerprint"),
                alpn = alpn,
                allowInsecure = (tlsObj?.get("insecure") as? JsonPrimitive)?.booleanOrNull == true,
                realityPublicKey = realityObj?.str("public_key"),
                realityShortId = realityObj?.str("short_id"),
                extraParams = extras,
                rawUri = syntheticUri,
            )
        }
    }.getOrDefault(emptyList())

    private data class ParsedUriParts(
        val userInfo: String,
        val host: String,
        val port: Int,
        val queryParams: Map<String, String>,
        val fragment: String?,
    )

    private fun parseStandardUri(
        rawUri: String,
        allowMissingUserInfo: Boolean = false,
    ): ParsedUriParts {
        val afterScheme = rawUri.substringAfter("://")
        val fragment = if (afterScheme.contains("#")) {
            urlDecode(afterScheme.substringAfter("#")).trim()
        } else {
            null
        }
        val beforeFragment = afterScheme.substringBefore("#")
        val queryStr = if (beforeFragment.contains("?")) {
            beforeFragment.substringAfter("?")
        } else {
            ""
        }
        val authority = beforeFragment.substringBefore("?").substringBefore("/").trim()
        val atIdx = authority.lastIndexOf("@")
        if (atIdx <= 0 && !allowMissingUserInfo) {
            error("Missing userinfo in URI")
        }

        val userInfo = if (atIdx > 0) urlDecode(authority.substring(0, atIdx)) else ""
        val hostPort = if (atIdx > 0) authority.substring(atIdx + 1) else authority
        val (host, port) = splitHostPort(hostPort)

        return ParsedUriParts(
            userInfo = userInfo,
            host = host,
            port = port,
            queryParams = parseQueryParams(queryStr),
            fragment = fragment,
        )
    }

    private fun parseQueryParams(queryStr: String): Map<String, String> = buildMap {
        if (queryStr.isNotEmpty()) {
            for (pair in queryStr.split("&")) {
                if (pair.isBlank()) continue
                val eqIdx = pair.indexOf("=")
                if (eqIdx > 0) {
                    val key = urlDecode(pair.substring(0, eqIdx)).trim()
                    val value = urlDecode(pair.substring(eqIdx + 1)).trim()
                    put(key, value)
                }
            }
        }
    }

    private fun splitHostPort(hostPort: String): Pair<String, Int> {
        val clean = hostPort.trim().trimEnd('/')
        return if (clean.startsWith("[")) {
            val closeBracket = clean.indexOf("]")
            require(closeBracket > 1) { "Invalid IPv6 host: $clean" }
            val host = clean.substring(1, closeBracket)
            val portStr = clean.substring(closeBracket + 1).removePrefix(":")
            val port = portStr.toIntOrNull() ?: error("Invalid port in $clean")
            host to port
        } else {
            val colonIdx = clean.lastIndexOf(":")
            require(colonIdx > 0) { "Missing port in $clean" }
            val host = clean.substring(0, colonIdx).trim()
            val port = clean.substring(colonIdx + 1).trim().toIntOrNull()
                ?: error("Invalid port in $clean")
            host to port
        }
    }

    private fun splitUsernamePassword(userInfo: String): Pair<String, String> {
        if (userInfo.isEmpty()) return "" to ""
        val decoded = if (!userInfo.contains(":")) {
            decodeBase64Safe(userInfo)?.takeIf { it.contains(":") } ?: userInfo
        } else {
            userInfo
        }
        val idx = decoded.indexOf(":")
        return if (idx >= 0) {
            decoded.substring(0, idx) to decoded.substring(idx + 1)
        } else {
            decoded to ""
        }
    }

    private fun parseMbps(raw: String): Int? {
        val digits = Regex("""\d+""").find(raw)?.value ?: return null
        return digits.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun splitCommaList(value: String?): List<String> =
        value?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    private fun isTruthy(value: String?): Boolean =
        value == "1" || value.equals("true", ignoreCase = true)

    private fun looksLikeWireGuardConf(text: String): Boolean =
        text.contains("[Interface]", ignoreCase = true) && text.contains("[Peer]", ignoreCase = true)

    private fun looksLikeProxyList(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("vless://") ||
            lower.contains("vmess://") ||
            lower.contains("trojan://") ||
            lower.contains("ss://") ||
            lower.contains("hysteria2://") ||
            lower.contains("hy2://") ||
            lower.contains("tuic://") ||
            lower.contains("wireguard://") ||
            lower.contains("wg://") ||
            lower.contains("socks://") ||
            lower.contains("socks5://")
    }

    private fun stableProfileId(subscriptionId: String?, rawUri: String): String {
        val seed = "${subscriptionId.orEmpty()}|$rawUri"
        return UUID.nameUUIDFromBytes(seed.toByteArray(StandardCharsets.UTF_8)).toString()
    }

    private fun urlDecode(value: String): String =
        runCatching { URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name()) }
            .getOrDefault(value)

    private fun decodeBase64Safe(input: String): String? {
        val normalized = input
            .replace("\n", "")
            .replace("\r", "")
            .replace(" ", "")
            .replace("-", "+")
            .replace("_", "/")
            .let { str ->
                val pad = (4 - str.length % 4) % 4
                str + "=".repeat(pad)
            }
        return runCatching {
            String(Base64.getDecoder().decode(normalized), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.intVal(key: String): Int? =
        (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }
}
