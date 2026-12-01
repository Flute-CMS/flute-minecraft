plugins {
    `java-library`
}

repositories {
    mavenCentral()
}

dependencies {
    // every platform ships Gson: Paper shades it, the Minecraft server has it on its classpath
    compileOnlyApi("com.google.code.gson:gson:2.11.0")
    compileOnly("net.luckperms:api:5.4")

    testImplementation("com.google.code.gson:gson:2.11.0")
    testImplementation(platform("org.junit:junit-bom:5.11.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.yaml:snakeyaml:2.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
}

tasks.test {
    useJUnitPlatform()
}
