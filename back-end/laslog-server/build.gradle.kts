import java.security.MessageDigest

plugins {
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
    java
}

group = "org.las.log"
version = "0.1.0-SNAPSHOT"

// Match the reviewed development delivery, including fixes newer than Boot's managed baseline.
extra["tomcat.version"] = libs.versions.tomcat.get()
dependencyManagement {
    imports {
        mavenBom("org.springframework.security:spring-security-bom:${libs.versions.spring.security.get()}")
        mavenBom("tools.jackson:jackson-bom:${libs.versions.jackson.get()}")
    }
}

// Resolve the library in an isolated probe; do not auto-configure an unfinished OIDC integration.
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
    // Included source is locked by its owning SSO build; its substituted module isn't an artifact.
    if (providers.gradleProperty("lasSsoSourceBuild").isPresent) {
        resolutionStrategy.deactivateDependencyLocking()
    } else {
        resolutionStrategy.activateDependencyLocking()
    }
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

// Staged SDK adapters are exercised against the fixed delivery without loading the starter
// in the foundation application. W04 will explicitly wire the accepted runtime slice.
val ssoAdaptersOutput = layout.buildDirectory.dir("classes/ssoAdapters")
val ssoAdapterTestsOutput = layout.buildDirectory.dir("classes/ssoAdapterTest")
val bffRuntime = providers.gradleProperty("lasSsoBffRuntime").map(String::toBoolean).getOrElse(false)
val ssoRuntimeOutput = layout.buildDirectory.dir("classes/ssoRuntime")
val ssoRuntimeTestsOutput = layout.buildDirectory.dir("classes/ssoRuntimeTest")
if (bffRuntime) {
    require(!providers.gradleProperty("lasSsoSourceBuild").isPresent) { "BFF runtime requires the reviewed artifact delivery" }
    sourceSets.main { java.srcDirs("src/ssoAdapters/java", "src/ssoRuntime/java") }
    dependencies {
        implementation(platform("org.springframework.security:spring-security-bom:${libs.versions.spring.security.get()}"))
        implementation("org.las:las-sso-spring-boot-starter:${libs.versions.las.sso.starter.get()}")
    }
    tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
        dependsOn("verifySsoStarterDependency")
        archiveClassifier = "bff"
    }
    tasks.named<Jar>("jar") { archiveClassifier = "bff-plain" }
}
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
    description = "Exercise staged session adapters with the pinned public SDK and real PostgreSQL"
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
    doFirst { check(!bffRuntime) { "Build hostToolJar separately without lasSsoBffRuntime" } }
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
    source("src/ssoRuntimeTest/java")
    classpath = files(sourceSets.main.get().output, ssoAdaptersOutput, ssoRuntimeOutput,
        configurations.testCompileClasspath, ssoStarterProbe)
    destinationDirectory = ssoRuntimeTestsOutput
}
tasks.register<Test>("verifySsoBffRuntime") {
    group = "verification"
    description = "Verify opt-in BFF chain/CSRF/session routes and bounded jobs against the fixed SDK"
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
    systemProperty("laslog.native.pluginRoot", layout.projectDirectory.dir("../../../LASVCPlugin").asFile.absolutePath)
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogNativeMode").orNull?.let { systemProperty("laslog.native.mode", it) }
}

val gatewayBrowserTestsOutput = layout.buildDirectory.dir("classes/gatewayBrowserTest")
val compileGatewayBrowserTests = tasks.register<JavaCompile>("compileGatewayBrowserTests") {
    dependsOn(compileSsoRuntime)
    source("src/gatewayBrowserTest/java")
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
    systemProperty("laslog.native.pluginRoot", layout.projectDirectory.dir("../../../LASVCPlugin").asFile.absolutePath)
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
    systemProperty("laslog.native.pluginRoot", layout.projectDirectory.dir("../../../LASVCPlugin").asFile.absolutePath)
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
    systemProperty("laslog.native.pluginRoot", layout.projectDirectory.dir("../../../LASVCPlugin").asFile.absolutePath)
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
    systemProperty("laslog.native.pluginRoot", layout.projectDirectory.dir("../../../LASVCPlugin").asFile.absolutePath)
    systemProperty("laslog.expiry.mode", providers.gradleProperty("laslogNaturalExpiryMode").orElse("all").get())
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.browser.node", it) }
}
tasks.register<Test>("verifyGatewayConfiguredEntry") {
    group = "verification"
    description = "Verify the normal configured LASVCPlugin entry on the exact separately packaged P provider"
    dependsOn(compileGatewayBrowserTests, tasks.named("verifySsoStarterDependency"))
    outputs.upToDateWhen { false }
    inputs.file("src/gatewayBrowserTest/resources/browser-native.properties")
    testClassesDirs = files(gatewayBrowserTestsOutput)
    classpath = files(gatewayBrowserTestsOutput, ssoRuntimeOutput, ssoAdaptersOutput, sourceSets.main.get().output,
        configurations.testRuntimeClasspath, ssoStarterProbe)
    systemProperty("laslog.native.pluginRoot", layout.projectDirectory.dir("../../../LASVCPlugin").asFile.absolutePath)
    systemProperty("laslog.configured.mode", providers.gradleProperty("laslogConfiguredEntryMode").orElse("all").get())
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.browser.node", it) }
}

tasks.register("verifySsoStarterDependency") {
    group = "verification"
    description = "Resolve a configured starter artifact/source build without enabling its runtime auto-configuration"
    dependsOn(compileSsoSdkProbe)
    doLast {
        val artifacts = ssoStarterProbe.resolvedConfiguration.resolvedArtifacts
        val starter = artifacts.singleOrNull { it.moduleVersion.id.group == "org.las" &&
            it.moduleVersion.id.name == "las-sso-spring-boot-starter" }
        check(starter != null && starter.file.isFile) { "Expected exactly one starter JAR" }
        if (!providers.gradleProperty("lasSsoSourceBuild").isPresent) {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(starter.file.readBytes()).joinToString("") { "%02x".format(it) }
            check(digest == "7f4caa2dfff814499bc628e0654371cfadda6df4474b0b8eb0af1e09409fbe32") {
                "Starter bytes do not match the reviewed development delivery"
            }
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
        logger.lifecycle("Verified starter {} on the isolated dependency probe", starter.moduleVersion.id)
    }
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
    lockFile = file(if (bffRuntime) "gradle-bff.lockfile" else "gradle.lockfile")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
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
