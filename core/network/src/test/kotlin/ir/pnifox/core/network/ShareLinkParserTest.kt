package ir.pnifox.core.network

import ir.pnifox.core.model.ProxyProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class ShareLinkParserTest {

    @Test
    fun `parses vless reality and toggles soldier spoof`() {
        val link = "vless://9105dd95-eff8-4a04-9381-b531a8e2cdf1@example.com:443?type=ws&security=tls&sni=cdn.example.com#NodeOne"
        val parsed = ShareLinkParser.parseBatch(link)
        assertEquals(1, parsed.size)
        val p = parsed.first()
        assertEquals(ProxyProtocol.VLESS, p.protocol)
        assertEquals("example.com", p.address)
        assertEquals(443, p.port)
        assertEquals("NodeOne", p.name)

        val spoofed = ShareLinkParser.toggleSoldierSniSpoof(p)
        assertTrue(spoofed.spoofLocalhost40443)
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `parses vmess and base64 batch subscription`() {
        val vmessJson = """{"v":"2","ps":"IR-Node","add":"1.2.3.4","port":"8443","id":"uuid-1","net":"ws","sni":"sub.host"}"""
        val vmessUri = "vmess://${Base64.encode(vmessJson.encodeToByteArray())}"
        val hy2Uri = "hy2://pass123@hy.example.com:443?sni=bing.com#HyNode"
        val subPayload = Base64.encode("$vmessUri\n$hy2Uri".encodeToByteArray())

        val results = ShareLinkParser.parseBatch(subPayload)
        assertEquals(2, results.size)
        assertEquals(ProxyProtocol.VMESS, results[0].protocol)
        assertEquals(ProxyProtocol.HYSTERIA2, results[1].protocol)
        assertEquals(8443, results[0].port)
    }

    @Test
    fun `parses full xray masque json config`() {
        val masqueJson = """
            {
              "remarks": "Irancell-H2-1 @otaqe_pni",
              "log": { "loglevel": "warning" },
              "inbounds": [
                { "tag": "socks", "listen": "127.0.0.1", "port": 10808, "protocol": "socks" }
              ],
              "outbounds": [
                {
                  "tag": "proxy",
                  "protocol": "masque",
                  "settings": { "address": "162.159.198.2", "port": 443 },
                  "streamSettings": {
                    "method": "masque",
                    "masqueSettings": {
                      "warp": {
                        "privateKey": "TEST_PRIV",
                        "publicKey": "TEST_PUB",
                        "address": ["172.16.0.2/32"]
                      }
                    },
                    "security": "tls",
                    "tlsSettings": { "serverName": "speed.cloudflare.com", "alpn": ["h2"] }
                  }
                },
                { "tag": "direct", "protocol": "freedom" }
              ]
            }
        """.trimIndent()

        val parsed = ShareLinkParser.parseBatch(masqueJson)
        assertEquals(1, parsed.size)
        val p = parsed.first()
        assertEquals("Irancell-H2-1 @otaqe_pni", p.name)
        assertEquals(ProxyProtocol.MASQUE, p.protocol)
        assertEquals("162.159.198.2", p.address)
        assertEquals(443, p.port)
        assertEquals("speed.cloudflare.com", p.sni)
        assertTrue(p.rawUri.startsWith("{"))
    }

    @Test
    fun `quick edit updates sni and raw masque json remarks and host cleanly`() {
        val masqueJson = """
            {"remarks":"OldName","outbounds":[{"tag":"proxy","protocol":"masque","settings":{"address":"162.159.198.2","port":443},"streamSettings":{"method":"masque","security":"tls","tlsSettings":{"serverName":"speed.cloudflare.com"}}}]}
        """.trimIndent()
        val orig = ShareLinkParser.parseBatch(masqueJson).first()
        val edited = ShareLinkParser.applyQuickEdit(
            existing = orig,
            name = "EditedName",
            address = "162.159.192.9",
            port = 8443,
            secret = "",
            sni = "custom.sni.example",
            transport = "masque",
            pathOrServiceName = "",
            tlsFingerprint = "chrome",
            realityPublicKey = "",
            realityShortId = "",
            fragmentEnabled = true,
            spoofLocalhost40443 = true,
            spoofFakeSni = "spoof.fake.example",
        )
        assertEquals("EditedName", edited.name)
        assertEquals("162.159.192.9", edited.address)
        assertEquals(8443, edited.port)
        assertEquals("custom.sni.example", edited.sni)
        assertEquals("spoof.fake.example", edited.spoofFakeSni)
        assertTrue(edited.rawUri.contains("\"custom.sni.example\""))
        assertTrue(edited.rawUri.contains("\"162.159.192.9\""))
    }

    @Test
    fun `mhr share codec roundtrips and version comparator orders semver cleanly`() {
        val mhr = ir.pnifox.core.model.MhrSettings(
            mode = ir.pnifox.core.model.MhrMode.APPS_SCRIPT,
            scriptIds = listOf("AKfycbxTestDeployment123"),
            authKey = "secret123",
            googleIp = "216.239.38.120",
            frontDomain = "scholar.google.com",
        )
        val uri = MhrShareCodec.encode(mhr)
        assertTrue(uri.startsWith(MhrShareCodec.PREFIX))
        val decoded = MhrShareCodec.decode(uri).getOrThrow()
        assertEquals(listOf("AKfycbxTestDeployment123"), decoded.scriptIds)
        assertEquals("secret123", decoded.authKey)
        assertEquals("scholar.google.com", decoded.frontDomain)

        assertTrue(VersionComparator.isRemoteNewer("2.0.0-phase1", "v2.0.0"))
        assertTrue(VersionComparator.isRemoteNewer("2.0.0", "v2.1.0"))
        assertTrue(!VersionComparator.isRemoteNewer("2.1.0", "v2.0.9"))
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `parses clash yaml, singbox json, unicode remarks, legacy ss, and commented base64 subscriptions`() {
        // 1. Commented Base64 subscription with https:// in comment (previously skipped Base64 decode)
        val unicodeVless = "vless://11111111-1111-1111-1111-111111111111@de.example.com:443?security=tls&sni=cdn.de.com#سرور آلمان 🇩🇪"
        val legacySs = "ss://${Base64.encode("chacha20-ietf-poly1305:pw@1.2.3.4:8388".encodeToByteArray())}#Legacy SS Node"
        val payload = "# Support: https://t.me/otaqe_pni\n" + Base64.encode("$unicodeVless\n$legacySs".encodeToByteArray())
        val fromSub = ShareLinkParser.parseBatch(payload)
        assertEquals(2, fromSub.size)
        assertEquals("سرور آلمان 🇩🇪", fromSub[0].name)
        assertEquals(ProxyProtocol.SHADOWSOCKS, fromSub[1].protocol)
        assertEquals("chacha20-ietf-poly1305:pw", fromSub[1].secret)

        // 2. Clash YAML proxies block
        val clashYaml = """
            port: 7890
            proxies:
              - name: "Clash-VLESS"
                type: vless
                server: edge.clash.example
                port: 8443
                uuid: 22222222-2222-2222-2222-222222222222
                servername: front.example.com
                network: ws
              - {name: "Clash-Hy2", type: hysteria2, server: hy.example.com, port: 443, password: "secret", sni: "hy.sni"}
        """.trimIndent()
        val fromYaml = ShareLinkParser.parseBatch(clashYaml)
        assertEquals(2, fromYaml.size)
        assertEquals("Clash-VLESS", fromYaml[0].name)
        assertEquals(ProxyProtocol.HYSTERIA2, fromYaml[1].protocol)

        // 3. Sing-box JSON outbounds
        val singBoxJson = """
            {"outbounds":[{"type":"direct","tag":"direct"},{"type":"vless","tag":"SB-Node","server":"sb.example.com","server_port":443,"uuid":"33333333-3333-3333-3333-333333333333","tls":{"enabled":true,"server_name":"sb.sni"}}]}
        """.trimIndent()
        val fromSb = ShareLinkParser.parseBatch(singBoxJson)
        assertEquals(1, fromSb.size)
        assertEquals("SB-Node", fromSb[0].name)
        assertEquals("sb.sni", fromSb[0].sni)
    }

    @Test
    fun parsesAetherShareLinkRoundTrip() {
        val aether = ir.pnifox.core.model.AetherSettings(
            endpointIp = "162.159.198.2",
            endpointPort = 443,
            sni = "speed.cloudflare.com",
            fragmentEnabled = true,
            psiphonEnabled = true,
            psiphonExitCountry = "DE",
        )
        val uri = ShareLinkParser.encodeAetherShareUri(aether, name = "Irancell-DE-Test")
        assertTrue(uri.startsWith("aether://"))
        val parsed = ShareLinkParser.parseBatch(uri)
        assertEquals(1, parsed.size)
        val p = parsed.first()
        assertEquals(ProxyProtocol.AETHER, p.protocol)
        assertEquals("Irancell-DE-Test", p.name)
        assertEquals("162.159.198.2", p.address)
        assertEquals(443, p.port)
        val decoded = ShareLinkParser.decodeAetherSharePayload(p.rawUri)!!
        assertEquals("DE", decoded.psiphonExitCountry)
        assertTrue(decoded.fragmentEnabled)
    }

    @Test
    fun `parses sing-box 1_14 endpoints and strips inline yaml comments outside quotes`() {
        val sbEndpoints = """
            {
              "endpoints": [
                {
                  "type": "wireguard",
                  "tag": "WG-114",
                  "private_key": "PRIV_KEY",
                  "peers": [{ "address": "162.159.192.1", "port": 2408, "public_key": "PUB_KEY" }]
                }
              ],
              "outbounds": [{ "type": "direct", "tag": "direct" }]
            }
        """.trimIndent()
        val wgProfiles = ShareLinkParser.parseBatch(sbEndpoints)
        assertEquals(1, wgProfiles.size)
        assertEquals(ProxyProtocol.WIREGUARD, wgProfiles[0].protocol)
        assertEquals("WG-114", wgProfiles[0].name)
        assertEquals("162.159.192.1", wgProfiles[0].address)
        assertEquals(2408, wgProfiles[0].port)
        assertEquals("PUB_KEY", wgProfiles[0].realityPublicKey)

        val commentedYaml = """
            proxies:
              - name: "Hash # Inside Quotes" # trailing comment
                type: vless
                server: edge.yaml.example # server note
                port: 443 # tls port
                uuid: 44444444-4444-4444-4444-444444444444
                servername: sni.yaml.example # sni note
        """.trimIndent()
        val parsedYaml = ShareLinkParser.parseBatch(commentedYaml)
        assertEquals(1, parsedYaml.size)
        assertEquals("Hash # Inside Quotes", parsedYaml[0].name)
        assertEquals("edge.yaml.example", parsedYaml[0].address)
        assertEquals(443, parsedYaml[0].port)
        assertEquals("sni.yaml.example", parsedYaml[0].sni)
    }
}