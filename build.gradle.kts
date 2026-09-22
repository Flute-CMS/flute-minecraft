plugins {
    java
    id("com.gradleup.shadow") version "8.3.5"
    // Publishing to Modrinth via `./gradlew modrinth`. Only used when you
    // actually set up MODRINTH_TOKEN + modrinthProjectId in gradle.properties.
    id("com.modrinth.minotaur") version "2.8.7"
}

group = "com.flutemc"
version = "1.1.0"

// Toolchain 21, bytecode release 17 → jar runs on any Paper 1.20.1+ server
// using Java 17 or Java 21 alike.
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    withSourcesJar()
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

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")

    testImplementation(platform("org.junit:junit-bom:5.11.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    // ApiPathsTest uses Bukkit's YamlConfiguration; paper-api is compileOnly
    // in main, so add it to the test classpath explicitly.
    testCompileOnly("io.papermc.paper:paper-api:1.20.4-R0.1-SNAPSHOT")
    testRuntimeOnly("io.papermc.paper:paper-api:1.20.4-R0.1-SNAPSHOT")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(17)
}

tasks.test {
    useJUnitPlatform()
}

tasks.shadowJar {
    archiveClassifier.set("")
    archiveBaseName.set("FluteMCLink")

    val shadeBase = "com.flutemc.link.libs"
    relocate("okhttp3", "$shadeBase.okhttp3")
    relocate("okio", "$shadeBase.okio")
    relocate("com.google.gson", "$shadeBase.gson")
    relocate("kotlin", "$shadeBase.kotlin")

    mergeServiceFiles()

    minimize {
        exclude(dependency("com.squareup.okhttp3:.*"))
        exclude(dependency("com.squareup.okio:.*"))
        exclude(dependency("com.google.code.gson:.*"))
    }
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
        "1.20", "1.20.1", "1.20.2", "1.20.3", "1.20.4", "1.20.5", "1.20.6",
        "1.21", "1.21.1", "1.21.2", "1.21.3", "1.21.4", "1.21.5"
    ))
    loaders.set(listOf("paper", "purpur", "folia"))
    changelog.set(modrinthChangelogProp.ifBlank {
        "See https://github.com/Flute-CMS/FluteLink/releases for the " +
                "full changelog."
    })
    // Don't fail the build if token is missing — publishing is opt-in.
    syncBodyFrom.set(provider { rootProject.file("README.md").readText() })
    failSilently.set(true)
}

tasks.named("modrinth") {
    dependsOn(tasks.shadowJar)
}
