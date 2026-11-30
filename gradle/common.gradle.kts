val mc = project.name.substringBefore('-')
val loader = project.name.substringAfterLast('-')
val javaVersion = if (mc == "1.20.1") 17 else 21
val rosetta = property("deps.rosetta").toString()

extra["mc"] = mc
extra["rosettaVersion"] = rosetta
extra["rosettaModules"] = listOf("rosetta", "rosetta-networking", "rosetta-attachments")
    .map { "net.rasanovum.rosetta:$it-$mc-$loader" }

version = "${property("mod.version")}+$mc-$loader"
group = "net.rasanovum"
extensions.configure<BasePluginExtension> { archivesName.set("create-rail-ballast") }
repositories {
    maven(rootProject.file("../Rosetta_Library/build/maven-repository")) {
        content { includeGroup("net.rasanovum.rosetta") }
    }
    maven("https://raw.githubusercontent.com/Rasa-Novum/Rosetta_Library/maven/") {
        content { includeGroup("net.rasanovum.rosetta") }
    }
    maven("https://maven.createmod.net")
    maven("https://maven.ithundxr.dev/mirror")
    maven("https://maven.ithundxr.dev/snapshots")
    mavenCentral()
}
extensions.configure<JavaPluginExtension> {
    toolchain.languageVersion.set(JavaLanguageVersion.of(javaVersion))
    withSourcesJar()
}
tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }
tasks.withType<ProcessResources>().configureEach {
    val props = mapOf(
        "version" to project.version,
        "mc" to mc,
        "rosetta" to rosetta,
        "packFormat" to if (mc == "1.20.1") 15 else 34,
        "compatibilityLevel" to "JAVA_$javaVersion"
    )
    inputs.properties(props)
    filesMatching(listOf(
        "fabric.mod.json",
        "META-INF/mods.toml",
        "META-INF/neoforge.mods.toml",
        "pack.mcmeta",
        "create_rail_ballast.mixins.json"
    )) { expand(props) }
    if (loader == "neoforge") filesMatching("create_rail_ballast.mixins.json") {
        filter { line -> if (line.contains("\"refmap\"")) "" else line }
    }
    if (loader != "fabric") exclude("fabric.mod.json")
    if (loader != "forge") exclude("META-INF/mods.toml")
    if (loader != "neoforge") exclude("META-INF/neoforge.mods.toml")
}
dependencies {
    add("testImplementation", "org.junit.jupiter:junit-jupiter:5.11.4")
    add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher:1.11.4")
}
tasks.withType<Test>().configureEach { useJUnitPlatform() }
tasks.withType<JavaExec>().matching { it.name == "runServer" }.configureEach { standardInput = System.`in` }
