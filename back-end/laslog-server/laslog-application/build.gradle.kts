import java.security.MessageDigest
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
val adapters by sourceSets.creating {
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
val browser by sourceSets.creating {
    java.exclude("org/las/log/identity/session/sdk/**")
    compileClasspath += adapters.runtimeClasspath
    runtimeClasspath += adapters.runtimeClasspath
}
val ssoSdkProbe by sourceSets.creating { compileClasspath += configurations[adapters.runtimeClasspathConfigurationName] }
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
        val expected = mapOf("org.springframework.boot" to "4.1.1",
            "org.springframework.security" to "7.1.1", "org.springframework" to "7.0.9",
            "org.apache.tomcat.embed" to "11.0.26", "tools.jackson.core" to "3.1.7",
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
val bootJar by tasks.registering(BootJar::class) {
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
val browserSupport by sourceSets.creating {
    java.srcDir(rootProject.file("src/testSupport/browser/java"))
    compileClasspath += browser.runtimeClasspath + configurations.testCompileClasspath.get()
}
fun suite(name: String, layer: SourceSet, includeBrowserFixture: Boolean = false): SourceSet =
    sourceSets.create(name) {
        if (name !in setOf("ssoAdapterTest", "ssoRuntimeTest")) {
            java.srcDir(rootProject.file("src/$name/java"))
            resources.srcDir(rootProject.file("src/$name/resources"))
        }
        compileClasspath += layer.runtimeClasspath + configurations.testCompileClasspath.get()
        runtimeClasspath += layer.runtimeClasspath + configurations.testRuntimeClasspath.get()
        if (includeBrowserFixture) {
            compileClasspath += browserSupport.output
            runtimeClasspath += browserSupport.output
        }
    }

fun verify(name: String, tests: SourceSet, purpose: String, configure: Test.() -> Unit = {}) =
    tasks.register<Test>(name) {
        group = "verification"
        description = purpose
        dependsOn("verifySsoStarterDependency")
        inputs.property("ssoMetadataMode", providers.gradleProperty("lasSsoPomOnly").orElse("false"))
        testClassesDirs = tests.output.classesDirs
        classpath = tests.runtimeClasspath
        configure.invoke(this)
    }

verify("verifySsoSessionAdapters", suite("ssoAdapterTest", adapters), "Verify SDK adapters with PostgreSQL")
verify("verifySsoBffRuntime", suite("ssoRuntimeTest", browser, true), "Verify the browser runtime and C2 flows")
val distribution = suite("distributionTest", foundation)
verify("verifyApplicationStartup", distribution, "Exercise the packaged application and bootRun with PostgreSQL") {
    dependsOn(":verifyApplicationDistribution")
    outputs.upToDateWhen { false }
    systemProperty("laslog.distribution.jar", bootJar.flatMap { it.archiveFile }.get().asFile.absolutePath)
    systemProperty("laslog.distribution.repository", providers.gradleProperty("lasSsoArtifactRepository").orElse("").get())
    doFirst { systemProperty("laslog.distribution.fixture-classpath", (browser.runtimeClasspath + distribution.runtimeClasspath).asPath) }
}
tasks.check { dependsOn("verifySsoSessionAdapters", "verifySsoBffRuntime", "verifyApplicationStartup") }

// Explicit acceptance tasks never join the standard build; a missing provider is not a pass.
verify("verifyHumanBrowserFlow", suite("humanBrowserTest", browser, true), "Verify human HTTP and generated browser flows") {
    outputs.upToDateWhen { false }
    inputs.file(rootProject.file("src/humanBrowserTest/resources/human-browser.properties"))
    systemProperty("laslog.human.mode", providers.gradleProperty("laslogHumanBrowserMode").orElse("T01").get())
    systemProperty("laslog.human.projectRoot", rootProject.file("../..").absolutePath)
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.human.node", it) }
}
val gateway = suite("gatewayBrowserTest", browser, true)
fun gatewayCheck(name: String, purpose: String, configure: Test.() -> Unit) = verify(name, gateway, purpose) {
    outputs.upToDateWhen { false }
    inputs.file(rootProject.file("src/gatewayBrowserTest/resources/browser-native.properties"))
    configure.invoke(this)
}
fun Test.nativeProvider() {
    doFirst { systemProperty("laslog.native.pluginRoot", providers.gradleProperty("laslogNativePluginRoot").get()) }
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.browser.node", it) }
}
gatewayCheck("verifyGatewayBrowserNativeFlow", "Exercise actual native challenge delivery, static browser UI and BFF/PG confirmation") {
    nativeProvider()
    providers.gradleProperty("laslogBrowserNativeMode").orNull?.let { systemProperty("laslog.browser.mode", it) }
}
gatewayCheck("verifyGatewayTransferNativeFlow", "Exercise actual confirmed admission and positive native/Limbo/Paper arrival") {
    nativeProvider()
    systemProperty("laslog.transfer.mode", providers.gradleProperty("laslogTransferNativeMode").orElse("all").get())
}
gatewayCheck("verifyGatewayClosureRecovery", "Force native proxy death and recover captured physical closures against real HTTP/PG") {
    nativeProvider()
    systemProperty("laslog.recovery.mode", providers.gradleProperty("laslogClosureRecoveryMode").orElse("all").get())
}
gatewayCheck("verifyGatewayNaturalExpiry", "Verify scheduled natural support expiry against actual online native/Paper connections") {
    nativeProvider()
    systemProperty("laslog.expiry.mode", providers.gradleProperty("laslogNaturalExpiryMode").orElse("all").get())
}
gatewayCheck("verifyGatewayConfiguredEntry", "Verify the configured LASVCPlugin entry with the pinned native routing candidate") {
    nativeProvider()
    systemProperty("laslog.configured.mode", providers.gradleProperty("laslogConfiguredEntryMode").orElse("all").get())
}
gatewayCheck("verifyGatewayStockFlow", "Verify official Velocity, LimboAPI, LASLOG browser confirmation and Paper A/B in isolation") {
    doFirst {
        for ((name, property) in mapOf(
            "laslog.stock.pluginRoot" to "laslogStockPluginRoot",
            "laslog.stock.javaHome" to "laslogStockJavaHome",
            "laslog.stock.pluginSha256" to "laslogStockPluginSha256",
            "laslog.browser.node" to "laslogBrowserNode",
        )) {
            systemProperty(name, providers.gradleProperty(property).get())
        }
    }
}
gatewayCheck("verifyOfflineReleaseNativeFlow", "Verify exact OFFLINE owner release, physical native closure and held old-generation rejection") {
    nativeProvider()
    systemProperty("laslog.offline.mode", providers.gradleProperty("laslogOfflineNativeMode").orElse("all").get())
}
