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
    // Versions only; each module applies what it needs (so the core can build without the Android SDK).
    plugins {
        id("com.android.application") version "8.7.3"
        kotlin("android") version "2.0.21"
        kotlin("jvm") version "2.0.21"
        kotlin("plugin.serialization") version "2.0.21"
        kotlin("plugin.compose") version "2.0.21"
    }
}
dependencyResolutionManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}
rootProject.name = "event-radar"
include(":core")
// The Android app needs the Android SDK. CI has it; set SKIP_ANDROID=1 to build only the core engine.
if (System.getenv("SKIP_ANDROID") == null) include(":app")
