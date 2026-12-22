import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing reads a local, git-ignored keystore.properties:
//   storeFile=/home/box/splinklez-secrets/release.jks
//   storePassword=...
//   keyAlias=...
//   keyPassword=...
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "cc.huhm.splinklez"
    compileSdk = 35

    defaultConfig {
        applicationId = "cc.huhm.splinklez"
        minSdk = 26
        targetSdk = 35
        versionCode = 39
        versionName = "1.6.6"

        buildConfigField("String", "API_BASE", "\"https://splinklez.huhm.cc\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"\"")
        buildConfigField("boolean", "PUSH_ENABLED", "true")
        // 1.6.1: Vosk/JNA bring mips, armeabi and x86 copies that no phone needs and that made the APK 49 MB. Keep 64-bit ARM, 32-bit ARM and x86_64 (emulator).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    signingConfigs {
        create("release") {
            if (keystoreProps.isNotEmpty()) {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystoreProps.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // 1.5.5: baseline.prof changed in 1.5.0 and may crash ART on some Samsung Android 17 devices.
        resources.excludes += "assets/dexopt/**"
        // Keep uncompressed, 16 KB-aligned JNI libs (Android 15+ / 16 KB page-size devices).
        jniLibs {
            // 1.6.1: store libs compressed and let the installer extract them (small APK, no in-APK .so mapping needs).
            useLegacyPackaging = true
        }
    }
}

dependencies {
    // Bytecode recovered from the 1.1.0 release for classes not yet rewritten as source (see RECOVERY.md).
    implementation(files("libs/splinklez-1.1.0-recovered.jar"))

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation(platform("androidx.compose:compose-bom:2025.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-text-google-fonts")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")

    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.alphacephei:vosk-android:0.3.47")
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
}

// 1.5.5: AGP still packs assets/dexopt from dependency baseline profiles even
// when packaging.resources.excludes lists them. Disable the ArtProfile tasks
// so the APK does not include baseline.prof / baseline.profm.
tasks.configureEach {
    if (name.contains("ArtProfile") || name.contains("StartupProfile")) {
        enabled = false
    }
}
