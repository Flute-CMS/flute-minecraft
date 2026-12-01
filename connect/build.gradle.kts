subprojects {
    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        if (project.hasProperty("lintWarnings")) {
            options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-serial,-deprecation", "-Werror"))
        }
    }
}
