plugins {
    java
    id("com.gradleup.shadow") version "8.3.8"
    // Publishing to Modrinth via `./gradlew modrinth`. Only used when you
    // actually set up MODRINTH_TOKEN + modrinthProjectId in gradle.properties.
    id("com.modrinth.minotaur") version "2.8.7"
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.extendedclip.com/content/repositories/placeholderapi/")
    maven("https://jitpack.io") { content { includeGroup("com.gitlab.ruany") } }
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.20.4-R0.1-SNAPSHOT")
    compileOnly("me.clip:placeholderapi:2.11.6")
    compileOnly("net.luckperms:api:5.4")
    compileOnly("com.gitlab.ruany:LiteBansAPI:0.6.1")

    implementation(project(":core"))
    implementation("com.google.code.gson:gson:2.11.0")

    testImplementation(platform("org.junit:junit-bom:5.11.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testCompileOnly("io.papermc.paper:paper-api:1.20.4-R0.1-SNAPSHOT")
    testRuntimeOnly("io.papermc.paper:paper-api:1.20.4-R0.1-SNAPSHOT")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// bytecode 17: the jar runs on any Paper 1.20.4+ server, Java 17 or newer
tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
}

tasks.test {
    useJUnitPlatform()
}

tasks.shadowJar {
    archiveClassifier.set("")
    archiveBaseName.set("FluteMCLink")

    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
    relocate("com.google.gson", "com.flutemc.link.libs.gson")
    dependencies { exclude(dependency("com.google.errorprone:.*")) }
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") { expand(props) }
}

// =========================================================================
// Modrinth publishing
//
//   MODRINTH_TOKEN           — PAT from https://modrinth.com/settings/pats
//   modrinthProjectId        — slug or id of your Modrinth project
//   modrinthVersionType      — "release" | "beta" | "alpha" (default release)
//   modrinthChangelog        — free-form markdown (optional)
//
// Configure in ~/.gradle/gradle.properties, not in the repo-tracked file.
// Then: `./gradlew modrinth`.
// =========================================================================
val modrinthProjectIdProp: String? =
    findProperty("modrinthProjectId") as String?
val modrinthChangelogProp: String =
    (findProperty("modrinthChangelog") as String?) ?: ""
val modrinthVersionTypeProp: String =
    (findProperty("modrinthVersionType") as String?) ?: "release"

modrinth {
    token.set(System.getenv("MODRINTH_TOKEN") ?: "")
    // Use the slug from gradle.properties; empty disables the task gracefully.
    projectId.set(modrinthProjectIdProp ?: "flute-mc-link")
    versionNumber.set(project.version.toString())
    versionType.set(modrinthVersionTypeProp)
    versionName.set("FluteMC Link " + project.version)
    uploadFile.set(tasks.shadowJar)
    gameVersions.set(listOf(
        "1.20.4", "1.20.5", "1.20.6",
        "1.21", "1.21.1", "1.21.2", "1.21.3", "1.21.4", "1.21.5", "1.21.6", "1.21.7", "1.21.8",
        "1.21.9", "1.21.10", "1.21.11", "26.1", "26.1.1", "26.1.2", "26.2", "26.3"
    ))
    loaders.set(listOf("paper", "purpur", "folia"))
    changelog.set(modrinthChangelogProp.ifBlank {
        "See https://github.com/Flute-CMS/flute-minecraft/releases for the " +
                "full changelog."
    })
    // Don't fail the build if token is missing — publishing is opt-in.
    syncBodyFrom.set(provider { rootProject.file("../docs/connect/README.md").readText() })
    failSilently.set(true)
}

tasks.named("modrinth") {
    dependsOn(tasks.shadowJar)
}
