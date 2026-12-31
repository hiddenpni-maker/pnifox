package ir.pnifox.desktop

import ir.pnifox.desktop.core.WindowsPrivilegeHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WindowsPrivilegeHelperTest {

    private fun findRepoRoot(): File? {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        repeat(5) {
            val candidate = dir ?: return@repeat
            if (File(candidate, "settings.gradle.kts").exists() && File(candidate, "desktop/build.gradle.kts").exists()) {
                return candidate
            }
            dir = candidate.parentFile
        }
        return null
    }

    @Test
    fun `isPackagedExePath detects packaged exe vs raw java runtime`() {
        assertTrue(WindowsPrivilegeHelper.isPackagedExePath("""C:\Program Files\pnifox\pnifox.exe"""))
        assertTrue(WindowsPrivilegeHelper.isPackagedExePath("""D:\Users\O'Connor\pnifox\PNIFOX.EXE"""))
        assertFalse(WindowsPrivilegeHelper.isPackagedExePath("""C:\Program Files\Java\jdk-17\bin\javaw.exe"""))
        assertFalse(WindowsPrivilegeHelper.isPackagedExePath(""))
    }

    @Test
    fun `buildRunAsPowerShellCommand escapes quotes and preserves elevation args`() {
        val cmd = WindowsPrivilegeHelper.buildRunAsPowerShellCommand(
            executablePath = """C:\Program Files\O'Neil\pnifox\pnifox.exe""",
            args = listOf("--elevated-attempt", """arg with "quotes""""),
            workingDirectory = """C:\Users\O'Neil\pnifox""",
        )
        assertTrue(cmd.contains("-Verb RunAs"))
        assertTrue(cmd.contains("O''Neil"))
        assertTrue(cmd.contains("--elevated-attempt"))
        assertTrue(cmd.contains("""\"quotes\""""))
    }

    @Test
    fun `release versions, admin manifest, and cyber-fox Inno Setup assets stay synchronized`() {
        val root = findRepoRoot() ?: return
        val appGradle = File(root, "app/build.gradle.kts").readText()
        val desktopGradle = File(root, "desktop/build.gradle.kts").readText()
        val stateHolder = File(root, "desktop/src/main/kotlin/ir/pnifox/desktop/ui/DesktopStateHolder.kt").readText()
        val releaseNotes = File(root, ".github/release-notes.md").readText()

        val appVer = Regex("""versionName\s*=\s*"([^"]+)"""").find(appGradle)?.groupValues?.get(1)
        val deskVer = Regex("""packageVersion\s*=\s*"([^"]+)"""").find(desktopGradle)?.groupValues?.get(1)
        assertEquals(appVer, deskVer)
        assertTrue(stateHolder.contains("""?: "$appVer""""))

        val faVer = appVer!!.map { ch ->
            if (ch in '0'..'9') ('۰'.code + (ch - '0')).toChar() else ch
        }.joinToString("")
        val topReleaseHeader = releaseNotes.lineSequence().take(8).joinToString("\n")
        assertTrue(
            "Top of release-notes.md must mention current version $appVer / $faVer",
            topReleaseHeader.contains(appVer) || topReleaseHeader.contains(faVer),
        )

        val manifest = File(root, "packaging/windows/pnifox-admin.manifest").readText()
        assertTrue(manifest.contains("""level="requireAdministrator""""))

        val iss = File(root, "packaging/windows/pnifox-setup.iss").readText(Charsets.UTF_8)
        assertTrue(iss.contains("PrivilegesRequired=admin"))
        assertTrue(iss.contains("WizardImageFile=wizard-fox-large.bmp"))
        assertTrue(iss.contains("WizardSmallImageFile=wizard-fox-small.bmp"))
        assertTrue(iss.contains("LaunchNowButton.Caption := 'ورود / Launch'"))
        assertTrue(iss.contains("shellexec"))
        assertTrue(File(root, "packaging/windows/wizard-fox-large.bmp").exists())
        assertTrue(File(root, "packaging/windows/wizard-fox-small.bmp").exists())
    }
}
