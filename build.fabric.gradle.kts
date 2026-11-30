plugins { id("fabric-loom") }
apply(from = rootProject.file("gradle/common.gradle.kts"))
val mc: String by extra
val rosettaVersion: String by extra
@Suppress("UNCHECKED_CAST")
val rosettaModules = extra["rosettaModules"] as List<String>

loom { mixin { defaultRefmapName = "create_rail_ballast.refmap.json"; useLegacyMixinAp = true } }
repositories {
    maven("https://mvn.devos.one/snapshots") {
        content {
            includeGroup("com.simibubi.create")
            includeGroup("com.tterrag.registrate_fabric")
            includeGroup("io.github.tropheusj")
        }
    }
    maven("https://mvn.devos.one/releases") {
        content { includeGroup("io.github.fabricators_of_create.Porting-Lib") }
    }
    maven("https://raw.githubusercontent.com/Fuzss/modresources/main/maven") {
        content { includeGroup("fuzs.forgeconfigapiport") }
    }
    maven("https://maven.jamieswhiteshirt.com/libs-release") {
        content { includeGroup("com.jamieswhiteshirt") }
    }
}
dependencies {
    minecraft("com.mojang:minecraft:$mc")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("deps.fabric_loader")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api")}")
    modImplementation("com.simibubi.create:create-fabric:${property("deps.create")}") {
        exclude(group = "dev.engine-room.flywheel", module = "flywheel-fabric-api-$mc")
    }
    for (module in rosettaModules) {
        val coordinate = "$module:$rosettaVersion"
        modImplementation(coordinate)
        include(coordinate)
    }
}
