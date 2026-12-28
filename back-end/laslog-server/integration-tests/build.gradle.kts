// Test-only Java source sets. :test remains the single shared runner for the default suite.
plugins { `java-base` }

val suites = extensions.getByType<SourceSetContainer>()
val foundation = suites.getByName("test")
dependencies {
    "testImplementation"(project(":laslog-application"))
    "testImplementation"(testFixtures(project(":laslog-core")))
    "testImplementation"(libs.spring.boot.webmvc.test)
    "testImplementation"(libs.spring.security.test)
}

// The two optional browser suites reuse the same compiled app, pinned SDK and fixture.
val app = evaluationDependsOn(":laslog-application")
val appSources = app.extensions.getByType<SourceSetContainer>()
val browser = appSources.getByName("browser")
val browserSupport = appSources.getByName("browserSupport")
fun suite(name: String, browserFixture: Boolean = false): SourceSet = suites.create(name) {
    compileClasspath += foundation.compileClasspath
    runtimeClasspath += configurations.getByName(foundation.runtimeClasspathConfigurationName)
    if (browserFixture) {
        compileClasspath += browser.runtimeClasspath + browserSupport.output
        runtimeClasspath += browser.runtimeClasspath + browserSupport.output
    }
}

val gatewayNativeTest = suites.create("gatewayNativeTest") {
    compileClasspath += foundation.output + foundation.compileClasspath
    runtimeClasspath += foundation.runtimeClasspath
}
tasks.register<Test>("verifyGatewayNativeFlow") {
    group = "verification"
    description = "Exercise real gateway login HTTP/PG with the opt-in exact native proxy and main plugin client"
    testClassesDirs = gatewayNativeTest.output.classesDirs
    classpath = gatewayNativeTest.runtimeClasspath
    doFirst { systemProperty("laslog.native.pluginRoot", providers.gradleProperty("laslogNativePluginRoot").get()) }
    providers.gradleProperty("laslogNativeJavaHome").orNull?.let { systemProperty("laslog.native.javaHome", it) }
    providers.gradleProperty("laslogNativeMode").orNull?.let { systemProperty("laslog.native.mode", it) }
}

fun verify(name: String, tests: SourceSet, purpose: String, configure: Test.() -> Unit = {}) =
    tasks.register<Test>(name) {
        group = "verification"
        description = purpose
        dependsOn(":laslog-application:verifySsoStarterDependency")
        inputs.property("ssoMetadataMode", providers.gradleProperty("lasSsoPomOnly").orElse("false"))
        testClassesDirs = tests.output.classesDirs
        classpath = tests.runtimeClasspath
        configure.invoke(this)
    }

val distribution = suite("distributionTest")
verify("verifyApplicationStartup", distribution, "Exercise the packaged application and bootRun with PostgreSQL") {
    dependsOn(":verifyApplicationDistribution")
    inputs.file("src/gatewayBrowserTest/resources/browser-native.properties")
    outputs.upToDateWhen { false }
    systemProperty("laslog.distribution.jar", rootProject.layout.buildDirectory.file("libs/${rootProject.name}-${rootProject.version}.jar").get().asFile.absolutePath)
    systemProperty("laslog.distribution.repository", providers.gradleProperty("lasSsoArtifactRepository").orElse("").get())
    val fixtureClasspath = browser.runtimeClasspath + distribution.runtimeClasspath
    inputs.files(fixtureClasspath).withNormalizer(ClasspathNormalizer::class.java)
    doFirst { systemProperty("laslog.distribution.fixture-classpath", fixtureClasspath.asPath) }
}
tasks.named("check") { dependsOn(":test", "verifyApplicationStartup") }

// Explicit acceptance tasks never join the standard build; a missing provider is not a pass.
verify("verifyHumanBrowserFlow", suite("humanBrowserTest", browserFixture = true), "Verify generated browser flows against the BFF and PostgreSQL (default: COMMUNITY)") {
    val mode = providers.gradleProperty("laslogHumanBrowserMode").orElse("COMMUNITY").get()
    val sourceRoot = rootProject.file("../..")
    outputs.upToDateWhen { false }
    systemProperty("laslog.human.mode", mode)
    systemProperty("laslog.human.projectRoot", sourceRoot.absolutePath)
    providers.gradleProperty("laslogBrowserNode").orNull?.let { systemProperty("laslog.human.node", it) }
    doFirst {
        val worker = if (mode == "COMMUNITY") "community-worker.mjs" else "worker.mjs"
        check(sourceRoot.resolve("tools/human-browser/$worker").isFile) {
            "Human browser mode '$mode' requires tools/human-browser/$worker; this mode will not be substituted."
        }
    }
}
val gateway = suite("gatewayBrowserTest", browserFixture = true)
fun gatewayCheck(name: String, purpose: String, configure: Test.() -> Unit) = verify(name, gateway, purpose) {
    outputs.upToDateWhen { false }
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
