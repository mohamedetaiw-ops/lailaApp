pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
    plugins {
        id("com.android.application") version "8.7.3"
        id("org.jetbrains.kotlin.android") version "2.0.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
        id("org.jetbrains.kotlin.jvm") version "2.0.21"
        id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21"
    }
}
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}
rootProject.name = "path-pulse"
include(":core")
// The Android app needs Google's Maven repository. Set PATH_PULSE_CORE_ONLY to work on core alone.
if (file("app/build.gradle.kts").exists() && System.getenv("PATH_PULSE_CORE_ONLY") == null) {
    include(":app")
}
