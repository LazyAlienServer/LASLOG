import java.security.MessageDigest
import org.gradle.language.jvm.tasks.ProcessResources
import org.springframework.boot.gradle.tasks.bundling.BootJar
import org.springframework.boot.gradle.tasks.run.BootRun

plugins { `java-library` }

dependencies {
    api(project(":laslog-core"))
    api(libs.spring.boot.starter.actuator)
    api(libs.spring.boot.starter.web)
    api(libs.spring.boot.starter.security)
    api(libs.spring.boot.starter.flyway)
    api(libs.spring.boot.starter.validation)
    api(libs.flyway.postgresql)
    testImplementation(testFixtures(project(":laslog-core")))
    testImplementation(libs.spring.boot.webmvc.test)
    testImplementation(libs.spring.security.test)
}

// Keep foundation and adapter-only verification independent of the full browser chain.
val foundation = sourceSets.main.get()
val adapters = sourceSets.create("adapters") {
    java.srcDir("src/browser/java")
    java.include("org/las/log/identity/session/sdk/**")
    compileClasspath += foundation.output
    runtimeClasspath += foundation.output
}
configurations[adapters.implementationConfigurationName].extendsFrom(configurations.implementation.get())
configurations[adapters.runtimeOnlyConfigurationName].extendsFrom(configurations.runtimeOnly.get())
dependencies {
    add(adapters.implementationConfigurationName, platform("org.springframework.security:spring-security-bom:${libs.versions.spring.security.get()}"))
    add(adapters.implementationConfigurationName, "org.las:las-sso-spring-boot-starter:${libs.versions.las.sso.starter.get()}")
}
val browser = sourceSets.create("browser") {
    java.exclude("org/las/log/identity/session/sdk/**")
    compileClasspath += adapters.runtimeClasspath
    runtimeClasspath += adapters.runtimeClasspath
}
val browserBuildVersion = project.version.toString()
tasks.named<ProcessResources>(browser.processResourcesTaskName) {
    inputs.property("laslogBuildVersion", browserBuildVersion)
    filesMatching("META-INF/laslog-operations-version.txt") {
        expand("laslogBuildVersion" to browserBuildVersion)
    }
}
val ssoSdkProbe = sourceSets.create("ssoSdkProbe") {
    compileClasspath += configurations[adapters.runtimeClasspathConfigurationName]
}
val sdkGraph = configurations[adapters.runtimeClasspathConfigurationName]

tasks.register("verifySsoStarterDependency") {
    group = "verification"
    description = "Verify reviewed SDK bytes and dependency alignment on the actual application and core classpaths"
    dependsOn(ssoSdkProbe.classesTaskName)
    doLast {
        val artifacts = sdkGraph.resolvedConfiguration.resolvedArtifacts
        val starter = artifacts.singleOrNull { it.moduleVersion.id.group == "org.las" &&
            it.moduleVersion.id.name == "las-sso-spring-boot-starter" }
        check(starter != null && starter.file.isFile) { "Expected exactly one starter JAR" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(starter.file.readBytes()).joinToString("") { "%02x".format(it) }
        check(starter.moduleVersion.id.version == libs.versions.las.sso.starter.get() &&
            digest == "453cae09ecae9a309a053d0f416824112b573e050766f85da78d469459ecbc21") {
            "Starter version/bytes do not match the reviewed SSO release"
        }
        val expected = mapOf("org.springframework.boot" to "4.1.3",
            "org.springframework.security" to "7.1.3", "org.springframework" to "7.0.11",
            "org.apache.tomcat.embed" to "11.0.30", "tools.jackson.core" to "3.1.8",
            "org.apache.logging.log4j" to "2.25.5")
        for (configuration in listOf(sdkGraph, configurations.runtimeClasspath.get())) {
            configuration.resolvedConfiguration.resolvedArtifacts.forEach { artifact ->
                expected[artifact.moduleVersion.id.group]?.let { version ->
                    check(artifact.moduleVersion.id.version == version) {
                        "Unexpected ${artifact.moduleVersion.id} in ${configuration.name}"
                    }
                }
            }
        }
        logger.lifecycle("Verified starter {} on the complete application distribution classpath", starter.moduleVersion.id)
    }
}

val entrypoint = "org.las.log.LasLogApplication"
val bootJar = tasks.register<BootJar>("bootJar") {
    group = "build"
    dependsOn("verifySsoStarterDependency")
    archiveBaseName.set(rootProject.name)
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
    targetJavaVersion = JavaVersion.VERSION_21
    mainClass.set(entrypoint)
    classpath(browser.runtimeClasspath)
}
tasks.register<BootRun>("bootRun") {
    group = "application"
    dependsOn("verifySsoStarterDependency")
    workingDir(rootProject.projectDir)
    mainClass.set(entrypoint)
    classpath = browser.runtimeClasspath
}
tasks.assemble { dependsOn(bootJar) }

// Compile the verified-callback fixture once and share it only among the browser suites.
val browserSupport = sourceSets.create("browserSupport") {
    compileClasspath += browser.runtimeClasspath + configurations.testCompileClasspath.get()
}
fun suite(name: String, layer: SourceSet, includeBrowserFixture: Boolean = false): SourceSet =
    sourceSets.create(name) {
        compileClasspath += layer.runtimeClasspath + configurations.testCompileClasspath.get()
        runtimeClasspath += layer.runtimeClasspath + configurations.testRuntimeClasspath.get()
        if (includeBrowserFixture) {
            compileClasspath += browserSupport.output
            runtimeClasspath += browserSupport.output
        }
    }

fun verify(name: String, tests: SourceSet, purpose: String) =
    tasks.register<Test>(name) {
        group = "verification"
        description = purpose
        dependsOn("verifySsoStarterDependency")
        inputs.property("ssoMetadataMode", providers.gradleProperty("lasSsoPomOnly").orElse("false"))
        testClassesDirs = tests.output.classesDirs
        classpath = tests.runtimeClasspath
    }

verify("verifySsoSessionAdapters", suite("ssoAdapterTest", adapters), "Verify SDK adapters with PostgreSQL")
verify("verifySsoBffRuntime", suite("ssoRuntimeTest", browser, true), "Verify browser login and independent sessions")
tasks.check { dependsOn("verifySsoSessionAdapters", "verifySsoBffRuntime") }
