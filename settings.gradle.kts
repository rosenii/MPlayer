rootProject.name = "MPlayer"

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    providers.environmentVariable("MIUIX_VERSION").orNull?.let { resolved ->
        versionCatalogs { create("libs") { version("miuix", resolved) } }
    }
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Miuix is built from upstream main and published to mavenLocal by scripts/publish-miuix-main.sh.
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeGroup("top.yukonga.miuix.kmp") }
        }
        // The FFmpeg audio decoder is built from the Media3 source by scripts/publish-media3-ffmpeg.sh.
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeModule("androidx.media3", "media3-decoder-ffmpeg") }
        }
        // libmpv with audio filters, only for -Pmpv: built by scripts/publish-libmpv.sh.
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeVersion("dev.jdtech.mpv", "libmpv", "1.0.0-mplayer.1") }
        }
        google()
        mavenCentral()
    }
}

include(":shared")
include(":app")
