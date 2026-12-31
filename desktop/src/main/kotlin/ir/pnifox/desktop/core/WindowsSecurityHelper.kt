package ir.pnifox.desktop.core

import java.awt.Desktop
import java.io.File
import java.io.RandomAccessFile
import java.net.URI
import java.nio.channels.FileLock
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

object WindowsSecurityHelper {

    private val random = SecureRandom()

    fun generateSessionToken(byteCount: Int = 24): String {
        val bytes = ByteArray(byteCount)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Restricts NTFS ACLs on sensitive app data directories to the current Windows user only.
     */
    fun restoreLinuxOwnerIfRoot(vararg files: File) {
        if (WindowsPrivilegeHelper.isWindows()) return
        val uidRaw = System.getenv("PKEXEC_UID")?.takeIf { it.isNotBlank() }
            ?: System.getenv("SUDO_UID")?.takeIf { it.isNotBlank() }
            ?: return
        val uid = uidRaw.toIntOrNull()?.takeIf { it > 0 } ?: return
        val sudoGid = System.getenv("SUDO_GID")?.toIntOrNull()?.takeIf { it > 0 }
        val owner = if (sudoGid != null) "$uid:$sudoGid" else "$uid:"
        for (f in files) {
            if (!f.exists()) continue
            val alreadyOwned = runCatching {
                val p = f.toPath()
                val curUid = (java.nio.file.Files.getAttribute(p, "unix:uid") as? Number)?.toInt()
                val curGid = (java.nio.file.Files.getAttribute(p, "unix:gid") as? Number)?.toInt()
                curUid == uid && (sudoGid == null || curGid == sudoGid)
            }.getOrDefault(false)
            if (alreadyOwned) continue
            runCatching {
                ProcessBuilder("chown", owner, f.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                    .waitFor(3, TimeUnit.SECONDS)
            }
        }
    }

    fun hardenDirectoryAcl(dir: File) {
        if (!dir.exists()) dir.mkdirs()
        if (!WindowsPrivilegeHelper.isWindows()) {
            runCatching { ProcessBuilder("chmod", "700", dir.absolutePath).start().waitFor(3, TimeUnit.SECONDS) }
            restoreLinuxOwnerIfRoot(dir)
            return
        }
        val username = System.getenv("USERNAME")?.takeIf { it.isNotBlank() } ?: return
        val domain = System.getenv("USERDOMAIN")?.takeIf { it.isNotBlank() }
        val principal = if (domain != null) "$domain\\$username" else username
        runCatching {
            ProcessBuilder(
                "icacls.exe",
                dir.absolutePath,
                "/inheritance:r",
                "/grant:r",
                "$principal:(OI)(CI)F",
            )
                .redirectErrorStream(true)
                .start()
                .waitFor(4, TimeUnit.SECONDS)
        }
    }

    fun secureWipeAndDelete(file: File) {
        if (!file.exists() || !file.isFile) return
        runCatching {
            val len = file.length()
            if (len in 1..4_194_304L) {
                RandomAccessFile(file, "rw").use { raf ->
                    raf.seek(0L)
                    raf.write(ByteArray(len.toInt()))
                }
            }
        }
        runCatching { file.delete() }
    }

    fun cleanupTempConfigs(vararg dirs: File) {
        val tempNames = setOf(
            "win-tun-bridge.json",
            "win-gateway.json",
            "xray-server.json",
            "singbox-server.json",
            "xray-dnschanger.json",
            "singbox-dnstt-ssh.json",
            "xray-dnstt-vless.json",
            "proton-singbox.json",
            "tunnelbear-singbox.json",
            "tunnelbear-openrung-xray.json",
            "tunnelbear-verify.json",
            "ca.pem",
            "client.crt",
            "client.key",
            "verify-ca.pem",
            "verify-client.crt",
            "verify-client.key",
            "openrung-xray.json",
            "proton-openrung-xray.json",
            "proton-login-openrung-xray.json",
            "firefox-openrung-xray.json",
            "xray-gaming-dns.json",
            "aether-routes.txt",
            "config.json",
        )
        for (dir in dirs) {
            if (!dir.exists()) continue
            dir.listFiles()?.forEach { f ->
                if (f.isFile && (f.name in tempNames || (f.name.startsWith("ping-") && f.name.endsWith(".json")))) {
                    secureWipeAndDelete(f)
                }
            }
        }
    }

    fun acquireSingleInstanceLock(dataDir: File): FileLock? = runCatching {
        dataDir.mkdirs()
        val lockFile = File(dataDir, "pnifox.lock")
        val channel = RandomAccessFile(lockFile, "rw").channel
        val lock = channel.tryLock()
        if (lock == null) {
            runCatching { channel.close() }
        } else {
            restoreLinuxOwnerIfRoot(dataDir, lockFile)
        }
        lock
    }.getOrNull()

    private val secretPatterns = listOf(
        Regex("""("auth_key"\s*:\s*")([^"]+)(")"""),
        Regex("""("password"\s*:\s*")([^"]+)(")"""),
        Regex("""("username"\s*:\s*")([^"]+)(")"""),
        Regex("""("key"\s*:\s*")([^"]{16,})(")"""),
        Regex("""("private_key"\s*:\s*")([^"]+)(")"""),
        Regex("""("privateKey"\s*:\s*")([^"]+)(")"""),
        Regex("""(--access-(?:secret|token)\s+)(\S+)"""),
        Regex("""(-key\s+)(\S+)"""),
        Regex("""((?:tunnel_app_key|APP_KEY|GATE_KEY)\s*[=:]\s*"?)([^"\s,}]+)""", RegexOption.IGNORE_CASE),
        Regex("""(Authorization:\s*Bearer\s+)(\S+)""", RegexOption.IGNORE_CASE),
        Regex("""((?:vless|vmess|trojan|hy2|hysteria2|ss|tuic|anytls|wg|wireguard|socks5h?)://)([^@\s]+)(@)""", RegexOption.IGNORE_CASE),
        Regex("""((?:password|totp|PROTON_TOTP|PROTON_PASS)\s*[=:]\s*)(\S+)""", RegexOption.IGNORE_CASE),
        Regex("""([?&](?:pbk|sid|auth|uuid|token)=)([^&\s]+)""", RegexOption.IGNORE_CASE),
        Regex("""('(?:auth_key|password|private_key|privateKey|token|secret)'\s*:\s*')([^']+)(')""", RegexOption.IGNORE_CASE),
        Regex("""((?:PrivateKey|PresharedKey)\s*=\s*)(\S+)""", RegexOption.IGNORE_CASE),
        Regex("""((?:AccessToken|RefreshToken|SessionToken|X-PM-Session-Id)\s*[:=]\s*"?)([^"\s,}]+)""", RegexOption.IGNORE_CASE),
        Regex("""(--username\s+)(\S+)"""),
        Regex("""((?:X-Local-Token|session_token|api_relay|upstream_proxy|captcha)\s*[:=]\s*"?)([^"\s,}]+)""", RegexOption.IGNORE_CASE),
        Regex("""("(?:shortId|publicKey|ticket|pbk|sid)"\s*:\s*")([^"]+)(")""", RegexOption.IGNORE_CASE),
        Regex("""("id"\s*:\s*")([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(")"""),
        Regex("""((?:private_key|preshared_key|wg_private_key|access_token|license_key|endpoint_pub_key)\s*=\s*"?)([^"\s,}]+)""", RegexOption.IGNORE_CASE),
        Regex("""(--?(?:access-secret|access-token|auth-key|token|password|private-key|license-key)=)([^\s"']+)""", RegexOption.IGNORE_CASE),
    )

    private val ansiRegex = Regex("""\u001B\[[0-9;?]*[a-zA-Z]""")

    fun sanitizeLogLine(raw: String): String {
        if (raw.isEmpty()) return raw
        var sanitized = if (raw.indexOf('\u001B') >= 0) ansiRegex.replace(raw, "") else raw
        val hasSecretHint = sanitized.indexOf(':') >= 0 ||
            sanitized.indexOf('=') >= 0 ||
            sanitized.indexOf("--access-") >= 0 ||
            sanitized.indexOf("--username ") >= 0 ||
            sanitized.indexOf("-key ") >= 0 ||
            sanitized.indexOf("://") >= 0
        if (!hasSecretHint) return sanitized
        secretPatterns.forEach { rx ->
            sanitized = rx.replace(sanitized) { m ->
                when (m.groupValues.size) {
                    4 -> "${m.groupValues[1]}***${m.groupValues[3]}"
                    3 -> "${m.groupValues[1]}***"
                    else -> "***"
                }
            }
        }
        return sanitized
    }

    private fun resolveLinuxOriginalUser(): String? {
        val sudoUser = System.getenv("SUDO_USER")?.trim()?.takeIf { it.isNotEmpty() && it != "root" }
        if (sudoUser != null) return sudoUser
        val pkUid = System.getenv("PKEXEC_UID")?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        return runCatching {
            val proc = ProcessBuilder("id", "-nu", pkUid.toString())
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            if (proc.waitFor(2, TimeUnit.SECONDS) && proc.exitValue() == 0 && out.isNotEmpty() && out != "root") {
                out
            } else {
                null
            }
        }.getOrNull()
    }

    private fun launchLinuxXdgOpenAsUser(target: String): Boolean {
        val origUser = resolveLinuxOriginalUser() ?: return false
        val targetUid = System.getenv("PKEXEC_UID")?.trim()?.takeIf { it.isNotEmpty() && it.all { c -> c.isDigit() } && it != "0" }
            ?: System.getenv("SUDO_UID")?.trim()?.takeIf { it.isNotEmpty() && it.all { c -> c.isDigit() } && it != "0" }
        val envArgs = buildList {
            add("env")
            System.getenv("DISPLAY")?.takeIf { it.isNotBlank() }?.let { add("DISPLAY=$it") }
            System.getenv("WAYLAND_DISPLAY")?.takeIf { it.isNotBlank() }?.let { add("WAYLAND_DISPLAY=$it") }
            System.getenv("XAUTHORITY")?.takeIf { it.isNotBlank() }?.let { add("XAUTHORITY=$it") }
            val runtimeDir = System.getenv("XDG_RUNTIME_DIR")?.takeIf { it.isNotBlank() }
                ?: targetUid?.let { "/run/user/$it" }
            if (runtimeDir != null) add("XDG_RUNTIME_DIR=$runtimeDir")
            val dbus = System.getenv("DBUS_SESSION_BUS_ADDRESS")?.takeIf { it.isNotBlank() }
                ?: targetUid?.let { "unix:path=/run/user/$it/bus" }
            if (dbus != null) add("DBUS_SESSION_BUS_ADDRESS=$dbus")
            add("xdg-open")
            add(target)
        }
        val candidates = listOf(
            listOf("runuser", "-u", origUser, "--") + envArgs,
            listOf("sudo", "-u", origUser) + envArgs,
        )
        for (cmd in candidates) {
            val ok = runCatching {
                val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
                val finished = proc.waitFor(2, TimeUnit.SECONDS)
                !finished || proc.exitValue() == 0
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    fun openLocalPath(path: String): Result<Unit> = runCatching {
        if (WindowsPrivilegeHelper.isWindows()) {
            ProcessBuilder("explorer.exe", path).start()
        } else if (!launchLinuxXdgOpenAsUser(path)) {
            ProcessBuilder("xdg-open", path).start()
        }
        Unit
    }

    fun openExternalUrl(rawUrl: String): Result<Unit> = runCatching {
        val trimmed = rawUrl.trim()
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase().orEmpty()
        require(scheme == "https" || scheme == "http" || scheme == "tg") {
            "Blocked unsupported external URL scheme: $scheme"
        }
        if (!WindowsPrivilegeHelper.isWindows()) {
            if (launchLinuxXdgOpenAsUser(trimmed)) return@runCatching Unit
        }
        val opened = runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!opened) {
            if (WindowsPrivilegeHelper.isWindows()) {
                // Safe fallback on Windows (especially under elevated Admin tokens where Desktop.browse may fail)
                ProcessBuilder("explorer.exe", trimmed).start()
            } else {
                ProcessBuilder("xdg-open", trimmed).start()
            }
        }
        Unit
    }
}
