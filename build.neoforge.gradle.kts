plugins { id("net.neoforged.moddev") }
apply(from = rootProject.file("gradle/common.gradle.kts"))
val mc: String by extra
val rosettaVersion: String by extra
@Suppress("UNCHECKED_CAST")
val rosettaModules = extra["rosettaModules"] as List<String>

repositories {
    maven("https://api.modrinth.com/maven") {
        content { includeGroup("maven.modrinth") }
    }
}
neoForge {
    version = property("deps.neoforge_version") as String
    addModdingDependenciesTo(sourceSets.test.get())
    runs {
        register("client") { client() }
        register("server") { server() }
    }
    mods { register("create_rail_ballast") { sourceSet(sourceSets.main.get()) } }
}
dependencies {
    implementation("maven.modrinth:create:${property("deps.create")}")
    implementation("net.createmod.ponder:ponder-neoforge:1.0.82+mc$mc")
    compileOnly("dev.engine-room.flywheel:flywheel-neoforge-api-$mc:1.0.6")
    runtimeOnly("dev.engine-room.flywheel:flywheel-neoforge-$mc:1.0.6")
    implementation("com.tterrag.registrate:Registrate:MC1.21-1.3.0+67")
    for (module in rosettaModules) {
        val coordinate = "$module:$rosettaVersion"
        implementation(coordinate)
        jarJar(coordinate) { version { strictly("[$rosettaVersion]") } }
    }
}
