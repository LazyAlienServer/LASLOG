import java.security.MessageDigest
import java.util.jar.JarFile

plugins {
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
    alias(libs.plugins.spotless)
    java
}

group = "org.las.log"
version = "0.1.0-c2.4"

sourceSets.test { java.srcDir("src/testSupport/java") }

// Keep formatting independent of check while existing sources migrate file by file.
spotless {
    isEnforceCheck = false
    java {
        val sources = fileTree("src") { include("*/java/**/*.java", "testSupport/*/java/**/*.java") }
        val paths = providers.gradleProperty("laslogFormatFiles").orNull
        if (paths == null) {
            target(sources)
        } else {
            val selected = paths.split(',').map { file(it.trim()) }
            require(selected.all { it in sources }) { "Select Java sources under src/<sourceSet>/java" }
            target(files(selected))
        }
        googleJavaFormat(libs.versions.google.java.format.get()).aosp().reflowLongStrings(false)
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
}

// Match the reviewed SSO release, including fixes newer than Boot's managed baseline.
extra["tomcat.version"] = libs.versions.tomcat.get()
dependencyManagement {
    imports {
        mavenBom("org.springframework.security:spring-security-bom:${libs.versions.spring.security.get()}")
        mavenBom("tools.jackson:jackson-bom:${libs.versions.jackson.get()}")
    }
}

// Complete application dependency graph; core/host classpaths remain independent of the SDK.
val ssoStarterProbe = configurations.create("ssoStarterProbe") {
    isCanBeConsumed = false
    isCanBeResolved = true
    extendsFrom(configurations.implementation.get(), configurations.runtimeOnly.get())
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(org.gradle.api.attributes.java.TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 21)
    }
    resolutionStrategy.activateDependencyLocking()
}

dependencies {
    add(ssoStarterProbe.name, platform("org.springframework.security:spring-security-bom:${libs.versions.spring.security.get()}"))
    add(ssoStarterProbe.name, "org.las:las-sso-spring-boot-starter:${libs.versions.las.sso.starter.get()}")
}

val compileSsoSdkProbe = tasks.register<JavaCompile>("compileSsoSdkProbe") {
    source("src/ssoSdkProbe/java")
    classpath = ssoStarterProbe
    destinationDirectory = layout.buildDirectory.dir("classes/ssoSdkProbe")
}

// Compile existing application adapters once, outside the core used by the non-Web host tool.
val ssoAdaptersOutput = layout.buildDirectory.dir("classes/ssoAdapters")
val ssoAdapterTestsOutput = layout.buildDirectory.dir("classes/ssoAdapterTest")
val ssoRuntimeOutput = layout.buildDirectory.dir("classes/ssoRuntime")
val ssoRuntimeTestsOutput = layout.buildDirectory.dir("classes/ssoRuntimeTest")
val compileSsoAdapters = tasks.register<JavaCompile>("compileSsoAdapters") {
    dependsOn(tasks.named("classes"))
    source("src/ssoAdapters/java")
    classpath = files(sourceSets.main.get().output, ssoStarterProbe)
    destinationDirectory = ssoAdaptersOutput
}
val compileSsoAdapterTests = tasks.register<JavaCompile>("compileSsoAdapterTests") {
    dependsOn(compileSsoAdapters)
    source("src/ssoAdapterTest/java")
    classpath = files(sourceSets.main.get().output, ssoAdaptersOutput,
        configurations.testCompileClasspath, ssoStarterProbe)
    destinationDirectory = ssoAdapterTestsOutput
}
tasks.register<Test>("verifySsoSessionAdapters") {
    group = "verification"
    description = "Exercise session adapters with the pinned public SDK and real PostgreSQL"
    dependsOn(compileSsoAdapterTests, tasks.named("verifySsoStarterDependency"))
    inputs.property("ssoMetadataMode", providers.gradleProperty("lasSsoPomOnly").orElse("false"))
    testClassesDirs = files(ssoAdapterTestsOutput)
    classpath = files(ssoAdapterTestsOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
}

val compileSsoRuntime = tasks.register<JavaCompile>("compileSsoRuntime") {
    dependsOn(compileSsoAdapters)
    source("src/ssoRuntime/java")
    classpath = files(sourceSets.main.get().output, ssoAdaptersOutput, ssoStarterProbe)
    destinationDirectory = ssoRuntimeOutput
}
val applicationClasspath = files(sourceSets.main.get().output, ssoAdaptersOutput, ssoRuntimeOutput, ssoStarterProbe)
tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    dependsOn(compileSsoRuntime, tasks.named("verifySsoStarterDependency"))
    mainClass = "org.las.log.LasLogApplication"
    classpath(applicationClasspath)
}
tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    dependsOn(compileSsoRuntime, tasks.named("verifySsoStarterDependency"))
    mainClass = "org.las.log.LasLogApplication"
    classpath = applicationClasspath
}
tasks.named<Jar>("jar") { archiveClassifier = "core" }
val hostToolOutput = layout.buildDirectory.dir("classes/hostTool")
val compileHostTool = tasks.register<JavaCompile>("compileHostTool") {
    dependsOn(tasks.named("classes"))
    source("src/hostTool/java")
    classpath = files(sourceSets.main.get().output, configurations.compileClasspath)
    destinationDirectory = hostToolOutput
}
tasks.register<org.springframework.boot.gradle.tasks.bundling.BootJar>("hostToolJar") {
    group = "build"
    description = "Build isolated non-web Windows/Linux host maintenance entrypoint without BFF/session startup"
    dependsOn(compileHostTool)
    archiveClassifier = "host-tool"
    targetJavaVersion = JavaVersion.VERSION_21
    mainClass = "org.las.log.platform.recovery.host.PlatformHostApplication"
    classpath(files(hostToolOutput, sourceSets.main.get().output, configurations.runtimeClasspath))
}
val hostToolTestsOutput = layout.buildDirectory.dir("classes/hostToolTest")
val compileHostToolTests = tasks.register<JavaCompile>("compileHostToolTests") {
    dependsOn(compileHostTool)
    source("src/hostToolTest/java")
    classpath = files(hostToolOutput, sourceSets.main.get().output, configurations.testCompileClasspath)
    destinationDirectory = hostToolTestsOutput
}
tasks.register<Test>("verifyHostTool") {
    group = "verification"
    description = "Verify isolated host context leaves browser custody untouched with real PostgreSQL"
    dependsOn(compileHostToolTests)
    testClassesDirs = files(hostToolTestsOutput)
    classpath = files(hostToolTestsOutput, hostToolOutput, sourceSets.main.get().output, configurations.testRuntimeClasspath)
}
val compileSsoRuntimeTests = tasks.register<JavaCompile>("compileSsoRuntimeTests") {
    dependsOn(compileSsoRuntime)
    source("src/ssoRuntimeTest/java", "src/testSupport/java", "src/testSupport/browser/java", "src/testSupport/tls/java")
    classpath = files(sourceSets.main.get().output, ssoAdaptersOutput, ssoRuntimeOutput,
        configurations.testCompileClasspath, ssoStarterProbe)
    destinationDirectory = ssoRuntimeTestsOutput
}
tasks.register<Test>("verifySsoBffRuntime") {
    group = "verification"
    description = "Verify complete application BFF chain/CSRF/session routes and bounded jobs against the fixed SDK"
    dependsOn(compileSsoRuntimeTests, tasks.named("verifySsoStarterDependency"))
    inputs.property("ssoMetadataMode", providers.gradleProperty("lasSsoPomOnly").orElse("false"))
    testClassesDirs = files(ssoRuntimeTestsOutput)
    classpath = files(ssoRuntimeTestsOutput, ssoRuntimeOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
}

// Real main HTTP/PostgreSQL application + the separately prepared, exact native-provider experiment.
val gatewayNativeTest = sourceSets.create("gatewayNativeTest") {
    compileClasspath += sourceSets.main.get().output + sourceSets.test.get().output + configurations.testCompileClasspath.get()
    runtimeClasspath += sourceSets.main.get().output + sourceSets.test.get().output + configurations.testRuntimeClasspath.get()
}
tasks.named(gatewayNativeTest.compileJavaTaskName) { dependsOn(tasks.named("testClasses")) }
tasks.register<Test>("verifyGatewayNativeFlow") {
    group = "verification"
    description = "Exercise real gateway login HTTP/PG with the opt-in exact native proxy and main plugin client"
    testClassesDirs = gatewayNativeTest.output.classesDirs
    classpath = gatewayNativeTest.runtimeClasspath
    doFirst { systemProperty("laslog.native.pluginRoot", providers.gradleProperty("laslogNativePluginRoot").get()) }
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogNativeMode").orNull?.let { systemProperty("laslog.native.mode", it) }
}

val gatewayBrowserTestsOutput = layout.buildDirectory.dir("classes/gatewayBrowserTest")
val compileGatewayBrowserTests = tasks.register<JavaCompile>("compileGatewayBrowserTests") {
    dependsOn(compileSsoRuntime)
    source("src/gatewayBrowserTest/java", "src/testSupport/browser/java")
    classpath = files(sourceSets.main.get().output, ssoAdaptersOutput, ssoRuntimeOutput,
        configurations.testCompileClasspath, ssoStarterProbe)
    destinationDirectory = gatewayBrowserTestsOutput
}
tasks.register<Test>("verifyGatewayBrowserNativeFlow") {
    group = "verification"
    description = "Exercise actual native challenge delivery, static browser UI and BFF/PG confirmation"
    dependsOn(compileGatewayBrowserTests, tasks.named("verifySsoStarterDependency"))
    // Explicit environment acceptance must execute again after Docker/provider/browser recovery.
    outputs.upToDateWhen { false }
    inputs.file("src/gatewayBrowserTest/resources/browser-native.properties")
    testClassesDirs = files(gatewayBrowserTestsOutput)
    classpath = files(gatewayBrowserTestsOutput, ssoRuntimeOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
    doFirst { systemProperty("laslog.native.pluginRoot", providers.gradleProperty("laslogNativePluginRoot").get()) }
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.browser.node", it) }
    providers.gradleProperty("laslogBrowserNativeMode").orNull?.let { systemProperty("laslog.browser.mode", it) }
}
tasks.register<Test>("verifyGatewayTransferNativeFlow") {
    group = "verification"
    description = "Exercise actual confirmed admission and positive native/Limbo/Paper arrival"
    dependsOn(compileGatewayBrowserTests, tasks.named("verifySsoStarterDependency"))
    outputs.upToDateWhen { false }
    inputs.file("src/gatewayBrowserTest/resources/browser-native.properties")
    testClassesDirs = files(gatewayBrowserTestsOutput)
    classpath = files(gatewayBrowserTestsOutput, ssoRuntimeOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
    doFirst { systemProperty("laslog.native.pluginRoot", providers.gradleProperty("laslogNativePluginRoot").get()) }
    systemProperty("laslog.transfer.mode", providers.gradleProperty("laslogTransferNativeMode").orElse("all").get())
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.browser.node", it) }
}
tasks.register<Test>("verifyGatewayClosureRecovery") {
    group = "verification"
    description = "Force native proxy death and recover captured physical closures against real HTTP/PG"
    dependsOn(compileGatewayBrowserTests, tasks.named("verifySsoStarterDependency"))
    outputs.upToDateWhen { false }
    inputs.file("src/gatewayBrowserTest/resources/browser-native.properties")
    testClassesDirs = files(gatewayBrowserTestsOutput)
    classpath = files(gatewayBrowserTestsOutput, ssoRuntimeOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
    doFirst { systemProperty("laslog.native.pluginRoot", providers.gradleProperty("laslogNativePluginRoot").get()) }
    systemProperty("laslog.recovery.mode", providers.gradleProperty("laslogClosureRecoveryMode").orElse("all").get())
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.browser.node", it) }
}
tasks.register<Test>("verifyGatewayNaturalExpiry") {
    group = "verification"
    description = "Verify scheduled natural support expiry against actual online native/Paper connections"
    dependsOn(compileGatewayBrowserTests, tasks.named("verifySsoStarterDependency"))
    outputs.upToDateWhen { false }
    inputs.file("src/gatewayBrowserTest/resources/browser-native.properties")
    testClassesDirs = files(gatewayBrowserTestsOutput)
    classpath = files(gatewayBrowserTestsOutput, ssoRuntimeOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
    doFirst { systemProperty("laslog.native.pluginRoot", providers.gradleProperty("laslogNativePluginRoot").get()) }
    systemProperty("laslog.expiry.mode", providers.gradleProperty("laslogNaturalExpiryMode").orElse("all").get())
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.browser.node", it) }
}
tasks.register<Test>("verifyGatewayConfiguredEntry") {
    group = "verification"
    description = "Verify the configured LASVCPlugin entry with the pinned native routing candidate"
    dependsOn(compileGatewayBrowserTests, tasks.named("verifySsoStarterDependency"))
    outputs.upToDateWhen { false }
    inputs.file("src/gatewayBrowserTest/resources/browser-native.properties")
    testClassesDirs = files(gatewayBrowserTestsOutput)
    classpath = files(gatewayBrowserTestsOutput, ssoRuntimeOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
    doFirst { systemProperty("laslog.native.pluginRoot", providers.gradleProperty("laslogNativePluginRoot").get()) }
    systemProperty("laslog.configured.mode", providers.gradleProperty("laslogConfiguredEntryMode").orElse("all").get())
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.browser.node", it) }
}

tasks.register<Test>("verifyGatewayStockFlow") {
    group = "verification"
    description = "Verify official Velocity, LimboAPI, LASLOG browser confirmation and Paper A/B in isolation"
    dependsOn(compileGatewayBrowserTests, tasks.named("verifySsoStarterDependency"))
    outputs.upToDateWhen { false }
    inputs.file("src/gatewayBrowserTest/resources/browser-native.properties")
    testClassesDirs = files(gatewayBrowserTestsOutput)
    classpath = files(gatewayBrowserTestsOutput, ssoRuntimeOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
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

tasks.register<Test>("verifyOfflineReleaseNativeFlow") {
    group = "verification"
    description = "Verify exact OFFLINE owner release, physical native closure and held old-generation rejection"
    dependsOn(compileGatewayBrowserTests, tasks.named("verifySsoStarterDependency"))
    outputs.upToDateWhen { false }
    inputs.file("src/gatewayBrowserTest/resources/browser-native.properties")
    testClassesDirs = files(gatewayBrowserTestsOutput)
    classpath = files(gatewayBrowserTestsOutput, ssoRuntimeOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
    doFirst { systemProperty("laslog.native.pluginRoot", providers.gradleProperty("laslogNativePluginRoot").get()) }
    systemProperty("laslog.offline.mode", providers.gradleProperty("laslogOfflineNativeMode").orElse("all").get())
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.browser.node", it) }
}

tasks.register("verifySsoStarterDependency") {
    group = "verification"
    description = "Verify reviewed SDK bytes and dependency alignment on the actual application and core classpaths"
    dependsOn(compileSsoSdkProbe)
    doLast {
        val artifacts = ssoStarterProbe.resolvedConfiguration.resolvedArtifacts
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
        for (configuration in listOf(ssoStarterProbe, configurations.runtimeClasspath.get())) {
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

tasks.register("verifyApplicationDistribution") {
    group = "verification"
    description = "Verify executable application and isolated host-tool artifact contracts"
    dependsOn(tasks.named("bootJar"), tasks.named("hostToolJar"))
    doLast {
        val application = tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar").get().archiveFile.get().asFile
        val host = tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("hostToolJar").get().archiveFile.get().asFile
        for ((artifact, isApplication) in listOf(application to true, host to false)) {
            JarFile(artifact).use { jar ->
                val entries = jar.entries().asSequence().map { it.name }.toSet()
                check(("BOOT-INF/classes/org/las/log/identity/bff/BffRuntimeConfiguration.class" in entries) == isApplication) { "BFF packaging differs: ${artifact.name}" }
                check(entries.any { it.startsWith("BOOT-INF/lib/las-sso-spring-boot-starter-") } == isApplication) { "SDK packaging differs: ${artifact.name}" }
                check(entries.any { it.startsWith("BOOT-INF/lib/spring-security-oauth2-") } == isApplication) { "OAuth2 packaging differs: ${artifact.name}" }
                check(("BOOT-INF/classes/org/las/log/platform/recovery/host/PlatformHostApplication.class" in entries) == !isApplication) { "Host entrypoint packaging differs: ${artifact.name}" }
                check(entries.none { it.endsWith("Test.class") || it.contains("/__fixture/") || it.contains("/ssoSdkProbe/") || it.contains("/w08login/") }) { "Test/probe fixture leaked: ${artifact.name}" }
                check(jar.manifest.mainAttributes.getValue("Start-Class") == if (isApplication) "org.las.log.LasLogApplication" else "org.las.log.platform.recovery.host.PlatformHostApplication") { "Wrong executable entrypoint: ${artifact.name}" }
            }
        }
    }
}

val compileDistributionTests = tasks.register<JavaCompile>("compileDistributionTests") {
    dependsOn(tasks.named("testClasses"))
    source("src/distributionTest/java", "src/testSupport/tls/java")
    classpath = files(sourceSets.main.get().output, configurations.testCompileClasspath)
    destinationDirectory = layout.buildDirectory.dir("classes/distributionTest")
}
tasks.register<Test>("verifyApplicationStartup") {
    group = "verification"
    description = "Run default executable and bootRun with disposable PostgreSQL and fail-closed configuration cases"
    dependsOn(compileDistributionTests, tasks.named("verifyApplicationDistribution"))
    testClassesDirs = files(compileDistributionTests.flatMap { it.destinationDirectory })
    classpath = files(testClassesDirs, sourceSets.main.get().output, configurations.testRuntimeClasspath)
    outputs.upToDateWhen { false }
    systemProperty("laslog.distribution.jar", tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar").flatMap { it.archiveFile }.get().asFile.absolutePath)
    systemProperty("laslog.distribution.repository", providers.gradleProperty("lasSsoArtifactRepository").orElse("").get())
    systemProperty("laslog.distribution.fixture-classpath", files(compileDistributionTests.flatMap { it.destinationDirectory }, applicationClasspath, configurations.testRuntimeClasspath).asPath)
}

val compileHumanBrowserTests = tasks.register<JavaCompile>("compileHumanBrowserTests") {
    dependsOn(compileSsoRuntime, tasks.named("testClasses"))
    source("src/humanBrowserTest/java", "src/testSupport/browser/java")
    classpath = files(sourceSets.main.get().output, ssoAdaptersOutput, ssoRuntimeOutput, configurations.testCompileClasspath, ssoStarterProbe)
    destinationDirectory = layout.buildDirectory.dir("classes/humanBrowserTest")
}
tasks.register<Test>("verifyHumanBrowserFlow") {
    group = "verification"
    description = "Run explicit real human API/PG and generated-static browser acceptance without native/plugin processes"
    dependsOn(compileHumanBrowserTests, tasks.named("verifySsoStarterDependency"))
    outputs.upToDateWhen { false }
    inputs.file("src/humanBrowserTest/resources/human-browser.properties")
    testClassesDirs = files(compileHumanBrowserTests.flatMap { it.destinationDirectory })
    classpath = files(testClassesDirs, sourceSets.main.get().output, sourceSets.test.get().output, ssoAdaptersOutput, ssoRuntimeOutput, configurations.testRuntimeClasspath, ssoStarterProbe)
    systemProperty("laslog.human.mode", providers.gradleProperty("laslogHumanBrowserMode").orElse("T01").get())
    systemProperty("laslog.human.projectRoot", layout.projectDirectory.dir("../..").asFile.absolutePath)
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.human.node", it) }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

dependencies {
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.mybatis.spring.boot.starter)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.flyway.postgresql)
    implementation(libs.commonmark)
    implementation(libs.imageio.webp)
    runtimeOnly(libs.postgresql)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.webmvc.test)
    testImplementation(libs.spring.security.test)
    testImplementation(libs.spring.boot.testcontainers)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.testcontainers.postgresql)
    testRuntimeOnly(libs.junit.platform.launcher)
}

dependencyLocking {
    lockAllConfigurations()
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.named("check") {
    dependsOn("verifySsoSessionAdapters", "verifySsoBffRuntime", "verifyHostTool", "verifyApplicationDistribution", "verifyApplicationStartup")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

tasks.wrapper {
    gradleVersion = "9.6.1"
    distributionSha256Sum = "9c0f7faeeb306cb14e4279a3e084ca6b596894089a0638e68a07c945a32c9e14"
    networkTimeout = 60_000
}
