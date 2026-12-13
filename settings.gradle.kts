pluginManagement {
    repositories {
        maven { url = uri("https://maven.leclowndu93150.dev/releases") }
        // Central 429s GitHub runners on cache miss; portal redirects there.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        gradlePluginPortal()
        mavenCentral()
        maven { url = uri("https://maven.fabricmc.net/") }
        maven { url = uri("https://maven.neoforged.net/releases") }
        maven { url = uri("https://repo.spongepowered.org/repository/maven-public/") }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("dev.prism.settings") version "0.7.0"
}

rootProject.name = "warfactory-ultimate-weight"

// Standalone compile-time annotation processor that indexes @CompatPlugin classes. Plain Java
// subproject (not a Minecraft module), so it is included directly rather than through prism.
include("compat-processor")

prism {
    sharedCommon("shared")
    version("1.20.1") {
        common()
        fabric()
        forge()
    }
    version("1.21.1") {
        common()
        neoforge()
        lexForge()
        fabric()
    }
    version("26.1") {
        common()
        neoforge()
        fabric()
    }
    version("26.2") {
        common()
        neoforge()
        fabric()
    }
    version("26.3") {
        common()
        neoforge()
        fabric()
    }
    version("1.12.2") {
        legacyForge()
    }
}
