plugins {
    id("net.neoforged.moddev")
}

neoForge {
    enable {
        version = "26.3.0.103"
        isDisableRecompilation = true
    }
}

val shared = files(project(":minecraft").sourceSets.main.map { it.output })

dependencies {
    compileOnly(shared)
    implementation(project(":core"))
}

tasks.compileJava { dependsOn(":minecraft:classes") }

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("META-INF/neoforge.mods.toml") { expand(props) }
}

// core and the vanilla code go into the mod jar as classes; Gson comes with Minecraft
tasks.jar {
    from(project(":core").sourceSets.main.map { it.output })
    from(shared)
    archiveBaseName.set("FluteMCLink")
    archiveClassifier.set("neoforge")
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}

// test only: see the fabric build
val probe = sourceSets.create("probe") {
    java.srcDir(project(":minecraft").file("src/probe/java"))
    compileClasspath += sourceSets.main.get().compileClasspath
}
tasks.register<Jar>("probeJar") {
    from(probe.output)
    archiveFileName.set("FluteMCLink-probe-neoforge.jar")
    destinationDirectory.set(layout.buildDirectory.dir("probe"))
}
