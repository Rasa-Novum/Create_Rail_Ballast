pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.kikugie.dev/releases")
        maven("https://maven.fabricmc.net/")
        maven("https://maven.minecraftforge.net/")
        maven("https://maven.neoforged.net/releases/")
        maven("https://maven.sinytra.org/releases")
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.8.0"
    id("dev.kikugie.stonecutter") version "0.7.10"
}
rootProject.name = "create-rail-ballast"
stonecutter {
    create(rootProject) {
        version("1.20.1-fabric", "1.20.1").buildscript = "build.fabric.gradle.kts"
        version("1.20.1-forge", "1.20.1").buildscript = "build.forge.gradle.kts"
        version("1.21.1-neoforge", "1.21.1").buildscript = "build.neoforge.gradle.kts"
        vcsVersion = "1.21.1-neoforge"
    }
}
