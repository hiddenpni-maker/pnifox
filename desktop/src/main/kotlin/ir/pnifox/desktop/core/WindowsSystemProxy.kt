package ir.pnifox.desktop.core

import ir.pnifox.core.model.ParsedRuleKind
import ir.pnifox.core.model.PnifoxRulesetsCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
private data class ProxyBackupState(
    val previousEnable: Int = 0,
    val previousServer: String = "",
    val previousOverride: String = "",
    val platform: String = "windows",
    val linuxGnomeMode: String? = null,
    val linuxGnomeHttpHost: String? = null,
    val linuxGnomeHttpPort: String? = null,
    val linuxGnomeHttpsHost: String? = null,
    val linuxGnomeHttpsPort: String? = null,
    val linuxGnomeIgnoreHosts: String? = null,
    val linuxKdeTool: String? = null,
    val linuxKdeProxyType: String? = null,
    val linuxKdeHttpProxy: String? = null,
    val linuxKdeHttpsProxy: String? = null,
    val linuxKdeNoProxyFor: String? = null,
)

class WindowsSystemProxy(
    private val stateDir: File,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val backupFile = File(stateDir, "system-proxy-backup.json")

    @Volatile
    var isApplied: Boolean = false
        private set

    fun hasPendingBackup(): Boolean = backupFile.exists()

    fun restoreIfStaleOnStartup(): Boolean {
        if (!backupFile.exists()) return false
        return restore()
    }

    private fun buildExtraBypassHosts(bypassIran: Boolean, customDirectRules: String): List<String> {
        val out = linkedSetOf<String>()
        if (bypassIran) {
            out += "*.ir"
            // Core Iranian non-.ir sites for direct WinINET/Linux bypass; full list is also enforced by sing-box gateway.
            listOf(
                "digikala.com", "aparat.com", "filimo.com", "torob.com", "varzesh3.com",
                "eitaa.com", "bale.ai", "snapp.cab", "snapp.market", "arvancloud.com",
                "zarinpal.com", "sheypoor.com", "soft98.ir", "zoomit.ir", "fidibo.com",
            ).forEach { host ->
                out += host
                out += "*.$host"
            }
        }
        PnifoxRulesetsCatalog.parseCustomRules(customDirectRules).forEach { entry ->
            when (entry.kind) {
                ParsedRuleKind.DOMAIN_SUFFIX -> {
                    val clean = entry.value.removePrefix(".")
                    if (clean.isNotBlank()) {
                        out += clean
                        out += "*.$clean"
                    }
                }
                ParsedRuleKind.DOMAIN_EXACT -> if (entry.value.isNotBlank()) out += entry.value
                ParsedRuleKind.IP_OR_CIDR -> {
                    if (!entry.value.contains('/')) out += entry.value
                }
                ParsedRuleKind.DOMAIN_KEYWORD, ParsedRuleKind.DOMAIN_REGEX -> Unit
            }
        }
        return out.toList()
    }

    fun apply(httpPort: Int, bypassIran: Boolean, customDirectRules: String = ""): Result<Unit> = runCatching {
        stateDir.mkdirs()
        if (!WindowsPrivilegeHelper.isWindows()) {
            applyLinuxProxy(httpPort, bypassIran, customDirectRules)
            isApplied = true
            return@runCatching
        }
        if (!backupFile.exists()) {
            val backup = ProxyBackupState(
                previousEnable = queryRegDword("ProxyEnable") ?: 0,
                previousServer = queryRegString("ProxyServer").orEmpty(),
                previousOverride = queryRegString("ProxyOverride").orEmpty(),
                platform = "windows",
            )
            backupFile.writeText(json.encodeToString(backup), Charsets.UTF_8)
        }

        val rfc172 = (16..31).joinToString(";") { "172.$it.*" }
        val overrideList = buildString {
            append("localhost;127.*;10.*;$rfc172;192.168.*;<local>")
            for (item in buildExtraBypassHosts(bypassIran, customDirectRules)) {
                if (length + item.length + 1 > 1800) break
                append(';')
                append(item)
            }
        }
        try {
            runReg("add", REG_PATH, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", "1", "/f")
            runReg("add", REG_PATH, "/v", "ProxyServer", "/t", "REG_SZ", "/d", "127.0.0.1:$httpPort", "/f")
            runReg("add", REG_PATH, "/v", "ProxyOverride", "/t", "REG_SZ", "/d", overrideList, "/f")
            notifyWinInetChanged()
            isApplied = true
        } catch (t: Throwable) {
            runCatching { restore() }
            throw t
        }
    }

    fun restore(): Boolean {
        if (!WindowsPrivilegeHelper.isWindows()) {
            val restored = restoreLinuxProxy()
            isApplied = false
            return restored
        }
        val hadBackup = backupFile.exists()
        val res = runCatching {
            val backup = if (hadBackup) {
                runCatching { json.decodeFromString<ProxyBackupState>(backupFile.readText(Charsets.UTF_8)) }.getOrNull()
            } else {
                null
            }
            val prevEnable = backup?.previousEnable ?: 0
            runReg("add", REG_PATH, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", prevEnable.toString(), "/f")
            if (!backup?.previousServer.isNullOrBlank()) {
                runReg("add", REG_PATH, "/v", "ProxyServer", "/t", "REG_SZ", "/d", backup!!.previousServer, "/f")
            } else if (hadBackup) {
                runCatching { runReg("delete", REG_PATH, "/v", "ProxyServer", "/f") }
            }
            if (!backup?.previousOverride.isNullOrBlank()) {
                runReg("add", REG_PATH, "/v", "ProxyOverride", "/t", "REG_SZ", "/d", backup!!.previousOverride, "/f")
            } else if (hadBackup) {
                runCatching { runReg("delete", REG_PATH, "/v", "ProxyOverride", "/f") }
            }
            notifyWinInetChanged()
            runCatching { backupFile.delete() }
            isApplied = false
            true
        }.getOrDefault(false)
        return res
    }

    private fun runProcessBounded(cmd: List<String>, timeoutSec: Long): Triple<Boolean, Int, String> {
        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val sb = StringBuilder()
        val reader = Thread {
            runCatching {
                proc.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                    if (sb.length < 32_768) sb.appendLine(line)
                }
            }
        }.apply { isDaemon = true; start() }
        val finished = runCatching { proc.waitFor(timeoutSec, TimeUnit.SECONDS) }.getOrDefault(false)
        if (!finished) {
            runCatching { proc.destroyForcibly() }
        }
        runCatching { reader.join(500L) }
        val code = if (finished) runCatching { proc.exitValue() }.getOrDefault(-1) else -1
        return Triple(finished, code, sb.toString())
    }

    private fun runReg(vararg args: String) {
        val (finished, code, out) = runProcessBounded(listOf("reg.exe") + args, 4L)
        if (!finished) {
            error("reg ${args.firstOrNull()} timed out")
        }
        if (code != 0) {
            error("reg ${args.firstOrNull()} failed: $out")
        }
    }

    private fun queryRegDword(name: String): Int? = runCatching {
        val out = queryRegRaw(name) ?: return null
        val hex = Regex("""0x([0-9a-fA-F]+)""").find(out)?.groupValues?.get(1) ?: return null
        hex.toInt(16)
    }.getOrNull()

    private fun queryRegString(name: String): String? = runCatching {
        val out = queryRegRaw(name) ?: return null
        val line = out.lineSequence().firstOrNull { it.contains(name) } ?: return null
        val idx = line.indexOf("REG_SZ")
        if (idx < 0) null else line.substring(idx + 6).trim()
    }.getOrNull()

    private fun queryRegRaw(name: String): String? {
        val (finished, code, out) = runProcessBounded(listOf("reg.exe", "query", REG_PATH, "/v", name), 3L)
        return if (finished && code == 0) out else null
    }

    private fun notifyWinInetChanged() {
        runCatching {
            val script = """
                Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; public class PniInet { [DllImport("wininet.dll", SetLastError=true)] public static extern bool InternetSetOption(IntPtr hInternet, int dwOption, IntPtr lpBuffer, int dwBufferLength); }';
                [PniInet]::InternetSetOption([IntPtr]::Zero, 39, [IntPtr]::Zero, 0) | Out-Null;
                [PniInet]::InternetSetOption([IntPtr]::Zero, 37, [IntPtr]::Zero, 0) | Out-Null
            """.trimIndent()
            runProcessBounded(listOf("powershell.exe", "-NoProfile", "-WindowStyle", "Hidden", "-Command", script), 5L)
        }
    }

    private fun buildLinuxUserCmd(args: Array<out String>): List<String> {
        val targetUid = System.getenv("PKEXEC_UID")?.trim()?.takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } && it != "0" }
            ?: System.getenv("SUDO_UID")?.trim()?.takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } && it != "0" }
            ?: ""
        val isRoot = WindowsPrivilegeHelper.isAdministrator()
        if (isRoot && targetUid.isNotEmpty()) {
            val userHome = runCatching {
                java.io.File("/etc/passwd").useLines { lines ->
                    lines.firstOrNull { line ->
                        val parts = line.split(':')
                        parts.size >= 6 && parts[2] == targetUid
                    }?.split(':')?.getOrNull(5)
                }
            }.getOrNull().orEmpty()
            val dbusAddr = System.getenv("DBUS_SESSION_BUS_ADDRESS")?.takeIf { it.isNotBlank() }
                ?: "unix:path=/run/user/$targetUid/bus"
            val useRunuser = java.io.File("/usr/sbin/runuser").exists() || java.io.File("/sbin/runuser").exists()
            return buildList {
                if (useRunuser) {
                    add("runuser")
                    add("-u")
                    add("#$targetUid")
                    add("--")
                } else {
                    add("sudo")
                    add("-u")
                    add("#$targetUid")
                }
                add("env")
                if (userHome.isNotBlank()) add("HOME=$userHome")
                add("DBUS_SESSION_BUS_ADDRESS=$dbusAddr")
                add("XDG_RUNTIME_DIR=/run/user/$targetUid")
                addAll(args)
            }
        }
        return args.toList()
    }

    private fun runDesktopCmd(vararg args: String): Boolean = runCatching {
        val proc = ProcessBuilder(buildLinuxUserCmd(args)).redirectErrorStream(true).start()
        val finished = proc.waitFor(3, TimeUnit.SECONDS)
        if (!finished) {
            proc.destroyForcibly()
            false
        } else {
            proc.exitValue() == 0
        }
    }.getOrDefault(false)

    private fun queryDesktopCmd(vararg args: String): String? = runCatching {
        val (finished, code, out) = runProcessBounded(buildLinuxUserCmd(args), 3L)
        if (finished && code == 0) out.trim() else null
    }.getOrNull()

    private fun unquoteGsettings(raw: String?): String? =
        raw?.trim()?.removePrefix("'")?.removeSuffix("'")

    private fun captureLinuxBackupIfNeeded() {
        if (backupFile.exists()) return
        val gnomeMode = unquoteGsettings(queryDesktopCmd("gsettings", "get", "org.gnome.system.proxy", "mode"))
        val gnomeHttpHost = unquoteGsettings(queryDesktopCmd("gsettings", "get", "org.gnome.system.proxy.http", "host"))
        val gnomeHttpPort = queryDesktopCmd("gsettings", "get", "org.gnome.system.proxy.http", "port")
        val gnomeHttpsHost = unquoteGsettings(queryDesktopCmd("gsettings", "get", "org.gnome.system.proxy.https", "host"))
        val gnomeHttpsPort = queryDesktopCmd("gsettings", "get", "org.gnome.system.proxy.https", "port")
        val gnomeIgnore = queryDesktopCmd("gsettings", "get", "org.gnome.system.proxy", "ignore-hosts")

        val kdeReadTool = listOf("kreadconfig6" to "kwriteconfig6", "kreadconfig5" to "kwriteconfig5")
            .firstOrNull { (reader, _) -> queryDesktopCmd(reader, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "ProxyType") != null }
        val kdeProxyType = kdeReadTool?.let { (reader, _) ->
            queryDesktopCmd(reader, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "ProxyType")
        }
        val kdeHttpProxy = kdeReadTool?.let { (reader, _) ->
            queryDesktopCmd(reader, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "httpProxy")
        }
        val kdeHttpsProxy = kdeReadTool?.let { (reader, _) ->
            queryDesktopCmd(reader, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "httpsProxy")
        }
        val kdeNoProxy = kdeReadTool?.let { (reader, _) ->
            queryDesktopCmd(reader, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "NoProxyFor")
        }

        val backup = ProxyBackupState(
            platform = "linux",
            linuxGnomeMode = gnomeMode,
            linuxGnomeHttpHost = gnomeHttpHost,
            linuxGnomeHttpPort = gnomeHttpPort,
            linuxGnomeHttpsHost = gnomeHttpsHost,
            linuxGnomeHttpsPort = gnomeHttpsPort,
            linuxGnomeIgnoreHosts = gnomeIgnore,
            linuxKdeTool = kdeReadTool?.second,
            linuxKdeProxyType = kdeProxyType,
            linuxKdeHttpProxy = kdeHttpProxy,
            linuxKdeHttpsProxy = kdeHttpsProxy,
            linuxKdeNoProxyFor = kdeNoProxy,
        )
        runCatching {
            backupFile.writeText(json.encodeToString(backup), Charsets.UTF_8)
            WindowsSecurityHelper.restoreLinuxOwnerIfRoot(backupFile)
        }
    }

    private fun applyLinuxProxy(httpPort: Int, bypassIran: Boolean, customDirectRules: String = "") {
        captureLinuxBackupIfNeeded()
        val extraBypass = buildExtraBypassHosts(bypassIran, customDirectRules).take(60)

        val gnomeIgnore = buildList {
            add("'localhost'")
            add("'127.0.0.0/8'")
            add("'::1'")
            add("'10.0.0.0/8'")
            add("'172.16.0.0/12'")
            add("'192.168.0.0/16'")
            extraBypass.forEach { raw ->
                val escaped = raw.replace("\\", "\\\\").replace("'", "\\'")
                add("'$escaped'")
            }
        }.joinToString(", ", "[", "]")
        val gnomeCommands = listOf(
            arrayOf("gsettings", "set", "org.gnome.system.proxy", "mode", "manual"),
            arrayOf("gsettings", "set", "org.gnome.system.proxy.http", "host", "127.0.0.1"),
            arrayOf("gsettings", "set", "org.gnome.system.proxy.http", "port", httpPort.toString()),
            arrayOf("gsettings", "set", "org.gnome.system.proxy.https", "host", "127.0.0.1"),
            arrayOf("gsettings", "set", "org.gnome.system.proxy.https", "port", httpPort.toString()),
            arrayOf("gsettings", "set", "org.gnome.system.proxy", "ignore-hosts", gnomeIgnore),
        )
        var gnomeTouched = false
        val gnomeApplied = gnomeCommands.all { cmd ->
            val ok = runDesktopCmd(*cmd)
            if (ok) gnomeTouched = true
            ok
        }
        if (!gnomeApplied && gnomeTouched) {
            runCatching { restoreLinuxProxy() }
        }

        val kdeNoProxy = buildList {
            add("localhost")
            add("127.0.0.0/8")
            add("::1")
            add("10.0.0.0/8")
            add("172.16.0.0/12")
            add("192.168.0.0/16")
            extraBypass.forEach { add(it) }
        }.joinToString(",")
        val kdeApplied = listOf("kwriteconfig6", "kwriteconfig5").any { tool ->
            val ok = listOf(
                arrayOf(tool, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "ProxyType", "1"),
                arrayOf(tool, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "httpProxy", "http://127.0.0.1:$httpPort"),
                arrayOf(tool, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "httpsProxy", "http://127.0.0.1:$httpPort"),
                arrayOf(tool, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "NoProxyFor", kdeNoProxy),
            ).all { runDesktopCmd(*it) }
            if (ok) {
                runDesktopCmd("dbus-send", "--type=signal", "/KIO/Scheduler", "org.kde.KIO.Scheduler.reparseSlaveConfiguration", "string:")
            }
            ok
        }

        if (!gnomeApplied && !kdeApplied) {
            val restored = runCatching { restoreLinuxProxy() }.getOrDefault(false)
            if (restored) {
                runCatching { backupFile.delete() }
            }
            error(
                "GNOME gsettings and KDE kwriteconfig unavailable or failed — set manual HTTP/HTTPS proxy 127.0.0.1:$httpPort in desktop settings or use SOCKS5 :${httpPort - 1}.",
            )
        }
    }

    private fun restoreLinuxProxy(): Boolean {
        val backup = if (backupFile.exists()) {
            runCatching { json.decodeFromString<ProxyBackupState>(backupFile.readText(Charsets.UTF_8)) }.getOrNull()
        } else {
            null
        }

        val prevGnomeMode = backup?.linuxGnomeMode?.takeIf { it.isNotBlank() } ?: "none"
        var allOk = true
        val gnomeModeOk = runDesktopCmd("gsettings", "set", "org.gnome.system.proxy", "mode", prevGnomeMode)
        if (!gnomeModeOk && backup?.linuxGnomeMode != null) allOk = false
        if (prevGnomeMode == "manual") {
            backup?.linuxGnomeHttpHost?.let { if (!runDesktopCmd("gsettings", "set", "org.gnome.system.proxy.http", "host", it)) allOk = false }
            backup?.linuxGnomeHttpPort?.takeIf { it.isNotBlank() }?.let { if (!runDesktopCmd("gsettings", "set", "org.gnome.system.proxy.http", "port", it)) allOk = false }
            backup?.linuxGnomeHttpsHost?.let { if (!runDesktopCmd("gsettings", "set", "org.gnome.system.proxy.https", "host", it)) allOk = false }
            backup?.linuxGnomeHttpsPort?.takeIf { it.isNotBlank() }?.let { if (!runDesktopCmd("gsettings", "set", "org.gnome.system.proxy.https", "port", it)) allOk = false }
            backup?.linuxGnomeIgnoreHosts?.takeIf { it.isNotBlank() }?.let { if (!runDesktopCmd("gsettings", "set", "org.gnome.system.proxy", "ignore-hosts", it)) allOk = false }
        } else if (gnomeModeOk) {
            // Clear PNIFOX 127.0.0.1 entries so switching GNOME back to Manual later never points to a dead proxy.
            runDesktopCmd("gsettings", "set", "org.gnome.system.proxy.http", "host", backup?.linuxGnomeHttpHost ?: "")
            runDesktopCmd("gsettings", "set", "org.gnome.system.proxy.http", "port", backup?.linuxGnomeHttpPort?.takeIf { it.isNotBlank() } ?: "0")
            runDesktopCmd("gsettings", "set", "org.gnome.system.proxy.https", "host", backup?.linuxGnomeHttpsHost ?: "")
            runDesktopCmd("gsettings", "set", "org.gnome.system.proxy.https", "port", backup?.linuxGnomeHttpsPort?.takeIf { it.isNotBlank() } ?: "0")
            backup?.linuxGnomeIgnoreHosts?.takeIf { it.isNotBlank() }?.let { runDesktopCmd("gsettings", "set", "org.gnome.system.proxy", "ignore-hosts", it) }
        }

        val kdeTools = listOfNotNull(backup?.linuxKdeTool).ifEmpty { listOf("kwriteconfig6", "kwriteconfig5") }
        val prevKdeType = backup?.linuxKdeProxyType?.takeIf { it.isNotBlank() } ?: "0"
        var kdeRestored = false
        kdeTools.forEach { tool ->
            if (runDesktopCmd(tool, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "ProxyType", prevKdeType)) {
                kdeRestored = true
                if (prevKdeType == "1") {
                    backup?.linuxKdeHttpProxy?.let { if (!runDesktopCmd(tool, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "httpProxy", it)) allOk = false }
                    backup?.linuxKdeHttpsProxy?.let { if (!runDesktopCmd(tool, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "httpsProxy", it)) allOk = false }
                    backup?.linuxKdeNoProxyFor?.let { if (!runDesktopCmd(tool, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "NoProxyFor", it)) allOk = false }
                }
                runDesktopCmd("dbus-send", "--type=signal", "/KIO/Scheduler", "org.kde.KIO.Scheduler.reparseSlaveConfiguration", "string:")
            }
        }
        if (backup?.linuxKdeTool != null && !kdeRestored) allOk = false
        if (allOk) {
            runCatching { backupFile.delete() }
        }
        return allOk
    }

    private companion object {
        const val REG_PATH = """HKCU\Software\Microsoft\Windows\CurrentVersion\Internet Settings"""
    }
}
