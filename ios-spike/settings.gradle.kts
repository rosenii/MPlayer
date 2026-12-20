rootProject.name = "MPlayerIosSpike"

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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Miuix is built from upstream main and published to mavenLocal by ../scripts/publish-miuix-main.sh
        // (on macOS this also publishes the iosArm64 / iosSimulatorArm64 klibs).
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeGroup("top.yukonga.miuix.kmp") }
        }
        google()
        mavenCentral()
    }
}

include(":shared")
