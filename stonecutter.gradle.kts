plugins {
    id("dev.kikugie.stonecutter")
    id("fabric-loom") version "1.13.6" apply false
    id("net.minecraftforge.gradle") version "6.0.46" apply false
    id("org.spongepowered.mixin") version "0.7.38" apply false
    id("net.neoforged.moddev") version "2.0.95" apply false
}
stonecutter.active("1.21.1-neoforge")
stonecutter {
    parameters {
        constants.match(node.metadata.project.substringAfterLast('-'), "fabric", "neoforge", "forge")
    }
}
