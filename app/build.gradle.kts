plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

android {
    namespace = "com.rosenii.player"
    // Miuix main and androidx.compose 1.13 require compiling against Android API 37.2.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.rosenii.player"
        minSdk = 24
        targetSdk = 37
        versionCode = 1340
        versionName = "1.3.4"
        // The versions of the components, for About → Third-party licenses: read from the version catalog so the page
        // can never disagree with what was built (key=version pairs, parsed in AboutScreen.kt).
        val componentVersions = listOf(
            "kotlin" to libs.versions.kotlin.get(),
            "compose-multiplatform" to libs.versions.compose.multiplatform.get(),
            "miuix" to libs.versions.miuix.get(),
            "androidx-activity" to libs.versions.androidx.activity.get(),
            "androidx-navigationevent" to libs.versions.androidx.navigationevent.get(),
            "media3" to libs.versions.media3.get(),
            "okhttp" to libs.versions.okhttp.get(),
            "smbj" to libs.versions.smbj.get(),
            "commons-net" to libs.versions.commons.net.get(),
            "androidsvg" to libs.versions.androidsvg.get(),
            "gson" to libs.versions.gson.get(),
            "quickjs" to libs.versions.quickjs.get(),
            "hiddenapibypass" to libs.versions.hiddenapibypass.get(),
        )
        buildConfigField(
            "String",
            "DEPENDENCY_VERSIONS",
            "\"" + componentVersions.joinToString(";") { "${it.first}=${it.second}" } + "\"",
        )
    }

    // Miuix main (and androidx.compose 1.13) ship JVM 21 bytecode; inline functions such as miuix-nav's
    // entry<T>() cannot be inlined into a lower target. Kotlin follows compileOptions with AGP's built-in Kotlin.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    // The strings live in :shared as Compose Multiplatform resources (values*/strings.xml). The Android app reads the very same
    // folders as Android resources, so the code that has not been moved to :shared yet keeps using R.string.
    sourceSets.getByName("main").res.srcDir("../shared/src/commonMain/composeResources")

    // Signing values come from environment variables (set by the GitHub workflow from secrets).
    val keystorePath: String? = System.getenv("KEYSTORE_PATH")
    signingConfigs {
        if (!keystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Falls back to the debug key for local builds without KEYSTORE_PATH.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }
}

dependencies {
    // The cross-platform UI (Miuix effects, glass material, settings / about pages, resources) shared with the iOS app.
    implementation(project(":shared"))
    implementation(libs.miuix.ui)
    implementation(libs.miuix.nav)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.icons.symbol)
    implementation(libs.miuix.material)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.glass)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigationevent.compose)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.exoplayer.hls)
    // Software audio decoders (AC3/E-AC3/DTS/TrueHD/...) for tracks the phone's MediaCodec cannot decode.
    implementation(libs.androidx.media3.decoder.ffmpeg)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui.compose)
    implementation(libs.androidx.media3.datasource.okhttp)
    // Disk cache for network songs (SimpleCache + its database).
    implementation(libs.androidx.media3.datasource)
    implementation(libs.androidx.media3.database)
    implementation(libs.okhttp)
    // DNS-over-HTTPS for the `doh` list of a TVBox subscription.
    implementation(libs.okhttp.dnsoverhttps)
    // SMB2/3 client for SMB network sources (pulls in BouncyCastle for NTLM, asn-one, mbassador, slf4j).
    implementation(libs.smbj)
    // FTP/FTPS client for FTP network sources.
    implementation(libs.commons.net)
    // SVG renderer for the Dolby Vision / Atmos badges on video cards.
    implementation(libs.androidsvg)
    // Host-provided library for VOD spider jars (they reference com.google.gson.Gson but do not bundle it).
    implementation(libs.gson)
    // QuickJS runs the MusicFree plugin scripts (音源订阅) for the music search's 音源 tab.
    implementation(libs.quickjs)
    // The toast guard of 订阅源净化 has to replace Toast.sService, which apps targeting API 29+ may not touch by reflection.
    implementation(libs.hiddenapibypass)
    testImplementation("junit:junit:4.13.2")
}
