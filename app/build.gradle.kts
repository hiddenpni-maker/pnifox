import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) load(FileInputStream(f))
}

android {
    namespace = "ir.pnifox.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "ir.pnifox.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 343
        versionName = "3.3.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    signingConfigs {
        val envStoreFile = System.getenv("ANDROID_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
        val envStorePass = System.getenv("ANDROID_KEYSTORE_PASSWORD")
        val envKeyAlias = System.getenv("ANDROID_KEY_ALIAS")
        val envKeyPass = System.getenv("ANDROID_KEY_PASSWORD")
        when {
            !envStoreFile.isNullOrBlank() &&
                !envStorePass.isNullOrBlank() &&
                !envKeyAlias.isNullOrBlank() &&
                !envKeyPass.isNullOrBlank() &&
                file(envStoreFile).exists() -> {
                create("release") {
                    storeFile = file(envStoreFile)
                    storePassword = envStorePass
                    keyAlias = envKeyAlias
                    keyPassword = envKeyPass
                }
            }
            keystoreProps.containsKey("storeFile") -> {
                create("release") {
                    storeFile = file(keystoreProps.getProperty("storeFile"))
                    storePassword = keystoreProps.getProperty("storePassword")
                    keyAlias = keystoreProps.getProperty("keyAlias")
                    keyPassword = keystoreProps.getProperty("keyPassword")
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val releaseSigning = signingConfigs.findByName("release")
            val buildingAndroidRelease = gradle.startParameter.taskNames.any { task ->
                val t = task.lowercase()
                (t.contains("assemblerelease") || t.contains("bundlerelease") || t.startsWith(":app:")) && t.contains("release")
            }
            if (releaseSigning == null && buildingAndroidRelease && System.getenv("CI") == "true" && System.getenv("PNIFOX_ALLOW_DEBUG_RELEASE") != "true") {
                throw GradleException("Release signing config is missing in CI. Configure ANDROID_KEYSTORE_PATH or set PNIFOX_ALLOW_DEBUG_RELEASE=true explicitly.")
            }
            signingConfig = releaseSigning ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        localeFilters += listOf("en", "fa")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += listOf("**/x86/**", "**/armeabi/**", "**/mips/**", "**/mips64/**")
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar", "*.aar"))))

    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":core:vpn"))
    implementation(project(":core:ui"))

    implementation(project(":feature:home"))
    implementation(project(":feature:servers"))
    implementation(project(":feature:scanner"))
    implementation(project(":feature:dns"))
    implementation(project(":feature:mhr"))
    implementation(project(":feature:stats"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
}
