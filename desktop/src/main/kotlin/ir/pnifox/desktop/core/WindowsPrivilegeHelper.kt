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
    fun isAdministrator(): Boolean = runCatching {
        if (!isWindows()) {
            val proc = ProcessBuilder("id", "-u").redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
            proc.waitFor(3, TimeUnit.SECONDS)
            return@runCatching out == "0"
        }
        val proc = ProcessBuilder("whoami", "/groups")
            .redirectErrorStream(true)
            .start()
        val out = proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
        proc.waitFor(3, TimeUnit.SECONDS)
        out.lineSequence().any { line ->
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
                "\"${arg.replace("\"", "\\\"")}\""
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
            val envArgs = buildList {
                add("pkexec")
                add("env")
                dataDirPath?.takeIf { it.isNotBlank() }?.let { add("PNIFOX_DATA_DIR=$it") }
                listOf("DISPLAY", "XAUTHORITY", "WAYLAND_DISPLAY", "XDG_RUNTIME_DIR", "DBUS_SESSION_BUS_ADDRESS").forEach { key ->
                    System.getenv(key)?.takeIf { it.isNotBlank() }?.let { add("$key=$it") }
                }
                add(cmd)
                addAll(args)
            }
            val proc = ProcessBuilder(envArgs).directory(File(workDir)).start()
            if (waitForUacDecision) {
                // Unlike Windows Start-Process -Verb RunAs, pkexec stays attached for the entire
                // lifetime of the elevated GUI app. Wait briefly for an immediate failure/cancel
                // (e.g. exit 126/127); if still running, the elevated process is starting or active.
                val exitedEarly = proc.waitFor(2, TimeUnit.SECONDS)
                if (exitedEarly && proc.exitValue() != 0) {
                    error("Polkit elevation prompt was declined or failed (exit=${proc.exitValue()})")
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
