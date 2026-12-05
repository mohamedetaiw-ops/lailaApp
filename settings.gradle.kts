pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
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
// The Android app module is added here once it exists. It needs Google's Maven repository.
if (file("app/build.gradle.kts").exists() && System.getenv("PATH_PULSE_CORE_ONLY") == null) {
    include(":app")
}
