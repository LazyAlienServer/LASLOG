import org.springframework.boot.gradle.tasks.bundling.BootJar

plugins { java }

dependencies {
    implementation(project(":laslog-core"))
    // Only the disposable database fixture migrates a database. The host never does.
    testImplementation(libs.spring.boot.starter.flyway)
    testImplementation(libs.flyway.postgresql)
}

val hostToolTest = sourceSets.create("hostToolTest") {
    compileClasspath += sourceSets.test.get().compileClasspath
    runtimeClasspath += sourceSets.test.get().runtimeClasspath
}
tasks.register<Test>("verifyHostTool") {
    group = "verification"
    description = "Exercise host maintenance separately from the browser application"
    testClassesDirs = hostToolTest.output.classesDirs
    classpath = hostToolTest.runtimeClasspath
}
tasks.jar { enabled = false }
val hostToolJar = tasks.register<BootJar>("hostToolJar") {
    group = "build"
    description = "Package the non-Web maintenance entrypoint"
    archiveBaseName.set(rootProject.name)
    archiveClassifier.set("host-tool")
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
    targetJavaVersion = JavaVersion.VERSION_21
    mainClass.set("org.las.log.platform.recovery.host.PlatformHostApplication")
    classpath(sourceSets.main.get().runtimeClasspath)
}
tasks.assemble { dependsOn(hostToolJar) }
tasks.check { dependsOn("verifyHostTool") }
