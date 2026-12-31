package ir.pnifox.core.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OpenVpnConfigBuilderTest {

    @Test
    fun parseZipBundleExtractsTunnelBearProfileAndSharedCerts() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("openvpn/CACertificate.crt"))
            zos.write("-----BEGIN CERTIFICATE-----\nCA\n-----END CERTIFICATE-----".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("openvpn/UserCertificate.crt"))
            zos.write("-----BEGIN CERTIFICATE-----\nUSER\n-----END CERTIFICATE-----".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("openvpn/PrivateKey.key"))
            zos.write("-----BEGIN PRIVATE KEY-----\nKEY\n-----END PRIVATE KEY-----".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("openvpn/TunnelBear Germany.ovpn"))
            zos.write(
                """
                client
                dev tun
                proto udp
                remote de.lazerpenguin.com 443
                cipher AES-256-GCM
                auth SHA256
                ca CACertificate.crt
                cert UserCertificate.crt
                key PrivateKey.key
                auth-user-pass
                """.trimIndent().toByteArray(),
            )
            zos.closeEntry()

            // Zip Slip attempt must be ignored safely
            zos.putNextEntry(ZipEntry("../evil.ovpn"))
            zos.write("remote evil.example 443".toByteArray())
            zos.closeEntry()
        }

        val servers = OpenVpnConfigBuilder.parseZipBundle(baos.toByteArray())
        assertEquals(1, servers.size)
        val de = servers.first()
        assertEquals("Germany", de.name)
        assertEquals("DE", de.countryCode)
        assertEquals("de.lazerpenguin.com", de.host)
        assertEquals(443, de.port)
        assertEquals("udp", de.proto)
        assertEquals("AES-256-GCM", de.cipher)
        assertEquals("SHA256", de.auth)
        assertTrue(de.caPem.contains("BEGIN CERTIFICATE"))
        assertTrue(de.certPem.contains("USER"))
        assertTrue(de.keyPem.contains("KEY"))
    }

    @Test
    fun parseInlineOvpnAndBuildSingBoxConfigForcesTcpWhenChained() {
        val ovpn = """
            client
            proto udp
            remote us.lazerpenguin.com 443
            cipher AES-256-CBC
            auth SHA256
            <ca>
            -----BEGIN CERTIFICATE-----
            CA_INLINE
            -----END CERTIFICATE-----
            </ca>
        """.trimIndent()
        val parsed = OpenVpnConfigBuilder.parseSingleOvpn("TunnelBear United States.ovpn", ovpn)
        assertNotNull(parsed)
        assertEquals("US", parsed!!.countryCode)

        val chainedJson = OpenVpnConfigBuilder.buildSingBoxOpenVpnConfig(
            server = parsed,
            username = "bear@example.com",
            password = "secret",
            localSocksPort = 10820,
            upstreamSocksPort = 10864,
            caPath = "/data/user/0/ir.pnifox.app/files/tunnelbear/ca.pem",
        )
        assertTrue(chainedJson.contains("\"type\": \"openvpn-client\""))
        assertTrue(chainedJson.contains("\"network\": \"tcp\""))
        assertTrue(chainedJson.contains("\"detour\": \"upstream-socks\""))
        assertTrue(chainedJson.contains("\"server_port\": 10864"))
        org.junit.Assert.assertFalse(chainedJson.contains("\"udp_fragment\": true"))
        assertTrue(chainedJson.contains("\"ip_version\": 6"))
        assertTrue(chainedJson.contains("\"type\": \"https\""))
        assertTrue(chainedJson.contains("\"server\": \"1.1.1.1\""))
        assertTrue(chainedJson.contains("\"path\": \"/dns-query\""))
        assertTrue(chainedJson.contains("\"tag\": \"bootstrap-dns\""))
        assertTrue(chainedJson.contains("\"domain_resolver\": \"bootstrap-dns\""))
        assertTrue(chainedJson.contains("\"default_domain_resolver\": \"bootstrap-dns\""))

        val warpAutoJson = OpenVpnConfigBuilder.buildSingBoxOpenVpnConfig(
            server = parsed,
            username = "bear@example.com",
            password = "secret",
            localSocksPort = 10820,
            upstreamSocksPort = 10872,
            caPath = "/data/user/0/ir.pnifox.app/files/tunnelbear/ca.pem",
            upstreamSupportsUdp = true,
        )
        assertTrue(warpAutoJson.contains("\"network\": \"tcp\""))

        val warpExplicitUdpJson = OpenVpnConfigBuilder.buildSingBoxOpenVpnConfig(
            server = parsed,
            username = "bear@example.com",
            password = "secret",
            localSocksPort = 10820,
            upstreamSocksPort = 10872,
            protocolOverride = "udp",
            caPath = "/data/user/0/ir.pnifox.app/files/tunnelbear/ca.pem",
            upstreamSupportsUdp = true,
        )
        assertTrue(warpExplicitUdpJson.contains("\"network\": \"udp\""))

        // Direct mode uses IP-literal DoH bootstrap-dns (no empty direct detour) and drops unpaired client_certificate_path
        val directJson = OpenVpnConfigBuilder.buildSingBoxOpenVpnConfig(
            server = parsed,
            username = "bear@example.com",
            password = "secret",
            localSocksPort = 10820,
            upstreamSocksPort = null,
            caPath = "/tmp/ca.pem",
            clientCertPath = "/tmp/user.crt",
            clientKeyPath = "",
        )
        assertTrue(directJson.contains("\"server\": \"1.1.1.1\""))
        assertTrue(directJson.contains("\"server_name\": \"cloudflare-dns.com\""))
        assertTrue(!directJson.contains("\"detour\": \"direct\""))
        assertTrue(directJson.contains("\"tag\": \"bootstrap-dns\""))
        assertTrue(directJson.contains("\"tag\": \"ovpn-dns\""))
        assertTrue(directJson.contains("\"type\": \"udp\""))
        assertTrue(directJson.contains("\"server_port\": 53"))
        assertTrue(directJson.contains("\"type\": \"https\""))
        assertTrue(directJson.contains("\"server_port\": 443"))
        assertTrue(!directJson.contains("client_certificate_path"))
        assertTrue(directJson.contains("AES-256-CBC"))
        assertTrue(directJson.contains("\"level\": \"warn\""))
    }

    @Test
    fun parseZipBundleAppliesExternalPrivateKeyZipWhenKeyMissingFromOpenVpnZip() {
        val ovpnZip = ByteArrayOutputStream()
        ZipOutputStream(ovpnZip).use { zos ->
            zos.putNextEntry(ZipEntry("openvpn/CACertificate.crt"))
            zos.write("-----BEGIN CERTIFICATE-----\nCA\n-----END CERTIFICATE-----".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("openvpn/UserCertificate.crt"))
            zos.write("-----BEGIN CERTIFICATE-----\nUSER\n-----END CERTIFICATE-----".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("openvpn/TunnelBear Germany.ovpn"))
            zos.write("client\nproto udp\nremote de.lazerpenguin.com 443\ncipher AES-256-CBC\nca CACertificate.crt\ncert UserCertificate.crt\n".toByteArray())
            zos.closeEntry()
        }
        val keyZip = ByteArrayOutputStream()
        ZipOutputStream(keyZip).use { zos ->
            zos.putNextEntry(ZipEntry("PrivateKey.key"))
            zos.write("-----BEGIN PRIVATE KEY-----\nEXTERNAL_KEY\n-----END PRIVATE KEY-----".toByteArray())
            zos.closeEntry()
        }
        val extractedKey = OpenVpnConfigBuilder.extractPrivateKeyPem(keyZip.toByteArray())
        assertTrue(extractedKey.contains("EXTERNAL_KEY"))
        val servers = OpenVpnConfigBuilder.parseZipBundle(ovpnZip.toByteArray(), extraKeyPem = extractedKey)
        assertEquals(1, servers.size)
        assertTrue(servers.first().keyPem.contains("EXTERNAL_KEY"))
    }
}
