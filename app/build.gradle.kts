plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

android {
    namespace = "com.plauto.waveline"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.plauto.waveline"
        minSdk = 24
        targetSdk = 36
        // CI passes -PversionCode / -PversionName (see .github/workflows/build-apk.yml); local builds use these defaults.
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "1.0.0"
        buildConfigField("long", "BUILD_TIME_MS", "${System.currentTimeMillis()}L")

        // Target 64-bit ARM phones only (drops x86_64 emulator/Chromebook native libs to save ~25-30 MB).
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // Keep only supported app locales to strip unused translations from dependencies.
    androidResources {
        localeFilters += listOf("en", "tr")
    }

    // A fixed signing key keeps every CI build upgradeable in place. It is a throw-away
    // sideloading key committed on purpose; override it with environment variables or
    // your own keystore before publishing anywhere.
    signingConfigs {
        create("waveline") {
            storeFile = file(System.getenv("WAVELINE_KEYSTORE") ?: "waveline-dev.jks")
            storePassword = System.getenv("WAVELINE_STORE_PASSWORD") ?: "waveline-dev"
            keyAlias = System.getenv("WAVELINE_KEY_ALIAS") ?: "waveline"
            keyPassword = System.getenv("WAVELINE_KEY_PASSWORD") ?: "waveline-dev"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("waveline")
        }
        release {
            // R8 strips unused Compose/Material icons and dependencies while proguard-rules.pro preserves Chaquopy's bridge.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("waveline")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "/META-INF/INDEX.LIST",
            "DebugProbesKt.bin",
        )
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// yt-dlp is pure Python, so it needs no native build. It is resolved from PyPI at build time,
// which means every CI build bundles the newest release (YouTube breaks old versions often).
chaquopy {
    defaultConfig {
        version = "3.13"
        pip {
            install("yt-dlp")
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-datasource:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    implementation("sh.calvin.reorderable:reorderable:2.4.3") // drag to reorder lists

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // Android's own is only a stub in unit tests
}
