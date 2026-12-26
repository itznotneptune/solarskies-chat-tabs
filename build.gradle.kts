plugins {
    id("net.fabricmc.fabric-loom-remap") version "1.18.4"
}

// The jar name carries the Minecraft version, e.g. solarchattabs-1.0.0+1.21.11.jar
version = "${project.property("mod_version")}+${project.property("minecraft_version")}"
group = project.property("maven_group") as String
base.archivesName.set("solarchattabs")

val minecraftVersion = project.property("minecraft_version") as String
val loaderVersion = project.property("loader_version") as String
val fabricApiVersion = project.property("fabric_api_version") as String
val chatPatchesVersion = project.property("chatpatches_version") as String
val yaclVersion = project.property("yacl_version") as String

// Fabric API modules the mod uses. Each is declared in fabric.mod.json with a lower bound at the version built here.
val fabricModules = listOf("fabric-lifecycle-events-v1", "fabric-rendering-v1", "fabric-screen-api-v1", "fabric-key-binding-api-v1")

repositories {
    mavenCentral()
    maven("https://maven.quiltmc.org/repository/release/")
    maven("https://api.modrinth.com/maven") {
        content { includeGroup("maven.modrinth") }
    }
}

java {
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:$loaderVersion")
    for (m in fabricModules) modImplementation(fabricApi.module(m, fabricApiVersion))

    // Regex filters: RE2/J, bundled as a nested jar so players need nothing extra.
    val re2j = "com.google.re2j:re2j:${project.property("re2j_version")}"
    implementation(re2j)
    include(re2j)

    // Optional Mod Menu integration.
    modCompileOnly("maven.modrinth:modmenu:${project.property("modmenu_version")}")

    // Chat Patches is never bundled.
    modCompileOnly("maven.modrinth:chatpatches:$chatPatchesVersion")

    // Dev runtime only. YACL (Chat Patches' dependency) requires the whole Fabric API, so the dev runtime has it.
    modLocalRuntime("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")
    modLocalRuntime("maven.modrinth:chatpatches:$chatPatchesVersion")
    modLocalRuntime("maven.modrinth:yacl:$yaclVersion")
    // YACL's nested jars aren't loaded by the dev runtime; provide them explicitly.
    localRuntime("org.quiltmc.parsers:json:0.2.1")
    localRuntime("org.quiltmc.parsers:gson:0.2.1")
    for (a in listOf("common-image", "common-io", "common-lang")) localRuntime("com.twelvemonkeys.common:$a:3.12.0")
    for (a in listOf("imageio-core", "imageio-metadata", "imageio-webp")) localRuntime("com.twelvemonkeys.imageio:$a:3.12.0")
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "loader_version" to loaderVersion,
        "lifecycle_version" to fabricApi.moduleVersion("fabric-lifecycle-events-v1", fabricApiVersion),
        "rendering_version" to fabricApi.moduleVersion("fabric-rendering-v1", fabricApiVersion),
        "screen_version" to fabricApi.moduleVersion("fabric-screen-api-v1", fabricApiVersion),
        "keybinding_version" to fabricApi.moduleVersion("fabric-key-binding-api-v1", fabricApiVersion),
    )
    inputs.properties(props)
    filesMatching("fabric.mod.json") { expand(props) }
}

tasks.jar {
    from("LICENSE", "COPYING", "THIRD_PARTY_NOTICES.txt")
}

// Reproducible archives: fixed timestamps and a stable entry order.
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

// Local test setup, not part of the repository.
if (file("tests.gradle").exists()) apply(from = "tests.gradle")
