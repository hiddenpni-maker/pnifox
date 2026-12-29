package ir.pnifox.core.vpn

import com.sun.net.httpserver.HttpServer
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.model.PsiphonChainMode
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.model.UpdateCheckState
import ir.pnifox.core.network.AppUpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest

class BugFixesAndFeaturesTest {

    @Test
    fun `update checker selects matching ABI apk and extracts checksum asset`() {
        val releaseJson = """
            {
              "tag_name": "v9.9.9",
              "name": "PNI v9.9.9",
              "body": "## What's New\n- Improved stability",
              "html_url": "https://github.com/hiddenpni-maker/pnifox/releases/tag/v9.9.9",
              "published_at": "2026-12-01T10:00:00Z",
              "assets": [
                {"name": "PNI-arm64-v8a.apk", "browser_download_url": "https://example.invalid/arm64.apk", "size": 100},
                {"name": "PNI-armeabi-v7a.apk", "browser_download_url": "https://example.invalid/armv7.apk", "size": 90},
                {"name": "PNI-x86_64.apk", "browser_download_url": "https://example.invalid/x86_64.apk", "size": 110},
                {"name": "PNI-universal.apk", "browser_download_url": "https://example.invalid/universal.apk", "size": 200},
                {"name": "SHA256SUMS.txt", "browser_download_url": "https://example.invalid/SHA256SUMS.txt", "size": 256},
                {"name": "pnifox-windows-x64-setup.exe", "browser_download_url": "https://example.invalid/setup.exe", "size": 500},
                {"name": "SHA256SUMS-windows.txt", "browser_download_url": "https://example.invalid/SHA256SUMS-windows.txt", "size": 128}
              ]
            }
        """.trimIndent()

        val checker = AppUpdateChecker()

        val arm32 = checker.parseReleaseJson(releaseJson, "2.7.9", supportedAbis = listOf("armeabi-v7a", "armeabi"))
            as UpdateCheckState.UpdateAvailable
        assertEquals("https://example.invalid/armv7.apk", arm32.info.apkDownloadUrl)
        assertEquals("PNI-armeabi-v7a.apk", arm32.info.apkAssetName)
        assertEquals("https://example.invalid/SHA256SUMS.txt", arm32.info.apkSha256SumsUrl)
        assertEquals("https://example.invalid/SHA256SUMS-windows.txt", arm32.info.windowsSha256SumsUrl)

        val x64 = checker.parseReleaseJson(releaseJson, "2.7.9", supportedAbis = listOf("x86_64"))
            as UpdateCheckState.UpdateAvailable
        assertEquals("https://example.invalid/x86_64.apk", x64.info.apkDownloadUrl)

        val fallback = checker.parseReleaseJson(releaseJson, "2.7.9", supportedAbis = listOf("riscv64"))
            as UpdateCheckState.UpdateAvailable
        assertEquals("https://example.invalid/universal.apk", fallback.info.apkDownloadUrl)
    }

    @Test
    fun `update checker parses sha256sums and verifies downloaded artifact integrity`() = runBlocking {
        val payload = "pnifox-binary-payload-v1".toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val sumsText = """
            deadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeef  PNI-arm64-v8a.apk
            $digest  PNI-armeabi-v7a.apk
        """.trimIndent()

        assertEquals(digest, AppUpdateChecker.parseSha256ForAsset(sumsText, "PNI-armeabi-v7a.apk"))
        assertNull(AppUpdateChecker.parseSha256ForAsset(sumsText, "nonexistent.apk"))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/app.apk") { ex ->
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/SHA256SUMS.txt") { ex ->
            val bytes = sumsText.toByteArray()
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        val tmpDir = Files.createTempDirectory("pnifox-upd-test").toFile()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val checker = AppUpdateChecker()
            val expected = checker.fetchExpectedSha256("$base/SHA256SUMS.txt", "PNI-armeabi-v7a.apk")
            assertEquals(digest, expected)

            val goodFile = File(tmpDir, "good.apk")
            val ok = checker.downloadAsset("$base/app.apk", goodFile, expectedSha256 = expected)
            assertTrue(ok.isSuccess)
            assertTrue(goodFile.exists())

            val badFile = File(tmpDir, "tampered.apk")
            val bad = checker.downloadAsset(
                "$base/app.apk",
                badFile,
                expectedSha256 = "0".repeat(64),
            )
            assertTrue(bad.isFailure)
            assertFalse(badFile.exists())
        } finally {
            server.stop(0)
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `update downloader resumes partial file via HTTP Range and skips re-download when verified`() = runBlocking {
        val payload = ByteArray(16_384) { ((it * 31) and 0xFF).toByte() }
        val splitAt = 6_000
        val digest = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        var rangeHits = 0
        var totalHits = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/resume.apk") { ex ->
            totalHits++
            val range = ex.requestHeaders.getFirst("Range")
            if (range != null && range.startsWith("bytes=")) {
                rangeHits++
                val start = range.removePrefix("bytes=").substringBefore('-').toInt()
                val slice = payload.copyOfRange(start, payload.size)
                ex.responseHeaders.add("Content-Range", "bytes $start-${payload.size - 1}/${payload.size}")
                ex.sendResponseHeaders(206, slice.size.toLong())
                ex.responseBody.use { it.write(slice) }
            } else {
                ex.sendResponseHeaders(200, payload.size.toLong())
                ex.responseBody.use { it.write(payload) }
            }
        }
        server.start()
        val tmpDir = Files.createTempDirectory("pnifox-resume-test").toFile()
        try {
            val url = "http://127.0.0.1:${server.address.port}/resume.apk"
            val dest = File(tmpDir, "pnifox-2.9.0.apk")
            val part = File(tmpDir, "pnifox-2.9.0.apk.part")
            part.writeBytes(payload.copyOfRange(0, splitAt))

            val checker = AppUpdateChecker()
            val res = checker.downloadAsset(url, dest, expectedSha256 = digest)
            assertTrue(res.isSuccess)
            assertEquals(1, rangeHits)
            assertEquals(payload.size.toLong(), dest.length())
            assertFalse(part.exists())

            // Calling again on an already-verified file must skip network completely
            val hitsBefore = totalHits
            val res2 = checker.downloadAsset(url, dest, expectedSha256 = digest)
            assertTrue(res2.isSuccess)
            assertEquals(hitsBefore, totalHits)
        } finally {
            server.stop(0)
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `vless reality skips xtls-rprx-vision on non-tcp transports`() {
        val base = ProxyProfile(
            id = "p1",
            name = "Reality",
            protocol = ProxyProtocol.VLESS,
            address = "1.2.3.4",
            port = 443,
            secret = "11111111-1111-1111-1111-111111111111",
            realityPublicKey = "pubKey123",
            rawUri = "vless://11111111-1111-1111-1111-111111111111@1.2.3.4:443?security=reality&pbk=pubKey123&flow=xtls-rprx-vision",
        )
        val wsJson = ConfigBuilders.buildXrayConfig(base.copy(transport = "ws"), AppSettings(), hasGeoAssets = false)
        assertFalse(wsJson.contains("xtls-rprx-vision"))

        val grpcJson = ConfigBuilders.buildXrayConfig(base.copy(transport = "grpc"), AppSettings(), hasGeoAssets = false)
        assertFalse(grpcJson.contains("xtls-rprx-vision"))

        val tcpJson = ConfigBuilders.buildXrayConfig(base.copy(transport = "tcp"), AppSettings(), hasGeoAssets = false)
        assertTrue(tcpJson.contains("xtls-rprx-vision"))

        val tcpNoFlowJson = ConfigBuilders.buildXrayConfig(base.copy(transport = "tcp", rawUri = ""), AppSettings(), hasGeoAssets = false)
        assertFalse(tcpNoFlowJson.contains("xtls-rprx-vision"))
    }

    @Test
    fun `sing-box wireguard uses 1_14 root endpoints block instead of legacy outbound`() {
        val wg = ProxyProfile(
            id = "wg1",
            name = "WG",
            protocol = ProxyProtocol.WIREGUARD,
            address = "162.159.192.1",
            port = 2408,
            secret = "privKey=",
            realityPublicKey = "pubKey=",
        )
        val json = ConfigBuilders.buildSingBoxConfig(wg, AppSettings(bypassIranEnabled = false, bypassPrivateLanEnabled = false, blockAdsEnabled = false))
        assertTrue(json.contains("\"endpoints\""))
        assertTrue(json.contains("\"type\":\"wireguard\""))
        assertTrue(json.contains("\"peers\""))
        assertTrue(json.contains("\"final\":\"proxy\""))
    }

    @Test
    fun `aether reverse psiphon mode emits h2-peer alongside h2 flag`() {
        val args = AetherArgBuilder().buildRunArgs(
            appSettings = AppSettings(),
            aether = AetherSettings(
                protocol = AetherProtocol.MASQUE,
                masqueTransport = MasqueTransport.HTTP3,
                psiphonEnabled = true,
                psiphonMode = PsiphonChainMode.PSIPHON_TO_WARP,
                scanForEndpoint = false,
                endpointIp = "162.159.198.34",
                endpointPort = 443,
            ),
            nativeDir = "/data/lib",
            workDir = File("/tmp/aether"),
        )
        assertTrue(args.contains("--http2") || args.contains("--h2"))
        assertTrue(args.contains("--h2-peer"))
    }

    @Test
    fun `diagnostic report redacts tokens secrets and userinfo cleanly`() {
        val report = DiagnosticReportBuilder.build(
            platform = "Windows x64",
            appVersion = "2.7.9",
            tunnelState = TunnelState.Disconnected,
            appSettings = AppSettings(),
            binaryStatuses = listOf("aether.exe" to true, "sing-box.exe" to false),
            recentLogs = listOf(
                "Authorization: Bearer topSecretJwt123",
                "GET vless://my-uuid@example.com:443?secret=superSecret",
            ),
            extraFields = mapOf("Mode" to "TUN_WINTUN"),
        )
        assertFalse(report.contains("topSecretJwt123"))
        assertFalse(report.contains("my-uuid"))
        assertFalse(report.contains("superSecret"))
        assertTrue(report.contains("Binaries Missing: sing-box.exe"))
        assertTrue(report.contains("Mode: TUN_WINTUN"))
    }
}
