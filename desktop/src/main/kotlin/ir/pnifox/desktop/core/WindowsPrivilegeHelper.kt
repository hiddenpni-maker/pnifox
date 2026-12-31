package ir.pnifox.desktop.core

import java.io.File
import java.util.concurrent.TimeUnit

object WindowsPrivilegeHelper {

    fun isWindows(): Boolean =
        System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)

    fun isLinux(): Boolean =
        System.getProperty("os.name").orEmpty().contains("Linux", ignoreCase = true)

    fun isPackagedExePath(commandPath: String): Boolean =
        commandPath.trim().endsWith("pnifox.exe", ignoreCase = true)

    fun isPackagedExe(): Boolean =
        isPackagedExePath(ProcessHandle.current().info().command().orElse(""))

    /**
     * Locale-independent check: on Windows uses `whoami /groups` SID `S-1-5-32-544`;
     * on Linux checks root UID (`id -u == 0`).
     */
    private fun runBounded(vararg cmd: String, timeoutSec: Long = 3L): Pair<Int, String> {
        val proc = ProcessBuilder(*cmd).redirectErrorStream(true).start()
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
            runCatching { reader.join(500L) }
            return -1 to ""
        }
        runCatching { reader.join(500L) }
        return runCatching { proc.exitValue() }.getOrDefault(-1) to sb.toString()
    }

    fun isAdministrator(): Boolean = runCatching {
        if (!isWindows()) {
            val (code, out) = runBounded("id", "-u")
            return@runCatching code == 0 && out.trim() == "0"
        }
        val (code, out) = runBounded("whoami", "/groups")
        code == 0 && out.lineSequence().any { line ->
            line.contains("S-1-5-32-544") && !line.contains("Deny", ignoreCase = true)
        }
    }.getOrDefault(false)

    fun buildRunAsPowerShellCommand(
        executablePath: String,
        args: List<String> = emptyList(),
        workingDirectory: String,
    ): String {
        val quotedExe = executablePath.replace("'", "''")
        val argExpr = if (args.isEmpty()) {
            ""
        } else {
            val joined = args.joinToString(" ") { arg ->
                "\"${arg.replace(Regex("(\\\\+)(?=\"|\$)"), "\$1\$1").replace("\"", "\\\"")}\""
            }.replace("'", "''")
            " -ArgumentList '$joined'"
        }
        val quotedWorkDir = workingDirectory.replace("'", "''")
        return "try { Start-Process -FilePath '$quotedExe'$argExpr -WorkingDirectory '$quotedWorkDir' -Verb RunAs } catch { exit 1 }"
    }

    fun launchWithElevation(executablePath: String, elevate: Boolean = true): Process {
        if (!elevate) {
            return ProcessBuilder(executablePath).start()
        }
        val workDir = File(executablePath).parentFile?.absolutePath ?: File(System.getProperty("user.dir")).absolutePath
        val psCommand = buildRunAsPowerShellCommand(executablePath = executablePath, workingDirectory = workDir)
        return ProcessBuilder("powershell.exe", "-NoProfile", "-WindowStyle", "Hidden", "-Command", psCommand)
            .start()
    }

    fun relaunchAsAdministrator(
        extraArgs: List<String> = emptyList(),
        waitForUacDecision: Boolean = false,
        dataDirPath: String? = null,
    ): Result<Unit> = runCatching {
        val info = ProcessHandle.current().info()
        val cmd = info.command().orElse(null)
            ?: error("Unable to locate current pnifox executable path")
        val existingArgs = info.arguments().orElse(emptyArray()).toList()
        val args = if (existingArgs.contains("--elevated-attempt")) {
            existingArgs + extraArgs
        } else {
            existingArgs + extraArgs + "--elevated-attempt"
        }
        val workDir = File(System.getProperty("user.dir")).absolutePath
        if (!isWindows()) {
            val readyMarker = File(
                System.getProperty("java.io.tmpdir"),
                "pnifox-elevated-${java.util.UUID.randomUUID()}.ready",
            )
            runCatching { readyMarker.delete() }
            val envArgs = buildList {
                add("pkexec")
                add("env")
                add("PNIFOX_ELEVATED_READY_FILE=${readyMarker.absolutePath}")
                dataDirPath?.takeIf { it.isNotBlank() }?.let { add("PNIFOX_DATA_DIR=$it") }
                listOf("DISPLAY", "XAUTHORITY", "WAYLAND_DISPLAY", "XDG_RUNTIME_DIR", "DBUS_SESSION_BUS_ADDRESS").forEach { key ->
                    System.getenv(key)?.takeIf { it.isNotBlank() }?.let { add("$key=$it") }
                }
                add(cmd)
                addAll(args)
            }
            val proc = ProcessBuilder(envArgs).directory(File(workDir)).start()
            if (waitForUacDecision) {
                val deadline = System.currentTimeMillis() + 60_000L
                var childReady = false
                while (System.currentTimeMillis() < deadline) {
                    if (readyMarker.exists()) {
                        childReady = true
                        runCatching { readyMarker.delete() }
                        break
                    }
                    if (!proc.isAlive) {
                        val code = runCatching { proc.exitValue() }.getOrDefault(-1)
                        error("Polkit elevation prompt was declined or failed (exit=$code)")
                    }
                    Thread.sleep(150L)
                }
                if (!childReady) {
                    runCatching { proc.destroyForcibly() }
                    runCatching { readyMarker.delete() }
                    error("Timed out waiting for Polkit elevation prompt or elevated instance startup")
                }
            }
            return@runCatching Unit
        }
        val psCommand = buildRunAsPowerShellCommand(executablePath = cmd, args = args, workingDirectory = workDir)

        val proc = ProcessBuilder("powershell.exe", "-NoProfile", "-WindowStyle", "Hidden", "-Command", psCommand)
            .start()
        if (waitForUacDecision) {
            val finished = proc.waitFor(60, TimeUnit.SECONDS)
            if (!finished || proc.exitValue() != 0) {
                error("UAC elevation prompt was declined or did not complete")
            }
        }
        Unit
    }
}
