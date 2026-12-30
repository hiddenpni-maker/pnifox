package ir.pnifox.desktop.core

import ir.pnifox.desktop.model.WindowsBinaryStatus
import java.io.File

class WindowsCoreLocator {

    private fun platformSubdir(): String =
        if (WindowsPrivilegeHelper.isWindows()) "windows-x64" else "linux-x64"

    private fun normalizeBinaryName(fileName: String): String =
        if (WindowsPrivilegeHelper.isWindows()) fileName else fileName.removeSuffix(".exe")

    fun resolveCoresDirectory(): File {
        val sub = platformSubdir()
        val xrayName = normalizeBinaryName("xray.exe")
        val aetherName = normalizeBinaryName("aether.exe")
        val candidates = buildList {
            System.getProperty("compose.application.resources.dir")?.takeIf { it.isNotBlank() }?.let {
                add(File(it))
                add(File(it, sub))
            }
            val userDir = File(System.getProperty("user.dir"))
            add(File(userDir, "cores/$sub"))
            add(File(userDir, "desktop/cores/$sub"))
            add(File(userDir, "app/resources"))
            add(File(userDir, "resources"))
        }
        return candidates.firstOrNull { File(it, xrayName).exists() || File(it, aetherName).exists() }
            ?: candidates.first()
    }

    fun binaryFile(fileName: String): File {
        val f = File(resolveCoresDirectory(), normalizeBinaryName(fileName))
        if (!WindowsPrivilegeHelper.isWindows() && f.exists() && !f.canExecute()) {
            runCatching { f.setExecutable(true) }
        }
        return f
    }

    fun assetsDir(): File = File(resolveCoresDirectory(), "assets")

    fun ensureGeoAssets(targetGeoDir: File): Boolean {
        targetGeoDir.mkdirs()
        val srcDir = assetsDir()
        val coreDir = resolveCoresDirectory()
        for (name in listOf("geoip.dat", "geosite.dat")) {
            val dest = File(targetGeoDir, name)
            if (dest.exists() && dest.length() > 100_000L) continue
            val src = listOf(File(srcDir, name), File(coreDir, name)).firstOrNull { it.exists() && it.length() > 100_000L }
            if (src != null) {
                runCatching { src.copyTo(dest, overwrite = true) }
            }
        }
        val geoip = File(targetGeoDir, "geoip.dat")
        val geosite = File(targetGeoDir, "geosite.dat")
        return geoip.exists() && geoip.length() > 100_000L && geosite.exists() && geosite.length() > 100_000L
    }

    fun readBundledResourceText(pathInResources: String): String {
        // Prefer bundled classpath resource first, fallback to cores/assets
        val stream = javaClass.classLoader.getResourceAsStream(pathInResources)
        if (stream != null) {
            return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
        val fileName = pathInResources.substringAfterLast('/')
        val fallback = File(assetsDir(), fileName)
        return if (fallback.exists()) fallback.readText(Charsets.UTF_8) else ""
    }

    fun inspectAll(): List<WindowsBinaryStatus> {
        val dir = resolveCoresDirectory()
        val isWin = WindowsPrivilegeHelper.isWindows()
        val specs = buildList {
            add(normalizeBinaryName("pnifox-core.exe") to "PNIFOX Core v1.0.1 (Auto-Pilot Anti-DPI + TLS Record Split + Pre-Freeze Pool)")
            add(normalizeBinaryName("aether.exe") to "AETHER Core (MASQUE / WARP / WG-in-MASQUE)")
            add(normalizeBinaryName("xray.exe") to "Xray-core (VLESS / Reality / VMess / Trojan / MASQUE JSON)")
            add(normalizeBinaryName("sing-box.exe") to if (isWin) "Sing-box + Wintun (Hysteria2 / WireGuard / SSH / TUN)" else "Sing-box + Linux TUN (Hysteria2 / WireGuard / SSH / TUN)")
            add(normalizeBinaryName("pnisingbox.exe") to "PNIFOX Sing-box OpenVPN Core (TunnelBear OpenVPN)")
            add(normalizeBinaryName("mhrv-rs.exe") to "MasterHttpRelay Engine (Apps Script / SNI Front)")
            add(normalizeBinaryName("mhr-tunnel.exe") to "MHR-Tunnel (Zero-CA Encrypted TCP Mux over Apps Script)")
            add(normalizeBinaryName("firefox-vpn-core.exe") to "Firefox VPN Core (Mozilla 50GB/mo Fastly HTTP/2-3)")
            add(normalizeBinaryName("openrung-bridge.exe") to "OpenRung Bridge (Free VLESS Reality + WSS/CDN Relays)")
            add(normalizeBinaryName("proton-bridge.exe") to "Proton VPN Bridge (SRP Auth + WARP-UDP WireGuard 51820)")
            add(normalizeBinaryName("opera-proxy.exe") to "Opera VPN Clean Exit (EU / AM / AS over WARP)")
            add(normalizeBinaryName("psiphon-tunnel-core.exe") to "Psiphon Anti-Sanction Exit")
            add(normalizeBinaryName("tor.exe") to "Tor Network Binary")
            add(normalizeBinaryName("lyrebird.exe") to "Tor obfs4 Pluggable Transport")
            if (isWin) {
                add("wintun.dll" to "Wintun Windows Layer-3 TUN Driver")
            }
        }
        return specs.map { (name, role) ->
            val f = File(dir, name)
            WindowsBinaryStatus(
                name = name,
                role = role,
                path = f.absolutePath,
                available = f.exists() && f.isFile && f.length() > 1024L,
                sizeBytes = if (f.exists()) f.length() else 0L,
            )
        }
    }
}
