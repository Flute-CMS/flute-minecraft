pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases/")
    }
    plugins {
        id("net.fabricmc.fabric-loom") version "1.18.4"
        id("net.neoforged.moddev") version "2.0.148"
    }
}

rootProject.name = "flute-mc-link"

include("core", "paper", "minecraft", "fabric", "neoforge")
