package app.querr.lumix.desktop.core

import app.querr.lumix.desktop.model.DesktopServerProfile
import app.querr.lumix.desktop.model.DesktopUserInfo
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
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Synchronized 1:1 with Android's `ProxyUriParser`, plus full Windows support for:
 * - VLESS (`vless://` — tcp, ws, grpc, httpupgrade, h2/http, xhttp/splithttp (`mode` + `extra`), quic, TLS, XTLS-Vision, REALITY, `fm`)
 * - VMess (`vmess://` — Base64 JSON & URI formats)
 * - Trojan (`trojan://` — tcp, ws, grpc, httpupgrade, TLS, REALITY, `fm`)
 * - Shadowsocks (`ss://` — SIP002, legacy Base64, 2022 ciphers, plugin/plugin_opts)
 * - Hysteria2 (`hysteria2://`, `hy2://` — sni, alpn, insecure/allowInsecure, obfs/obfs-password, pinSHA256, up/down mbps, ports/mport)
 * - Hysteria v1 (`hysteria://` — auth/auth_str, peer/sni, obfs/obfsParam, alpn, insecure, upmbps/downmbps, ports/mport)
 * - TUIC v5 (`tuic://` — uuid:password, congestion_control, udp_relay_mode, alpn, sni, allow_insecure)
 * - WireGuard (`wireguard://`, `wg://`, and INI `[Interface]` + `[Peer]` `.conf` files)
 * - SOCKS5 (`socks://`, `socks5://`) & HTTP(S) (`http://`, `https://`)
 * - sing-box JSON `outbounds`
 */
object DesktopProxyParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val supportedSchemes = setOf(
        "vless", "vmess", "trojan", "ss",
        "hysteria2", "hy2", "hysteria",
        "tuic", "wireguard", "wg",
        "socks", "socks5", "http", "https",
    )

    fun ensureHydrated(profile: DesktopServerProfile): DesktopServerProfile {
        if (profile.rawOutboundJson != null || profile.rawUri.isBlank()) return profile

        val rawHasXhttpExtras = ("type=xhttp" in profile.rawUri || "type=splithttp" in profile.rawUri) &&
            ("xhttp_mode" !in profile.extraParams && "xhttp_extra" !in profile.extraParams)
        val rawHasDirtyDesc = "?serverDescription=" in profile.name
        val needsHydration = profile.credential.isEmpty() ||
            (profile.sni == null && "sni=" in profile.rawUri) ||
            rawHasXhttpExtras ||
            rawHasDirtyDesc

        if (!needsHydration) return profile

        val reparsed = parseSingleUri(profile.rawUri, profile.subscriptionId) ?: return profile
        val cleanName = if (rawHasDirtyDesc || profile.name.isBlank()) reparsed.name else profile.name
        return reparsed.copy(
            id = profile.id,
            subscriptionId = profile.subscriptionId,
            name = cleanName,
            countryFlag = profile.countryFlag ?: reparsed.countryFlag,
            latencyMs = profile.latencyMs,
        )
    }

    fun parsePayload(rawText: String, subscriptionId: String? = null): List<DesktopServerProfile> {
        val trimmed = rawText.trimStart('\uFEFF').trim()
        if (trimmed.isEmpty()) return emptyList()

        if (looksLikeWireGuardConf(trimmed)) {
            return listOfNotNull(runCatching { parseWireGuardConf(trimmed, subscriptionId) }.getOrNull())
        }

        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val fromJson = parseSingBoxJson(trimmed, subscriptionId)
            if (fromJson.isNotEmpty()) return fromJson
        }

        val direct = parseLines(trimmed, subscriptionId)
        if (direct.isNotEmpty()) return direct

        val decoded = decodeBase64Safe(trimmed)?.trimStart('\uFEFF')?.trim() ?: return emptyList()
        if (looksLikeWireGuardConf(decoded)) {
            return listOfNotNull(runCatching { parseWireGuardConf(decoded, subscriptionId) }.getOrNull())
        }
        if (decoded.startsWith("{") || decoded.startsWith("[")) {
            val fromDecodedJson = parseSingBoxJson(decoded, subscriptionId)
            if (fromDecodedJson.isNotEmpty()) return fromDecodedJson
        }
        return parseLines(decoded, subscriptionId)
    }

    private fun parseLines(text: String, subscriptionId: String?): List<DesktopServerProfile> {
        return text.lineSequence()
            .map { it.trimStart('\uFEFF').trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("://") }
            .mapNotNull { parseSingleUri(it, subscriptionId) }
            .toList()
    }

    fun parseSingleUri(rawUri: String, subscriptionId: String? = null): DesktopServerProfile? = runCatching {
        val trimmed = rawUri.trimStart('\uFEFF').trim()
        if (trimmed.isEmpty()) return null
        if (looksLikeWireGuardConf(trimmed)) {
            return parseWireGuardConf(trimmed, subscriptionId)
        }
        val scheme = trimmed.substringBefore("://", "").lowercase()
        if (scheme !in supportedSchemes) return null

        when (scheme) {
            "vless" -> parseVless(trimmed, subscriptionId)
            "vmess" -> parseVmess(trimmed, subscriptionId)
            "trojan" -> parseTrojan(trimmed, subscriptionId)
            "ss" -> parseShadowsocks(trimmed, subscriptionId)
            "hysteria2", "hy2" -> parseHysteria2(trimmed, subscriptionId)
            "hysteria" -> parseHysteriaV1(trimmed, subscriptionId)
            "tuic" -> parseTuic(trimmed, subscriptionId)
            "wireguard", "wg" -> parseWireGuardUri(trimmed, subscriptionId)
            "socks", "socks5" -> parseSocks5(trimmed, subscriptionId)
            "http" -> parseHttpProxy(trimmed, isHttps = false, subscriptionId = subscriptionId)
            "https" -> parseHttpProxy(trimmed, isHttps = true, subscriptionId = subscriptionId)
            else -> null
        }
    }.getOrNull()

    private fun parseVless(rawUri: String, subscriptionId: String?): DesktopServerProfile {
        val parsed = parseStandardUri(rawUri)
        val params = parsed.queryParams
        val name = formatDisplayName(parsed.fragment, "${parsed.host}:${parsed.port}")
        val network = (params.ci("type") ?: params.ci("network"))?.lowercase().orEmpty().ifEmpty { "tcp" }
        val security = params.ci("security")?.lowercase().orEmpty().ifEmpty { "none" }

        val extras = buildMap {
            params.ci("mode")?.takeIf { it.isNotBlank() }?.let { put("xhttp_mode", it) }
            params.ci("extra")?.takeIf { it.isNotBlank() }?.let { put("xhttp_extra", it) }
            params.ci("fm")?.takeIf { it.isNotBlank() }?.let { put("fm", it) }
        }

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "vless",
            serverAddress = parsed.host,
            serverPort = parsed.port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = parsed.userInfo,
            encryption = params.ci("encryption")?.ifBlank { "none" } ?: "none",
            flow = params.ci("flow")?.takeIf { it.isNotBlank() },
            network = network,
            headerType = params.ci("headerType")?.takeIf { it.isNotBlank() },
            host = params.ci("host")?.takeIf { it.isNotBlank() },
            path = params.ci("path")?.takeIf { it.isNotBlank() },
            grpcServiceName = (params.ci("serviceName") ?: params.ci("service_name"))?.takeIf { it.isNotBlank() },
            grpcMode = params.ci("mode")?.takeIf { it.isNotBlank() },
            security = security,
            sni = (params.ci("sni") ?: params.ci("peer"))?.takeIf { it.isNotBlank() },
            fingerprint = (params.ci("fp") ?: params.ci("fingerprint"))?.takeIf { it.isNotBlank() },
            alpn = splitCommaList(params.ci("alpn")),
            allowInsecure = isTruthy(params.ci("allowInsecure")) || isTruthy(params.ci("insecure")) || isTruthy(params.ci("allow_insecure")),
            realityPublicKey = params.ci("pbk")?.takeIf { it.isNotBlank() },
            realityShortId = params.ci("sid")?.takeIf { it.isNotBlank() },
            realitySpiderX = params.ci("spx")?.takeIf { it.isNotBlank() },
            extraParams = extras,
        )
    }

    private fun parseTrojan(rawUri: String, subscriptionId: String?): DesktopServerProfile {
        val parsed = parseStandardUri(rawUri)
        val params = parsed.queryParams
        val name = formatDisplayName(parsed.fragment, "${parsed.host}:${parsed.port}")
        val network = (params.ci("type") ?: params.ci("network"))?.lowercase().orEmpty().ifEmpty { "tcp" }
        val security = params.ci("security")?.lowercase().orEmpty().ifEmpty { "tls" }

        val extras = buildMap {
            params.ci("mode")?.takeIf { it.isNotBlank() }?.let { put("xhttp_mode", it) }
            params.ci("extra")?.takeIf { it.isNotBlank() }?.let { put("xhttp_extra", it) }
            params.ci("fm")?.takeIf { it.isNotBlank() }?.let { put("fm", it) }
        }

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "trojan",
            serverAddress = parsed.host,
            serverPort = parsed.port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = parsed.userInfo,
            encryption = "none",
            network = network,
            headerType = params.ci("headerType")?.takeIf { it.isNotBlank() },
            host = params.ci("host")?.takeIf { it.isNotBlank() },
            path = params.ci("path")?.takeIf { it.isNotBlank() },
            grpcServiceName = (params.ci("serviceName") ?: params.ci("service_name"))?.takeIf { it.isNotBlank() },
            grpcMode = params.ci("mode")?.takeIf { it.isNotBlank() },
            security = security,
            sni = (params.ci("sni") ?: params.ci("peer"))?.takeIf { it.isNotBlank() } ?: parsed.host,
            fingerprint = (params.ci("fp") ?: params.ci("fingerprint"))?.takeIf { it.isNotBlank() },
            alpn = splitCommaList(params.ci("alpn")),
            allowInsecure = isTruthy(params.ci("allowInsecure")) || isTruthy(params.ci("insecure")) || isTruthy(params.ci("allow_insecure")),
            realityPublicKey = params.ci("pbk")?.takeIf { it.isNotBlank() },
            realityShortId = params.ci("sid")?.takeIf { it.isNotBlank() },
            realitySpiderX = params.ci("spx")?.takeIf { it.isNotBlank() },
            extraParams = extras,
        )
    }

    private fun parseVmess(rawUri: String, subscriptionId: String?): DesktopServerProfile {
        val afterScheme = rawUri.substringAfter("://").trim()
        val beforeFragment = afterScheme.substringBefore("#")

        if (beforeFragment.contains("@")) {
            val parsed = parseStandardUri(rawUri)
            val params = parsed.queryParams
            val name = formatDisplayName(parsed.fragment, "${parsed.host}:${parsed.port}")
            val network = (params.ci("type") ?: params.ci("network"))?.lowercase().orEmpty().ifEmpty { "tcp" }
            val security = params.ci("security")?.lowercase().orEmpty().ifEmpty {
                if (isTruthy(params.ci("tls"))) "tls" else "none"
            }
            val extras = buildMap {
                params.ci("mode")?.takeIf { it.isNotBlank() }?.let { put("xhttp_mode", it) }
                params.ci("extra")?.takeIf { it.isNotBlank() }?.let { put("xhttp_extra", it) }
                params.ci("fm")?.takeIf { it.isNotBlank() }?.let { put("fm", it) }
            }
            return DesktopServerProfile(
                id = stableProfileId(subscriptionId, rawUri),
                subscriptionId = subscriptionId,
                name = name,
                protocol = "vmess",
                serverAddress = parsed.host,
                serverPort = parsed.port,
                rawUri = rawUri,
                countryFlag = resolveFlag(name),
                credential = parsed.userInfo,
                encryption = (params.ci("encryption") ?: params.ci("scy"))?.ifBlank { "auto" } ?: "auto",
                alterId = params.ci("aid")?.toIntOrNull() ?: 0,
                network = network,
                headerType = params.ci("headerType")?.takeIf { it.isNotBlank() },
                host = params.ci("host")?.takeIf { it.isNotBlank() },
                path = params.ci("path")?.takeIf { it.isNotBlank() },
                grpcServiceName = (params.ci("serviceName") ?: params.ci("service_name"))?.takeIf { it.isNotBlank() },
                security = security,
                sni = params.ci("sni")?.takeIf { it.isNotBlank() },
                fingerprint = (params.ci("fp") ?: params.ci("fingerprint"))?.takeIf { it.isNotBlank() },
                alpn = splitCommaList(params.ci("alpn")),
                allowInsecure = isTruthy(params.ci("allowInsecure")) || isTruthy(params.ci("insecure")),
                extraParams = extras,
            )
        }

        val decoded = decodeBase64Safe(beforeFragment) ?: error("Invalid Base64 in VMess URI")
        val obj = json.parseToJsonElement(decoded).jsonObject
        val server = obj.str("add")?.takeIf { it.isNotBlank() } ?: error("VMess missing 'add'")
        val port = obj.intVal("port") ?: 443
        val uuid = obj.str("id")?.takeIf { it.isNotBlank() } ?: error("VMess missing 'id'")
        val fragmentName = afterScheme.substringAfter("#", "").takeIf { it.isNotBlank() }?.let(::urlDecodeStrict)
        val rawName = obj.str("ps")?.takeIf { it.isNotBlank() } ?: fragmentName
        val name = formatDisplayName(rawName, "$server:$port")
        val tls = obj.str("tls")?.lowercase().orEmpty()
        val security = if (tls == "tls") "tls" else "none"
        val net = obj.str("net")?.lowercase()?.ifEmpty { "tcp" } ?: "tcp"

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "vmess",
            serverAddress = server,
            serverPort = port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = uuid,
            encryption = obj.str("scy")?.ifBlank { "auto" } ?: "auto",
            alterId = obj.intVal("aid") ?: 0,
            network = net,
            headerType = obj.str("type")?.takeIf { it.isNotBlank() && !it.equals("none", true) },
            host = obj.str("host")?.takeIf { it.isNotBlank() },
            path = obj.str("path")?.takeIf { it.isNotBlank() },
            grpcServiceName = (obj.str("serviceName") ?: obj.str("path"))?.takeIf { net == "grpc" && it.isNotBlank() },
            security = security,
            sni = obj.str("sni")?.takeIf { it.isNotBlank() } ?: obj.str("host")?.takeIf { it.isNotBlank() },
            fingerprint = obj.str("fp")?.takeIf { it.isNotBlank() },
            alpn = splitCommaList(obj.str("alpn")),
            allowInsecure = obj.str("skip-cert-verify")?.let(::isTruthy) == true ||
                obj.str("allowInsecure")?.let(::isTruthy) == true,
        )
    }

    private fun parseShadowsocks(rawUri: String, subscriptionId: String?): DesktopServerProfile {
        val withoutScheme = rawUri.substringAfter("://")
        val fragmentPart = withoutScheme.substringAfter("#", "")
        val nameDecoded = fragmentPart.takeIf { it.isNotBlank() }?.let(::urlDecodeStrict)
        val beforeFragment = withoutScheme.substringBefore("#")
        val queryStr = beforeFragment.substringAfter("?", "")
        val mainPart = beforeFragment.substringBefore("?").substringBefore("/")
        val params = parseQueryMap(queryStr)

        val method: String
        val password: String
        val host: String
        val port: Int

        if ("@" in mainPart) {
            val userPart = mainPart.substringBefore("@")
            val hostPortPart = mainPart.substringAfter("@")
            val decodedUser = if (":" in userPart) {
                urlDecodeStrict(userPart)
            } else {
                decodeBase64Safe(userPart) ?: error("Invalid Base64 userinfo in ss://")
            }
            val colonIdx = decodedUser.indexOf(':')
            require(colonIdx > 0) { "Invalid Shadowsocks credentials" }
            method = decodedUser.substring(0, colonIdx)
            password = decodedUser.substring(colonIdx + 1)
            val hp = splitHostPortWithHopping(hostPortPart, defaultPort = 8388)
            host = hp.host
            port = hp.port
        } else {
            val decoded = decodeBase64Safe(mainPart) ?: error("Invalid legacy Base64 ss://")
            val atIdx = decoded.lastIndexOf('@')
            require(atIdx > 0) { "Invalid legacy Shadowsocks format" }
            val userPart = decoded.substring(0, atIdx)
            val hostPortPart = decoded.substring(atIdx + 1)
            val colonIdx = userPart.indexOf(':')
            require(colonIdx > 0) { "Invalid Shadowsocks credentials" }
            method = userPart.substring(0, colonIdx)
            password = userPart.substring(colonIdx + 1)
            val hp = splitHostPortWithHopping(hostPortPart, defaultPort = 8388)
            host = hp.host
            port = hp.port
        }

        val extras = buildMap {
            params.ci("plugin")?.takeIf { it.isNotBlank() }?.let { pluginSpec ->
                val parts = pluginSpec.split(";", limit = 2)
                put("plugin", parts[0].trim())
                if (parts.size > 1 && parts[1].isNotBlank()) {
                    put("plugin_opts", parts[1].trim())
                }
            }
        }
        val name = formatDisplayName(nameDecoded, "$host:$port")

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "shadowsocks",
            serverAddress = host,
            serverPort = port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = password,
            encryption = method,
            network = "tcp",
            security = "none",
            extraParams = extras,
        )
    }

    private fun parseHysteria2(rawUri: String, subscriptionId: String?): DesktopServerProfile {
        val parsed = parseStandardUri(rawUri, allowMissingUserInfo = true)
        val params = parsed.queryParams
        val name = formatDisplayName(parsed.fragment, "${parsed.host}:${parsed.port}")
        val auth = parsed.userInfo.ifBlank { params.ci("auth") ?: params.ci("password") ?: "" }
        val hoppingPorts = (params.ci("mport") ?: params.ci("ports") ?: parsed.portHoppingSpec)?.takeIf { it.isNotBlank() }

        val extras = buildMap {
            params.ci("obfs")?.takeIf { it.isNotBlank() && !it.equals("none", true) && !it.equals("plain", true) }?.let {
                put("obfs", it)
            }
            (params.ci("obfs-password") ?: params.ci("obfs_password"))?.takeIf { it.isNotBlank() }?.let {
                put("obfs_password", it)
            }
            (params.ci("pinSHA256") ?: params.ci("pin_sha256"))?.takeIf { it.isNotBlank() }?.let {
                put("pin_sha256", it)
            }
            hoppingPorts?.let { put("mport", it) }
            (params.ci("up") ?: params.ci("upmbps") ?: params.ci("up_mbps"))?.let(::parseMbps)?.let {
                put("up_mbps", it.toString())
            }
            (params.ci("down") ?: params.ci("downmbps") ?: params.ci("down_mbps"))?.let(::parseMbps)?.let {
                put("down_mbps", it.toString())
            }
            params.ci("fm")?.takeIf { it.isNotBlank() }?.let { put("fm", it) }
        }

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "hysteria2",
            serverAddress = parsed.host,
            serverPort = parsed.port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = auth,
            network = "udp",
            security = "tls",
            sni = (params.ci("sni") ?: params.ci("peer"))?.takeIf { it.isNotBlank() } ?: parsed.host,
            alpn = splitCommaList(params.ci("alpn")),
            allowInsecure = isTruthy(params.ci("insecure")) ||
                isTruthy(params.ci("allowInsecure")) ||
                isTruthy(params.ci("allow_insecure")) ||
                isTruthy(params.ci("skip-cert-verify")),
            extraParams = extras,
        )
    }

    private fun parseHysteriaV1(rawUri: String, subscriptionId: String?): DesktopServerProfile {
        val parsed = parseStandardUri(rawUri, allowMissingUserInfo = true)
        val params = parsed.queryParams
        val name = formatDisplayName(parsed.fragment, "${parsed.host}:${parsed.port}")
        val auth = (params.ci("auth") ?: params.ci("auth_str"))?.takeIf { it.isNotBlank() } ?: parsed.userInfo
        val hoppingPorts = (params.ci("mport") ?: params.ci("ports") ?: parsed.portHoppingSpec)?.takeIf { it.isNotBlank() }

        val rawObfs = params.ci("obfs")?.trim().orEmpty()
        val obfsParam = (params.ci("obfsParam") ?: params.ci("obfs-password") ?: params.ci("obfs_password"))?.trim().orEmpty()
        val effectiveObfs = when {
            obfsParam.isNotEmpty() -> obfsParam
            rawObfs.isNotEmpty() && !rawObfs.equals("none", true) && !rawObfs.equals("plain", true) && !rawObfs.equals("xplus", true) -> rawObfs
            else -> null
        }

        val extras = buildMap {
            effectiveObfs?.let { put("obfs", it) }
            hoppingPorts?.let { put("mport", it) }
            (params.ci("upmbps") ?: params.ci("up") ?: params.ci("up_mbps"))?.let(::parseMbps)?.let {
                put("up_mbps", it.toString())
            }
            (params.ci("downmbps") ?: params.ci("down") ?: params.ci("down_mbps"))?.let(::parseMbps)?.let {
                put("down_mbps", it.toString())
            }
        }

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "hysteria",
            serverAddress = parsed.host,
            serverPort = parsed.port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = auth,
            network = "udp",
            security = "tls",
            sni = (params.ci("peer") ?: params.ci("sni"))?.takeIf { it.isNotBlank() } ?: parsed.host,
            alpn = splitCommaList(params.ci("alpn")),
            allowInsecure = isTruthy(params.ci("insecure")) ||
                isTruthy(params.ci("allowInsecure")) ||
                isTruthy(params.ci("allow_insecure")),
            extraParams = extras,
        )
    }

    private fun parseTuic(rawUri: String, subscriptionId: String?): DesktopServerProfile {
        val parsed = parseStandardUri(rawUri)
        val params = parsed.queryParams
        val name = formatDisplayName(parsed.fragment, "${parsed.host}:${parsed.port}")
        val colonIdx = parsed.userInfo.indexOf(':')
        val uuid = if (colonIdx >= 0) parsed.userInfo.substring(0, colonIdx) else parsed.userInfo
        val pass = if (colonIdx >= 0) parsed.userInfo.substring(colonIdx + 1) else (params.ci("password") ?: "")

        val extras = buildMap {
            if (pass.isNotEmpty()) put("password", pass)
            params.ci("congestion_control")?.takeIf { it.isNotBlank() }?.let { put("congestion_control", it.lowercase()) }
            params.ci("udp_relay_mode")?.takeIf { it.isNotBlank() }?.let { put("udp_relay_mode", it.lowercase()) }
        }

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "tuic",
            serverAddress = parsed.host,
            serverPort = parsed.port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = uuid,
            network = "udp",
            security = "tls",
            sni = (params.ci("sni") ?: params.ci("peer"))?.takeIf { it.isNotBlank() } ?: parsed.host,
            alpn = splitCommaList(params.ci("alpn")).ifEmpty { listOf("h3") },
            allowInsecure = isTruthy(params.ci("allow_insecure")) || isTruthy(params.ci("insecure")) || isTruthy(params.ci("allowInsecure")),
            extraParams = extras,
        )
    }

    private fun parseWireGuardUri(rawUri: String, subscriptionId: String?): DesktopServerProfile {
        val parsed = parseStandardUri(rawUri, defaultPort = 51820)
        val params = parsed.queryParams
        val name = formatDisplayName(parsed.fragment, "WireGuard ${parsed.host}")

        val extras = buildMap {
            (params.ci("publickey") ?: params.ci("public_key"))?.takeIf { it.isNotBlank() }?.let { put("peer_public_key", it) }
            (params.ci("presharedkey") ?: params.ci("pre_shared_key") ?: params.ci("psk"))?.takeIf { it.isNotBlank() }?.let { put("pre_shared_key", it) }
            (params.ci("address") ?: params.ci("local_address"))?.takeIf { it.isNotBlank() }?.let { put("local_address", it) }
            params.ci("reserved")?.takeIf { it.isNotBlank() }?.let { put("reserved", it) }
            params.ci("mtu")?.toIntOrNull()?.let { put("mtu", it.toString()) }
        }

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "wireguard",
            serverAddress = parsed.host,
            serverPort = parsed.port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = parsed.userInfo,
            network = "udp",
            security = "none",
            extraParams = extras,
        )
    }

    private fun parseWireGuardConf(confText: String, subscriptionId: String?): DesktopServerProfile {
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
        val hp = splitHostPortWithHopping(endpoint, defaultPort = 51820)

        val extras = buildMap {
            put("peer_public_key", peerPublicKey)
            peer["presharedkey"]?.takeIf { it.isNotBlank() }?.let { put("pre_shared_key", it) }
            iface["address"]?.takeIf { it.isNotBlank() }?.let { put("local_address", it) }
            iface["mtu"]?.toIntOrNull()?.let { put("mtu", it.toString()) }
            peer["reserved"]?.takeIf { it.isNotBlank() }?.let { put("reserved", it) }
        }
        val name = "WireGuard ${hp.host}"

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, confText),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "wireguard",
            serverAddress = hp.host,
            serverPort = hp.port,
            rawUri = confText,
            countryFlag = resolveFlag(name),
            credential = privateKey,
            network = "udp",
            security = "none",
            extraParams = extras,
        )
    }

    private fun parseSocks5(rawUri: String, subscriptionId: String?): DesktopServerProfile {
        val parsed = parseStandardUri(rawUri, allowMissingUserInfo = true, defaultPort = 1080)
        val name = formatDisplayName(parsed.fragment, "SOCKS5 ${parsed.host}:${parsed.port}")
        val (user, pass) = splitUsernamePassword(parsed.userInfo)

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = "socks",
            serverAddress = parsed.host,
            serverPort = parsed.port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = pass,
            network = "tcp",
            security = "none",
            extraParams = if (user.isNotEmpty()) mapOf("username" to user) else emptyMap(),
        )
    }

    private fun parseHttpProxy(rawUri: String, isHttps: Boolean, subscriptionId: String?): DesktopServerProfile {
        val parsed = parseStandardUri(rawUri, allowMissingUserInfo = true, defaultPort = if (isHttps) 443 else 8080)
        val name = formatDisplayName(
            parsed.fragment,
            "${if (isHttps) "HTTPS" else "HTTP"} ${parsed.host}:${parsed.port}",
        )
        val (user, pass) = splitUsernamePassword(parsed.userInfo)

        return DesktopServerProfile(
            id = stableProfileId(subscriptionId, rawUri),
            subscriptionId = subscriptionId,
            name = name,
            protocol = if (isHttps) "https" else "http",
            serverAddress = parsed.host,
            serverPort = parsed.port,
            rawUri = rawUri,
            countryFlag = resolveFlag(name),
            credential = pass,
            network = "tcp",
            security = if (isHttps) "tls" else "none",
            sni = if (isHttps) parsed.host else null,
            extraParams = if (user.isNotEmpty()) mapOf("username" to user) else emptyMap(),
        )
    }

    private fun parseSingBoxJson(rawJson: String, subscriptionId: String?): List<DesktopServerProfile> = runCatching {
        val element = json.parseToJsonElement(rawJson)
        val outbounds = when (element) {
            is JsonArray -> element
            is JsonObject -> element["outbounds"]?.jsonArray ?: return emptyList()
            else -> return emptyList()
        }
        val skipTypes = setOf("direct", "block", "dns", "selector", "urltest")

        outbounds.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val type = obj.str("type")?.lowercase() ?: return@mapNotNull null
            if (type in skipTypes) return@mapNotNull null

            val server = obj.str("server") ?: return@mapNotNull null
            val port = obj.intVal("server_port") ?: 443
            val tag = obj.str("tag")?.takeIf { it.isNotBlank() } ?: "${type.uppercase()} $server:$port"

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

            val credential = obj.str("uuid")
                ?: obj.str("password")
                ?: obj.str("auth_str")
                ?: obj.str("private_key")
                ?: ""

            val encryption = when (type) {
                "shadowsocks" -> obj.str("method") ?: "2022-blake3-aes-128-gcm"
                "vmess" -> obj.str("security") ?: "auto"
                else -> "none"
            }

            val extras = buildMap {
                obj.str("username")?.takeIf { it.isNotBlank() }?.let { put("username", it) }
                if (type == "tuic") {
                    obj.str("password")?.let { put("password", it) }
                    obj.str("congestion_control")?.let { put("congestion_control", it) }
                    obj.str("udp_relay_mode")?.let { put("udp_relay_mode", it) }
                }
                if (type == "hysteria2" || type == "hysteria") {
                    val obfsEl = obj["obfs"]
                    if (obfsEl is JsonObject) {
                        obfsEl.str("type")?.let { put("obfs", it) }
                        obfsEl.str("password")?.let { put("obfs_password", it) }
                    } else if (obfsEl is JsonPrimitive) {
                        obfsEl.contentOrNull?.takeIf { it.isNotBlank() }?.let { put("obfs", it) }
                    }
                    obj.intVal("up_mbps")?.let { put("up_mbps", it.toString()) }
                    obj.intVal("down_mbps")?.let { put("down_mbps", it.toString()) }
                    val serverPorts = (obj["server_ports"] as? JsonArray)
                        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                        ?.joinToString(",")
                    if (!serverPorts.isNullOrBlank()) put("mport", serverPorts)
                }
            }
            val syntheticUri = "$type://$server:$port#$tag"

            DesktopServerProfile(
                id = stableProfileId(subscriptionId, syntheticUri + obj.toString().hashCode()),
                subscriptionId = subscriptionId,
                name = tag,
                protocol = type,
                serverAddress = server,
                serverPort = port,
                rawUri = syntheticUri,
                countryFlag = resolveFlag(tag),
                credential = credential,
                encryption = encryption,
                flow = obj.str("flow"),
                alterId = obj.intVal("alter_id") ?: 0,
                network = transportObj?.str("type")?.lowercase() ?: "tcp",
                host = transportObj?.str("host") ?: (transportObj?.get("headers") as? JsonObject)?.str("Host"),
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
                rawOutboundJson = obj.toString(),
            )
        }
    }.getOrDefault(emptyList())

    private fun formatDisplayName(rawFragment: String?, fallback: String): String {
        val frag = rawFragment?.trim()?.takeIf { it.isNotEmpty() } ?: return fallback
        if ("?serverDescription=" !in frag) return frag
        val baseTitle = frag.substringBefore("?serverDescription=").trim()
        val encodedDesc = frag.substringAfter("?serverDescription=").substringBefore("&").trim()
        val decodedDesc = decodeBase64Safe(encodedDesc)?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            baseTitle.isNotEmpty() && decodedDesc != null -> "$baseTitle · $decodedDesc"
            baseTitle.isNotEmpty() -> baseTitle
            else -> fallback
        }
    }

    fun parseUserInfo(headerValue: String?): DesktopUserInfo? {
        if (headerValue.isNullOrBlank()) return null
        val pairs = headerValue.split(";").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else part.substring(0, idx).trim().lowercase() to (part.substring(idx + 1).trim().toLongOrNull() ?: 0L)
        }.toMap()
        if (pairs.isEmpty()) return null
        return DesktopUserInfo(
            uploadBytes = pairs["upload"] ?: 0L,
            downloadBytes = pairs["download"] ?: 0L,
            totalBytes = pairs["total"] ?: 0L,
            expireTimestampSec = pairs["expire"] ?: 0L,
        )
    }

    fun parseQueryParams(rawUri: String): Map<String, String> {
        val query = rawUri.substringAfter("?", "").substringBefore("#")
        if (query.isBlank()) return emptyMap()
        return parseQueryMap(query).mapKeys { it.key.lowercase() }
    }

    private fun parseQueryMap(queryStr: String): Map<String, String> = buildMap {
        if (queryStr.isNotEmpty()) {
            for (pair in queryStr.split("&")) {
                if (pair.isBlank()) continue
                val eqIdx = pair.indexOf('=')
                if (eqIdx > 0) {
                    val key = urlDecodeStrict(pair.substring(0, eqIdx)).trim()
                    val value = urlDecodeStrict(pair.substring(eqIdx + 1)).trim()
                    put(key, value)
                }
            }
        }
    }

    private fun Map<String, String>.ci(key: String): String? =
        this[key] ?: entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value

    private data class ParsedUriParts(
        val userInfo: String,
        val host: String,
        val port: Int,
        val portHoppingSpec: String?,
        val queryParams: Map<String, String>,
        val fragment: String?,
    )

    private fun parseStandardUri(
        rawUri: String,
        allowMissingUserInfo: Boolean = false,
        defaultPort: Int = 443,
    ): ParsedUriParts {
        val afterScheme = rawUri.substringAfter("://")
        val fragment = if ("#" in afterScheme) {
            urlDecodeStrict(afterScheme.substringAfter("#")).trim()
        } else {
            null
        }
        val beforeFragment = afterScheme.substringBefore("#")
        val queryStr = if ("?" in beforeFragment) beforeFragment.substringAfter("?") else ""
        val authority = beforeFragment.substringBefore("?").substringBefore("/").trim()
        val atIdx = authority.lastIndexOf('@')
        if (atIdx <= 0 && !allowMissingUserInfo) {
            error("Missing userinfo in URI")
        }

        val userInfo = if (atIdx > 0) urlDecodeStrict(authority.substring(0, atIdx)) else ""
        val hostPort = if (atIdx > 0) authority.substring(atIdx + 1) else authority
        val hp = splitHostPortWithHopping(hostPort, defaultPort = defaultPort)

        return ParsedUriParts(
            userInfo = userInfo,
            host = hp.host,
            port = hp.port,
            portHoppingSpec = hp.hoppingSpec,
            queryParams = parseQueryMap(queryStr),
            fragment = fragment,
        )
    }

    private data class HostPortResult(
        val host: String,
        val port: Int,
        val hoppingSpec: String? = null,
    )

    private fun splitHostPortWithHopping(hostPort: String, defaultPort: Int = 443): HostPortResult {
        val clean = hostPort.trim().removeSuffix("/")
        val host: String
        val rawPortSpec: String
        if (clean.startsWith("[")) {
            val endBracket = clean.indexOf(']')
            require(endBracket > 1) { "Invalid IPv6 host: $clean" }
            host = clean.substring(1, endBracket)
            rawPortSpec = clean.substring(endBracket + 1).removePrefix(":").trim()
        } else {
            val colonIdx = clean.lastIndexOf(':')
            if (colonIdx <= 0) {
                require(clean.isNotBlank()) { "Missing host" }
                return HostPortResult(clean, defaultPort, null)
            }
            host = clean.substring(0, colonIdx).trim()
            rawPortSpec = clean.substring(colonIdx + 1).trim()
        }
        require(host.isNotBlank()) { "Empty host" }
        if (rawPortSpec.isEmpty()) return HostPortResult(host, defaultPort, null)

        val directPort = rawPortSpec.toIntOrNull()
        if (directPort != null && directPort in 1..65535) {
            return HostPortResult(host, directPort, null)
        }
        val firstDigits = Regex("""\d+""").find(rawPortSpec)?.value?.toIntOrNull() ?: defaultPort
        val hopping = if ('-' in rawPortSpec || ',' in rawPortSpec) rawPortSpec else null
        return HostPortResult(host, firstDigits.coerceIn(1, 65535), hopping)
    }

    fun splitHostPort(hostPort: String): Pair<String, Int>? = runCatching {
        val res = splitHostPortWithHopping(hostPort, defaultPort = 443)
        res.host to res.port
    }.getOrNull()

    private fun splitUsernamePassword(userInfo: String): Pair<String, String> {
        if (userInfo.isEmpty()) return "" to ""
        val decoded = if (":" !in userInfo) {
            decodeBase64Safe(userInfo)?.takeIf { ":" in it } ?: userInfo
        } else {
            userInfo
        }
        val idx = decoded.indexOf(':')
        return if (idx >= 0) {
            decoded.substring(0, idx) to decoded.substring(idx + 1)
        } else {
            decoded to ""
        }
    }

    fun decodeBase64Safe(input: String): String? {
        val clean = input.replace("\n", "").replace("\r", "").replace(" ", "").trim()
        if (clean.isEmpty()) return null
        val normalized = clean.replace('-', '+').replace('_', '/')
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            1 -> return null
            else -> normalized
        }
        return runCatching {
            String(Base64.getDecoder().decode(padded), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun parseMbps(raw: String): Int? =
        Regex("""\d+""").find(raw)?.value?.toIntOrNull()?.takeIf { it > 0 }

    private fun splitCommaList(value: String?): List<String> =
        value?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    private fun isTruthy(value: String?): Boolean =
        value == "1" || value.equals("true", ignoreCase = true) || value.equals("yes", ignoreCase = true)

    private fun looksLikeWireGuardConf(text: String): Boolean =
        text.contains("[Interface]", ignoreCase = true) && text.contains("[Peer]", ignoreCase = true)

    private fun stableProfileId(subscriptionId: String?, rawUri: String): String {
        val seed = "${subscriptionId.orEmpty()}|$rawUri"
        return UUID.nameUUIDFromBytes(seed.toByteArray(StandardCharsets.UTF_8)).toString()
    }

    private fun urlDecodeStrict(value: String): String =
        runCatching { URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8) }
            .getOrDefault(value)

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.intVal(key: String): Int? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.intOrNull ?: prim.contentOrNull?.toIntOrNull()
    }

    private fun resolveFlag(name: String): String? {
        var i = 0
        while (i < name.length) {
            val cp1 = name.codePointAt(i)
            val c1 = Character.charCount(cp1)
            if (cp1 in 0x1F1E6..0x1F1FF && i + c1 < name.length) {
                val cp2 = name.codePointAt(i + c1)
                if (cp2 in 0x1F1E6..0x1F1FF) {
                    return String(intArrayOf(cp1, cp2), 0, 2)
                }
            }
            i += c1
        }
        val lower = name.lowercase()
        return when {
            "герман" in lower || "german" in lower || "frankfurt" in lower -> "🇩🇪"
            "нидерл" in lower || "netherland" in lower || "amsterdam" in lower -> "🇳🇱"
            "финлянд" in lower || "finland" in lower || "helsinki" in lower -> "🇫🇮"
            "сша" in lower || "usa" in lower || "united states" in lower -> "🇺🇸"
            "великобрит" in lower || "london" in lower || "united kingdom" in lower -> "🇬🇧"
            "франц" in lower || "france" in lower || "paris" in lower -> "🇫🇷"
            "турц" in lower || "turkey" in lower || "istanbul" in lower -> "🇹🇷"
            "казах" in lower || "kazakh" in lower || "almaty" in lower -> "🇰🇿"
            "польш" in lower || "poland" in lower || "warsaw" in lower -> "🇵🇱"
            "швец" in lower || "sweden" in lower || "stockholm" in lower -> "🇸🇪"
            "эстон" in lower || "estonia" in lower || "tallinn" in lower -> "🇪🇪"
            "сингапур" in lower || "singapore" in lower -> "🇸🇬"
            "япон" in lower || "japan" in lower || "tokyo" in lower -> "🇯🇵"
            else -> null
        }
    }
}

object DesktopSubscriptionHeaderParser {
    fun parseTitle(
        profileTitleHeader: String?,
        contentDispositionHeader: String?,
        fallbackUrl: String,
    ): String {
        profileTitleHeader?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            if (raw.startsWith("base64:", ignoreCase = true)) {
                val b64 = raw.substringAfter(":").trim()
                DesktopProxyParser.decodeBase64Safe(b64)?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
            }
            return runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8) }.getOrDefault(raw)
        }

        contentDispositionHeader?.let { header ->
            val utf8Match = Regex("""filename\*=UTF-8''([^;\s]+)""", RegexOption.IGNORE_CASE).find(header)
            if (utf8Match != null) {
                val decoded = runCatching {
                    URLDecoder.decode(utf8Match.groupValues[1], StandardCharsets.UTF_8)
                }.getOrNull()
                if (!decoded.isNullOrBlank()) return decoded
            }
            val plainMatch = Regex("""filename="?([^";]+)"?""", RegexOption.IGNORE_CASE).find(header)
            if (plainMatch != null) {
                val name = plainMatch.groupValues[1].trim()
                if (name.isNotEmpty()) return name
            }
        }

        return runCatching { java.net.URI(fallbackUrl).host?.removePrefix("www.") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Подписка"
    }

    fun parseDescription(headerValue: String?): String? {
        val raw = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (raw.startsWith("base64:", ignoreCase = true)) {
            val b64 = raw.substringAfter(":").trim()
            return DesktopProxyParser.decodeBase64Safe(b64)?.trim()?.takeIf { it.isNotBlank() }
        }
        return raw
    }

    fun parseOptionalUrl(headerValue: String?): String? {
        val raw = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (raw.startsWith("http://", true) || raw.startsWith("https://", true) || raw.startsWith("tg://", true)) {
            raw
        } else {
            null
        }
    }

    fun parseUpdateIntervalHours(headerValue: String?): Int? =
        headerValue?.trim()?.toIntOrNull()?.takeIf { it > 0 }
}

object DesktopFormatters {
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 Б"
        val units = arrayOf("Б", "КБ", "МБ", "ГБ", "ТБ")
        var value = bytes.toDouble()
        var unitIndex = 0
        while (value >= 1024.0 && unitIndex < units.lastIndex) {
            value /= 1024.0
            unitIndex++
        }
        return if (unitIndex == 0) {
            "${bytes} Б"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIndex])
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 Б/с"
        val units = arrayOf("Б/с", "КБ/с", "МБ/с", "ГБ/с")
        var value = bytesPerSec.toDouble()
        var unitIndex = 0
        while (value >= 1024.0 && unitIndex < units.lastIndex) {
            value /= 1024.0
            unitIndex++
        }
        return if (unitIndex <= 1) {
            String.format(Locale.US, "%.0f %s", value, units[unitIndex])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIndex])
        }
    }

    fun formatExpireDate(timestampSec: Long?): String {
        if (timestampSec == null || timestampSec <= 0L) return "Бессрочно"
        val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        return sdf.format(Date(timestampSec * 1000L))
    }

    fun formatDuration(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600
        val minutes = (totalSec % 3600) / 60
        val seconds = totalSec % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}
