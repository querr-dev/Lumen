package app.querr.lumix.core.parser

import app.querr.lumix.domain.model.ProtocolType
import app.querr.lumix.domain.model.RoutingMode
import app.querr.lumix.vpn.core.CoreConfigBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyUriParserTest {

    private val parser = ProxyUriParser()
    private val configBuilder = CoreConfigBuilder()

    @Test
    fun `parses VLESS Reality Vision URI with country flag`() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@de.example.com:443" +
            "?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com" +
            "&fp=chrome&pbk=PublicKey123&sid=ab12cd&type=tcp#%F0%9F%87%A9%F0%9F%87%AA%20Frankfurt%2001"

        val profile = parser.parse(uri).getOrThrow()

        assertEquals(ProtocolType.VLESS, profile.protocol)
        assertEquals("de.example.com", profile.serverAddress)
        assertEquals(443, profile.serverPort)
        assertEquals("xtls-rprx-vision", profile.flow)
        assertTrue(profile.isReality)
        assertEquals("DE", profile.countryCode)
        assertEquals("🇩🇪", profile.countryFlag)
    }

    @Test
    fun `parses Hysteria2 URI with obfs and bandwidth`() {
        val uri = "hy2://secretPass@fi.example.com:8443?obfs=salamander&obfs-password=obfsKey&sni=fi.example.com&insecure=1&up=50&down=200#Finland%20HY2"
        val profile = parser.parse(uri).getOrThrow()

        assertEquals(ProtocolType.HYSTERIA2, profile.protocol)
        assertEquals("secretPass", profile.credential)
        assertEquals("salamander", profile.extraParams["obfs"])
        assertEquals("obfsKey", profile.extraParams["obfs_password"])
        assertEquals("50", profile.extraParams["up_mbps"])
        assertEquals("200", profile.extraParams["down_mbps"])
        assertTrue(profile.allowInsecure)

        val json = configBuilder.buildConfig(profile, RoutingMode.ALL_TRAFFIC)
        assertTrue(json.contains("\"type\": \"hysteria2\""))
        assertTrue(json.contains("\"salamander\""))
    }

    @Test
    fun `parses TUIC v5 URI`() {
        val uri = "tuic://uuid-1234:myPass@nl.example.com:443?congestion_control=bbr&alpn=h3&sni=nl.example.com&udp_relay_mode=quic#Netherlands%20TUIC"
        val profile = parser.parse(uri).getOrThrow()

        assertEquals(ProtocolType.TUIC, profile.protocol)
        assertEquals("uuid-1234", profile.credential)
        assertEquals("myPass", profile.extraParams["password"])
        assertEquals("bbr", profile.extraParams["congestion_control"])
        assertEquals("quic", profile.extraParams["udp_relay_mode"])

        val json = configBuilder.buildConfig(profile, RoutingMode.BYPASS_RU_AND_LAN)
        assertTrue(json.contains("\"type\": \"tuic\""))
    }

    @Test
    fun `parses WireGuard INI conf and builds sing-box endpoint`() {
        val conf = """
            [Interface]
            PrivateKey = PRIVKEY123=
            Address = 10.66.66.2/32
            MTU = 1280

            [Peer]
            PublicKey = PUBKEY456=
            Endpoint = 1.2.3.4:51820
        """.trimIndent()

        val profile = parser.parse(conf).getOrThrow()
        assertEquals(ProtocolType.WIREGUARD, profile.protocol)
        assertEquals("1.2.3.4", profile.serverAddress)
        assertEquals(51820, profile.serverPort)
        assertEquals("PRIVKEY123=", profile.credential)
        assertEquals("PUBKEY456=", profile.extraParams["peer_public_key"])

        val json = configBuilder.buildConfig(profile, RoutingMode.ALL_TRAFFIC)
        assertTrue(json.contains("\"endpoints\""))
        assertTrue(json.contains("\"type\": \"wireguard\""))
    }

    @Test
    fun `parses SOCKS5 and HTTP proxies with credentials`() {
        val socks = parser.parse("socks5://user:pass@proxy.example.com:1080#My%20Socks").getOrThrow()
        assertEquals(ProtocolType.SOCKS5, socks.protocol)
        assertEquals("user", socks.extraParams["username"])
        assertEquals("pass", socks.credential)

        val http = parser.parse("https://alice:secret@http.example.com:8080#HTTPS%20Proxy").getOrThrow()
        assertEquals(ProtocolType.HTTP, http.protocol)
        assertEquals("alice", http.extraParams["username"])
        assertEquals("secret", http.credential)
        assertEquals("tls", http.security)
    }

    @Test
    fun `parses Subscription-Userinfo header`() {
        val header = "upload=1073741824; download=2147483648; total=10737418240; expire=1893456000"
        val info = SubscriptionHeaderParser.parseUserInfo(header)

        assertNotNull(info)
        assertEquals(3_221_225_472L, info!!.usedBytes)
        assertEquals(10_737_418_240L, info.totalBytes)
        assertEquals(1_893_456_000L, info.expireTimestampSec)
        assertEquals(0.3f, info.usageFraction, 0.001f)
    }
}
