plugins {
    id("net.fabricmc.fabric-loom")
}

dependencies {
    minecraft("com.mojang:minecraft:26.3")
    implementation("net.fabricmc:fabric-loader:0.20.1")
    for (module in listOf("fabric-api-base", "fabric-lifecycle-events-v1", "fabric-command-api-v2",
            "fabric-networking-api-v1", "fabric-entity-events-v1", "fabric-events-interaction-v0", "fabric-message-api-v1", "fabric-permission-api-v1")) {
        implementation(fabricApi.module(module, "0.166.2+26.3"))
    }
    implementation(project(":minecraft"))
    implementation(project(":core"))
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("fabric.mod.json") { expand(props) }
}

// core and the vanilla code go into the mod jar as classes; Gson comes with Minecraft
tasks.jar {
    from(project(":core").sourceSets.main.map { it.output })
    from(project(":minecraft").sourceSets.main.map { it.output })
    archiveBaseName.set("FluteMCLink")
    archiveClassifier.set("fabric")
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}

// test only: a player inside the server for run-server.sh, where no bot can join this version
val probe = sourceSets.create("probe") {
    java.srcDir(project(":minecraft").file("src/probe/java"))
    compileClasspath += sourceSets.main.get().compileClasspath
}
tasks.register<Jar>("probeJar") {
    from(probe.output)
    archiveFileName.set("FluteMCLink-probe-fabric.jar")
    destinationDirectory.set(layout.buildDirectory.dir("probe"))
}
