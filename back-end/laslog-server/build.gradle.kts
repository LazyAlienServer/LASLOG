import io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.jar.JarFile

plugins {
    `java-base`
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
    alias(libs.plugins.spotless)
}

val catalog = libs
allprojects {
    group = "org.las.log"
    version = "0.2.0-rc.2"
    if (this != rootProject && name != "integration-tests") apply(plugin = "java")
    else apply(plugin = "java-base")
    if (this != rootProject) apply(plugin = "io.spring.dependency-management")
    configure<JavaPluginExtension> { toolchain.languageVersion = JavaLanguageVersion.of(21) }
    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release = 21
        // Spring MVC resolves implicit request and path variable names from this metadata.
        options.compilerArgs.add("-parameters")
    }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        workingDir(rootProject.projectDir)
        if (project == rootProject || name != "test") {
            reports.junitXml.outputLocation.set(rootProject.layout.buildDirectory.dir("test-results/$name"))
        }
    }
    if (this == rootProject) return@allprojects
    if (name == "integration-tests") extensions.getByType<SourceSetContainer>().create("test")
    configure<DependencyManagementExtension> {
        imports {
            mavenBom("org.springframework.boot:spring-boot-dependencies:${catalog.versions.spring.boot.get()}") {
                bomProperty("tomcat.version", catalog.versions.tomcat.get())
            }
            mavenBom("org.springframework.security:spring-security-bom:${catalog.versions.spring.security.get()}")
            mavenBom("tools.jackson:jackson-bom:${catalog.versions.jackson.get()}")
        }
        dependencies {
            // MyBatis shades OGNL, so a separate OGNL dependency cannot patch its bundled copy.
            dependency("org.mybatis:mybatis:${catalog.versions.mybatis.engine.get()}")
        }
    }
    dependencyLocking { lockAllConfigurations() }
    dependencies {
        "testImplementation"(catalog.spring.boot.starter.test)
        "testImplementation"(catalog.spring.boot.testcontainers)
        "testImplementation"(catalog.testcontainers.junit.jupiter)
        "testImplementation"(catalog.testcontainers.postgresql)
        "testRuntimeOnly"(catalog.junit.platform.launcher)
    }
}

// One formatter accepts paths relative to the server root, also across module boundaries.
spotless {
    isEnforceCheck = false
    providers.gradleProperty("laslogFormatBase").orNull?.let { ratchetFrom(it) }
    java {
        val sources = fileTree(projectDir) {
            include("integration-tests/src/*/java/**/*.java", "laslog-*/src/*/java/**/*.java")
            exclude("**/build/**", "**/.gradle/**")
        }
        val paths = providers.gradleProperty("laslogFormatFiles").orNull
        if (paths == null) target(sources) else {
            val selected = paths.split(',').map { file(it.trim()) }
            require(selected.all { it in sources }) { "Select Java sources under a production or test source set" }
            target(files(selected))
        }
        googleJavaFormat(libs.versions.google.java.format.get()).aosp().reflowLongStrings(false)
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
}

val releaseDir = layout.buildDirectory.dir("libs")
val coreJar = releaseDir.map { it.file("${rootProject.name}-${rootProject.version}-core.jar") }
val applicationJar = releaseDir.map { it.file("${rootProject.name}-${rootProject.version}.jar") }
val hostJar = releaseDir.map { it.file("${rootProject.name}-${rootProject.version}-host-tool.jar") }

fun InputStream.sha256(): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(this, digest).use { it.transferTo(OutputStream.nullOutputStream()) }
    return digest.digest()
}

fun verifyProductionEntries(jar: JarFile) {
    val fixtures = setOf("PeopleFixtures", "LoopbackTls", "IndependentBrowserFixture", "IndependentSdkFixture",
        "SsoSdkCompilationProbe", "ClockSmokeApplication", "LinuxHostProbe",
        "TokenSnapshotFixtures", "SsoQueryFixtures")
    jar.entries().asSequence().filter { it.name.endsWith(".class") }.forEach {
        val type = it.name.substringAfterLast('/').substringBefore('$').removeSuffix(".class")
        check(!type.endsWith("Test") && type !in fixtures && "/__fixture/" !in it.name && "/w08login/" !in it.name) {
            "Test/probe fixture leaked into ${jar.name}: ${it.name}"
        }
    }
}

// Check compile-only and transitive edges invisible in the JARs. Browser code inherits the adapter classpath.
val verifyModuleBoundaries = tasks.register("verifyModuleBoundaries") {
    group = "verification"
    description = "Keep production classpaths independent of integration tests and sibling entry points"
    doLast {
        val webGroups = setOf("org.springframework.security", "org.apache.tomcat.embed", "jakarta.servlet", "org.flywaydb")
        for (module in listOf(":laslog-core", ":laslog-host-tool", ":laslog-application")) {
            val application = module == ":laslog-application"
            val scopes = mutableListOf("compileClasspath", "runtimeClasspath")
            if (application) scopes.addAll(listOf("adaptersCompileClasspath", "adaptersRuntimeClasspath",
                "browserCompileClasspath", "browserRuntimeClasspath"))
            for (scope in scopes) {
                val graph = rootProject.project(module).configurations.getByName(scope).incoming.resolutionResult
                for (component in graph.allComponents) {
                    val allowed = when (val id = component.id) {
                        is ProjectComponentIdentifier -> id.projectPath == module || id.projectPath == ":laslog-core"
                        is ModuleComponentIdentifier -> when {
                            id.group == "org.las" && id.module == "las-sso-spring-boot-starter" -> scope.startsWith("adapters")
                            id.group in webGroups || id.module.startsWith("spring-web") ||
                                id.module.startsWith("spring-boot-web") || id.module.startsWith("spring-boot-starter-web") -> application
                            else -> true
                        }
                        else -> true
                    }
                    check(allowed) { "Forbidden dependency on $module:$scope: ${component.id.displayName}" }
                }
            }
        }
    }
}

tasks.register("verifyApplicationDistribution") {
    group = "verification"
    description = "Check the executable boundaries and the embedded core against the released core JAR"
    dependsOn(":laslog-application:bootJar", ":laslog-host-tool:hostToolJar")
    doLast {
        val core = coreJar.get().asFile
        val coreDigest = core.inputStream().sha256()
        JarFile(core).use { jar ->
            verifyProductionEntries(jar)
            check(jar.getEntry("org/las/log/gateway/activity/ActivityBrowserService.class") != null)
            check(jar.getEntry("org/las/log/gateway/GatewayEndpointManagement.class") != null)
            check(jar.entries().asSequence().none { it.name.endsWith("Controller.class") || it.name.startsWith("org/las/log/identity/bff/") })
        }
        for ((artifact, isApplication) in listOf(applicationJar.get().asFile to true, hostJar.get().asFile to false)) {
            JarFile(artifact).use { jar ->
                val embedded = requireNotNull(jar.getEntry("BOOT-INF/lib/${core.name}"))
                check(jar.getInputStream(embedded).sha256().contentEquals(coreDigest)) { "Core differs: ${artifact.name}" }
                val entries = jar.entries().asSequence().map { it.name }.toSet()
                for (resource in listOf("laslog-site.yml", "laslog-minecraft.yml")) {
                    check(("BOOT-INF/classes/$resource" in entries) == isApplication) {
                        "Unexpected presence or absence of $resource in ${artifact.name}"
                    }
                }
                if (!isApplication) {
                    val excluded = listOf("spring-web", "spring-security-", "spring-boot-web", "spring-boot-tomcat", "spring-boot-servlet", "tomcat-embed-", "jakarta.servlet", "laslog-application", "flyway-", "spring-boot-flyway")
                    check(entries.none { entry -> excluded.any { entry.startsWith("BOOT-INF/lib/$it") } }) { "Web runtime in host tool" }
                }
                check(("BOOT-INF/classes/org/las/log/identity/bff/BffRuntimeConfiguration.class" in entries) == isApplication) { "BFF packaging differs: ${artifact.name}" }
                check(entries.any { it.startsWith("BOOT-INF/lib/las-sso-spring-boot-starter-") } == isApplication) { "SDK packaging differs: ${artifact.name}" }
                check(entries.any { it.startsWith("BOOT-INF/lib/spring-security-oauth2-") } == isApplication) { "OAuth2 packaging differs: ${artifact.name}" }
                check(("BOOT-INF/classes/org/las/log/platform/recovery/host/PlatformHostApplication.class" in entries) == !isApplication) { "Host entrypoint packaging differs: ${artifact.name}" }
                verifyProductionEntries(jar)
                check(jar.manifest.mainAttributes.getValue("Start-Class") == if (isApplication) "org.las.log.LasLogApplication" else "org.las.log.platform.recovery.host.PlatformHostApplication") { "Wrong executable entrypoint: ${artifact.name}" }
            }
        }
    }
}

// Keep :test --tests and the original XML location. The root owns no source files.
fun testLayer(module: String, suite: String): SourceSet =
    evaluationDependsOn(module).extensions.getByType<SourceSetContainer>().getByName(suite)
// jdeps follows compiled signatures and call sites, including fully qualified and nested mapper types.
val domainClasses = files(
    testLayer(":laslog-core", "main").output.classesDirs,
    testLayer(":laslog-application", "main").output.classesDirs,
    testLayer(":laslog-application", "adapters").output.classesDirs,
    testLayer(":laslog-application", "browser").output.classesDirs,
    testLayer(":laslog-host-tool", "main").output.classesDirs
)
val domainJdk = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
data class DomainBoundaryReport(val directions: Set<String>, val violations: Set<String>)

fun inspectDomainBoundaries(jdeps: String): DomainBoundaryReport {
    // Retired implementation directions stay forbidden even if the manifest is edited.
    val retiredDirections = setOf(
        "api -> storage", "api -> work", "identity -> authorization", "poll -> announcement",
        "platform -> poll", "work -> announcement", "work -> poll",
        "announcement -> work", "platform -> work", "poll -> work", "work -> bulletin",
        "platform -> server", "project -> server", "work -> server"
    )
    val prefix = "org.las.log."
    val line = Regex("""^\s*org\.las\.log\.(\S+)\s+->\s+(\S+)""")
    val dependencies = jdeps.lineSequence().mapNotNull { row ->
        val (source, target) = line.find(row)?.destructured ?: return@mapNotNull null
        source.substringBefore('$') to target.substringBefore('$')
    }.toSet()
    val wiring = dependencies.filter { it.second == "org.springframework.context.annotation.Configuration" }
        .map { it.first }.toSet()
    val controllerTypes = dependencies.filter { it.second == "org.springframework.web.bind.annotation.RestController" ||
        it.second == "org.springframework.stereotype.Controller" }.map { it.first }.toSet()
    fun controllerType(name: String) = name.endsWith("Controller") || name in controllerTypes
    fun scopedEndOwner(name: String) = name.startsWith("gateway.human.scoped.")
    val actual = sortedSetOf<String>()
    val violations = sortedSetOf<String>()
    val forbidden = listOf("org.springframework.transaction.", "java.sql.", "javax.sql.",
        "org.apache.ibatis.", "org.mybatis.", "org.springframework.jdbc.")
    for ((source, qualified) in dependencies) {
        val controller = controllerType(source)
        if (controller && forbidden.any { qualified.startsWith(it) })
            violations += "Controller must use an application operation: $source -> $qualified"
        if (!qualified.startsWith(prefix) || (!controller && source in wiring)) continue
        val target = qualified.removePrefix(prefix)
        val from = source.substringBefore('.')
        val to = target.substringBefore('.')
        if (source != target && controllerType(target))
            violations += "Application code must not depend on a controller: $source -> $target"
        if (target.endsWith("Mapper") || ".infrastructure." in target) {
            if (controller)
                violations += "Use a query or command, not a persistence type: $source -> $target"
            if (from != to)
                violations += "Cross-domain persistence access: $source -> $target. Use the owner's contract."
            if (scopedEndOwner(source) != scopedEndOwner(target))
                violations += "Scoped END persistence crosses its owning package: $source -> $target. Use the owner's contract."
        } else if (from != to && to != "api" && to != "time") {
            val direction = "$from -> $to"
            if (from == "bulletin" || from == "storage" || direction in retiredDirections)
                violations += "Forbidden owner dependency: $source -> $target ($direction)"
            actual += direction
        }
    }
    return DomainBoundaryReport(actual, violations)
}

fun Exec.useDomainJdeps(classes: FileCollection, output: ByteArrayOutputStream) {
    inputs.files(classes).withPathSensitivity(PathSensitivity.RELATIVE)
    standardOutput = output
    doFirst {
        val executable = if (File.separatorChar == '\\') "jdeps.exe" else "jdeps"
        commandLine(domainJdk.get().metadata.installationPath.file("bin/$executable").asFile,
            "-verbose:class", "-filter:none", *classes.files.toTypedArray())
    }
}

val compileDomainBoundaryNegatives = tasks.register<JavaCompile>("compileDomainBoundaryNegatives") {
    javaCompiler.set(javaToolchains.compilerFor { languageVersion = JavaLanguageVersion.of(21) })
    source(fileTree("gradle/domain-boundary-negatives") { include("**/*.java") })
    classpath = domainClasses + project(":laslog-core").configurations.getByName("compileClasspath")
    destinationDirectory.set(layout.buildDirectory.dir("classes/domainBoundaryNegatives"))
}
val verifyDomainBoundaryNegatives = tasks.register<Exec>("verifyDomainBoundaryNegatives") {
    group = "verification"
    description = "Prove forbidden owner and persistence dependencies are rejected in compiled fixtures"
    val output = ByteArrayOutputStream()
    useDomainJdeps(files(compileDomainBoundaryNegatives.flatMap { it.destinationDirectory }), output)
    doLast {
        val report = inspectDomainBoundaries(output.toString(Charsets.UTF_8))
        check(report.violations == setOf(
            "Forbidden owner dependency: api.StorageImplementationLeak -> storage.ContentFileStore (api -> storage)",
            "Forbidden owner dependency: work.AnnouncementImplementationLeak -> announcement.AnnouncementService (work -> announcement)",
            "Forbidden owner dependency: work.AnnouncementImplementationLeak -> bulletin.BulletinQuery (work -> bulletin)",
            "Forbidden owner dependency: bulletin.BulletinOwnerLeak -> work.WorkService (bulletin -> work)",
            "Forbidden owner dependency: identity.IdentityAuthorizationLeak -> authorization.AuthorizationSubjects (identity -> authorization)",
            "Forbidden owner dependency: platform.ServerOwnerLeak -> server.ServerManagementService (platform -> server)",
            "Forbidden owner dependency: poll.AnnouncementImplementationLeak -> announcement.AnnouncementService (poll -> announcement)",
            "Forbidden owner dependency: poll.AnnouncementImplementationLeak -> work.WorkService (poll -> work)",
            "Forbidden owner dependency: project.ServerOwnerLeak -> server.ServerManagementService (project -> server)",
            "Forbidden owner dependency: storage.WorkOwnerLeak -> work.WorkService (storage -> work)",
            "Forbidden owner dependency: work.ServerOwnerLeak -> server.ServerManagementService (work -> server)",
            "Cross-domain persistence access: work.PollStorageLeak -> poll.PollMapper. Use the owner's contract."
        )) { "Unexpected domain fixture diagnostics: \n${report.violations.joinToString("\n")}" }
    }
}

val verifyDomainBoundaries = tasks.register<Exec>("verifyDomainBoundaries") {
    group = "verification"
    description = "Reject unreviewed domain edges, cross-owner persistence and controller transactions"
    dependsOn(verifyDomainBoundaryNegatives)
    val baseline = layout.projectDirectory.file("gradle/domain-boundaries.txt").asFile
    inputs.file(baseline)
    val output = ByteArrayOutputStream()
    useDomainJdeps(domainClasses, output)
    doLast {
        val report = inspectDomainBoundaries(output.toString(Charsets.UTF_8))
        check(report.violations.isEmpty()) { report.violations.joinToString("\n") }
        val actual = report.directions
        val expected = baseline.readLines().filterNot { it.isBlank() || it.startsWith("#") }.toSet()
        check(actual.isNotEmpty() && actual == expected) {
            "Domain boundaries changed. Review the owner contract and update only the changed directions.\n" +
                "Added: \n" + (actual - expected).joinToString("\n") +
                "\nObsolete: \n" + (expected - actual).sorted().joinToString("\n")
        }
        logger.lifecycle("Verified ${actual.size} domain directions; cross-domain persistence is forbidden")
    }
}

val coreUnit = testLayer(":laslog-core", "unitTest")
val integration = testLayer(":integration-tests", "test")
tasks.register<Test>("test") {
    group = "verification"
    description = "Run the core unit tests and foundation integration suite"
    testClassesDirs = integration.output.classesDirs + coreUnit.output.classesDirs
    classpath = integration.runtimeClasspath + coreUnit.output
}

tasks.named("assemble") { dependsOn(":laslog-application:bootJar", ":laslog-host-tool:hostToolJar") }
tasks.named("check") {
    dependsOn(verifyModuleBoundaries, verifyDomainBoundaries, ":test", ":laslog-application:verifySsoSessionAdapters", ":laslog-application:verifySsoBffRuntime",
        ":laslog-host-tool:verifyHostTool", "verifyApplicationDistribution", ":integration-tests:verifyApplicationStartup")
}

tasks.wrapper {
    gradleVersion = "9.6.1"
    distributionSha256Sum = "9c0f7faeeb306cb14e4279a3e084ca6b596894089a0638e68a07c945a32c9e14"
    networkTimeout = 60_000
}
