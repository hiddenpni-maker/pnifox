import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}

compose.desktop {
    application {
        mainClass = "ir.pnifox.desktop.MainKt"

        buildTypes.release.proguard {
            isEnabled.set(false)
        }

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "pnifox"
            packageVersion = "3.3.3"
            description = "pnifox — Multi-Engine Censorship Circumvention Client (AETHER, Xray, Sing-box, MHR, DNSTT)"
            vendor = "pnifox"
            modules(
                "java.base",
                "java.desktop",
                "java.logging",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.prefs",
                "java.security.jgss",
                "java.security.sasl",
                "java.sql",
                "java.xml",
                "jdk.charsets",
                "jdk.crypto.ec",
                "jdk.crypto.cryptoki",
                "jdk.httpserver",
                "jdk.localedata",
                "jdk.unsupported",
            )

            val coresDir = project.layout.projectDirectory.dir("cores")
            if (coresDir.asFile.exists()) {
                appResourcesRootDir.set(coresDir)
            } else {
                logger.warn("desktop/cores directory not found; run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh before packaging.")
            }

            windows {
                menu = true
                shortcut = true
                perUserInstall = false
                menuGroup = "pnifox"
                dirChooser = true
                upgradeUuid = "9a1c4f0d-61b2-4e7a-9b25-8304c92a7b11"
                val ico = project.file("src/main/resources/pnifox_icon.ico")
                if (ico.exists()) {
                    iconFile.set(ico)
                }
            }

            linux {
                packageName = "pnifox"
                menuGroup = "Network"
                appCategory = "Network"
                shortcut = true
                val png = project.file("src/main/resources/pnifox_logo.png")
                if (png.exists()) {
                    iconFile.set(png)
                }
            }
        }
    }
}
