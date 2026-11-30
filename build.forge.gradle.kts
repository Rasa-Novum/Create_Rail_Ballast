plugins {
    id("net.minecraftforge.gradle")
    id("org.spongepowered.mixin")
}
apply(from = rootProject.file("gradle/common.gradle.kts"))
val mc: String by extra
val rosettaVersion: String by extra
@Suppress("UNCHECKED_CAST")
val rosettaModules = extra["rosettaModules"] as List<String>

jarJar.enable()
minecraft {
    mappings("official", mc)
    runs {
        for (name in listOf("client", "server")) create(name) {
            workingDirectory(project.file("run"))
            mods { create("create_rail_ballast") { source(sourceSets.main.get()) } }
        }
    }
}
mixin {
    add(sourceSets.main.get(), "create_rail_ballast.refmap.json")
    config("create_rail_ballast.mixins.json")
}
dependencies {
    minecraft("net.minecraftforge:forge:$mc-${property("deps.forge_version")}")
    implementation(fg.deobf("com.simibubi.create:create-$mc:${property("deps.create")}:slim"))
    runtimeOnly("io.github.llamalad7:mixinextras-forge:0.4.1")
    implementation(fg.deobf("net.createmod.ponder:Ponder-Forge-$mc:1.0.91"))
    compileOnly(fg.deobf("dev.engine-room.flywheel:flywheel-forge-api-$mc:1.0.5"))
    runtimeOnly(fg.deobf("dev.engine-room.flywheel:flywheel-forge-$mc:1.0.5"))
    implementation(fg.deobf("com.tterrag.registrate:Registrate:MC1.20-1.3.3"))
    for (module in rosettaModules) {
        implementation(fg.deobf("$module:$rosettaVersion"))
        jarJar("$module:[$rosettaVersion]")
    }
    annotationProcessor("org.spongepowered:mixin:0.8.5:processor")
}
tasks.named<Jar>("jar") { manifest.attributes["MixinConfigs"] = "create_rail_ballast.mixins.json" }
