package ir.pnifox.core.network

import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigShareExporterTest {

    @Test
    fun `exports standard vless uri and xray json`() {
        val profile = ProxyProfile(
            id = "p1",
            name = "DE Worker",
            protocol = ProxyProtocol.VLESS,
            address = "chatgpt.com",
            port = 443,
            secret = "11111111-2222-3333-4444-555555555555",
            sni = "worker.example.workers.dev",
            transport = "ws",
            pathOrServiceName = "/ws-edge",
            rawUri = "",
        )
        val uri = ConfigShareExporter.exportUri(profile)
        assertTrue(uri.startsWith("vless://11111111-2222-3333-4444-555555555555@chatgpt.com:443?"))
        assertTrue(uri.contains("security=tls"))
        assertTrue(uri.contains("sni=worker.example.workers.dev"))

        val exported = ConfigShareExporter.exportCoreJson(profile)
        assertTrue(exported.engineLabel == "Xray JSON")
        assertTrue(exported.json.contains("\"outbounds\""))
        assertTrue(exported.json.contains("worker.example.workers.dev"))
    }

    @Test
    fun `exports hysteria2 sing-box json and batch uris`() {
        val hy2 = ProxyProfile(
            id = "p2",
            name = "HY2 Node",
            protocol = ProxyProtocol.HYSTERIA2,
            address = "203.0.113.10",
            port = 8443,
            secret = "super-pass",
            sni = "edge.example.com",
            rawUri = "hysteria2://super-pass@203.0.113.10:8443?sni=edge.example.com#HY2",
        )
        val exported = ConfigShareExporter.exportCoreJson(hy2)
        assertTrue(exported.engineLabel == "Sing-box JSON")
        assertTrue(exported.json.contains("\"hysteria2\""))

        val batch = ConfigShareExporter.exportAllUris(listOf(hy2))
        assertTrue(batch.contains("hysteria2://super-pass@203.0.113.10:8443"))
    }
}
