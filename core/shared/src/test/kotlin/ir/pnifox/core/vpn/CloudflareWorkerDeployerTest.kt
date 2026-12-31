package ir.pnifox.core.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareWorkerDeployerTest {

    @Test
    fun `worker module generator embeds uuid path and relay without kv dependencies`() {
        val uuid = "11111111-2222-3333-4444-555555555555"
        val js = CloudflareWorkerDeployer.generateWorkerModuleJs(
            uuid = uuid,
            wsPath = "/ws-test99",
            defaultProxyIp = "ProxyIP.DE.CMLiussss.net:443",
        )
        assertTrue(js.contains("cloudflare:sockets"))
        assertTrue(js.contains("11111111222233334444555555555555"))
        assertTrue(js.contains("/ws-test99"))
        assertTrue(js.contains("ProxyIP.DE.CMLiussss.net:443"))
    }

    @Test
    fun `vless uri builder produces valid ws tls link with clean edge ip and proxyip`() {
        val uri = CloudflareWorkerDeployer.buildVlessUri(
            workerHost = "edge-node-abc123.myacct.workers.dev",
            uuid = "11111111-2222-3333-4444-555555555555",
            wsPath = "/ws-test99",
            cleanEdgeAddress = "104.16.132.229",
            port = 443,
            proxyIp = "ProxyIP.DE.CMLiussss.net:443",
            remark = "CF-Worker-Test",
        )
        assertTrue(uri.startsWith("vless://11111111-2222-3333-4444-555555555555@104.16.132.229:443?"))
        assertTrue(uri.contains("security=tls"))
        assertTrue(uri.contains("sni=edge-node-abc123.myacct.workers.dev"))
        assertTrue(uri.contains("host=edge-node-abc123.myacct.workers.dev"))
        assertTrue(uri.contains("type=ws"))
        assertTrue(uri.contains("proxyip"))
    }

    @Test
    fun `sanitizeWorkerName normalizes unsafe characters`() {
        assertEquals("my-worker-1", CloudflareWorkerDeployer.sanitizeWorkerName("  My_Worker 1! "))
        assertTrue(CloudflareWorkerDeployer.sanitizeWorkerName("a").startsWith("edge-node-"))
    }

    @Test
    fun `buildVlessUri supports non-TLS and alternate TLS ports`() {
        val nonTls = CloudflareWorkerDeployer.buildVlessUri(
            workerHost = "edge-node-abc123.user.workers.dev",
            uuid = "11111111-2222-3333-4444-555555555555",
            wsPath = "/ws-abcd1234",
            cleanEdgeAddress = "104.16.132.229",
            port = 8080,
            proxyIp = "ProxyIP.DE.CMLiussss.net:443",
        )
        assertTrue(nonTls.contains("@104.16.132.229:8080?"))
        assertTrue(nonTls.contains("security=none"))
        assertTrue(!nonTls.contains("security=tls"))

        val altTls = CloudflareWorkerDeployer.buildVlessUri(
            workerHost = "edge-node-abc123.user.workers.dev",
            uuid = "11111111-2222-3333-4444-555555555555",
            wsPath = "/ws-abcd1234",
            cleanEdgeAddress = "104.16.132.229",
            port = 8443,
        )
        assertTrue(altTls.contains("@104.16.132.229:8443?"))
        assertTrue(altTls.contains("security=tls"))
    }

    @Test
    fun `worker module generator escapes literals, enforces ws path, and guards domain length`() {
        val js = CloudflareWorkerDeployer.generateWorkerModuleJs(
            uuid = "11111111-2222-3333-4444-555555555555",
            wsPath = "/ws-\"quote\"",
            defaultProxyIp = "[2001:db8::1]:443",
        )
        assertTrue(js.contains("url.pathname !== DEFAULT_WS_PATH"))
        assertTrue(js.contains("const DEFAULT_WS_PATH = \"/ws-\\\"quote\\\"\";"))
        assertTrue(js.contains("if (i >= b.byteLength) return { ok: false };"))
        assertTrue(js.contains("if (port <= 0) return { ok: false };"))
        assertTrue(js.contains("if (t.startsWith('['))"))
        assertTrue(js.contains("if (!r.ok) continue;"))
        assertTrue(js.contains(".catch(() => safeClose(ws))"))
    }
}
