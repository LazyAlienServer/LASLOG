plugins {
    java
    id("io.spring.dependency-management") version "1.1.7"
}

group = "org.las.log.probe"
version = "0.1.0"

java { toolchain.languageVersion = JavaLanguageVersion.of(21) }

dependencyManagement {
    imports {
        mavenBom("org.springframework.boot:spring-boot-dependencies:4.1.1")
        mavenBom("tools.jackson:jackson-bom:3.1.7")
    }
}

val codegen = sourceSets.create("codegen")
val generated = layout.buildDirectory.dir("generated/jooq")
sourceSets.test {
    java.srcDir(generated)
    resources.srcDir("src/shared/resources")
}

dependencies {
    testImplementation("org.springframework.boot:spring-boot-starter-jdbc")
    testImplementation("org.springframework.boot:spring-boot-starter-jooq")
    testImplementation("org.mybatis.spring.boot:mybatis-spring-boot-starter:4.1.0")
    testImplementation("org.springframework.boot:spring-boot-starter-flyway")
    testImplementation("org.flywaydb:flyway-database-postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testRuntimeOnly("org.postgresql:postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    add(codegen.implementationConfigurationName, "org.jooq:jooq-codegen:3.21.7")
    add(codegen.implementationConfigurationName, "org.flywaydb:flyway-core:12.4.0")
    add(codegen.implementationConfigurationName, "org.flywaydb:flyway-database-postgresql:12.4.0")
    add(codegen.implementationConfigurationName, "org.postgresql:postgresql:42.7.13")
    add(codegen.implementationConfigurationName, "org.testcontainers:testcontainers-postgresql:2.0.5")
    add(codegen.runtimeOnlyConfigurationName, "org.slf4j:slf4j-simple:2.0.18")
}

dependencyLocking { lockAllConfigurations() }

val generateProbeSchema = tasks.register<JavaExec>("generateProbeSchema") {
    dependsOn(tasks.named(codegen.classesTaskName))
    classpath = codegen.runtimeClasspath
    mainClass = "org.las.log.probe.GenerateProbeSchema"
    args(file("src/shared/resources/db/probe").absolutePath, generated.get().asFile.absolutePath)
    inputs.dir("src/shared/resources/db/probe")
    inputs.property("jooqVersion", "3.21.7")
    outputs.dir(generated)
}

tasks.named("compileTestJava") { dependsOn(generateProbeSchema) }
tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
}
tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    systemProperty("probe.compileClasspath", sourceSets.test.get().runtimeClasspath.asPath)
    doLast {
        val parser = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val skipped = reports.junitXml.outputLocation.get().asFile.walkTopDown()
            .filter { it.name.startsWith("TEST-") && it.extension == "xml" }
            .sumOf { parser.newDocumentBuilder().parse(it).documentElement.getAttribute("skipped").toInt() }
        check(skipped == 0) { "Persistence candidate acceptance requires zero skipped tests" }
    }
}

tasks.register("verifyOssDependencies") {
    group = "verification"
    doLast {
        for (configuration in listOf(configurations.testRuntimeClasspath.get(),
                configurations.getByName(codegen.runtimeClasspathConfigurationName))) {
            val components = configuration.incoming.resolutionResult.allComponents.mapNotNull {
                it.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier
            }
            check(components.none { it.group.startsWith("org.jooq.pro") || it.group.startsWith("org.jooq.trial") })
            val jooq = components.filter { it.group == "org.jooq" }
            check(jooq.isNotEmpty() && jooq.all { it.version == "3.21.7" })
            check(jooq.all { it.module in setOf("jooq", "jooq-meta", "jooq-codegen") })
            logger.lifecycle("OSS-only jOOQ components in {}: {}", configuration.name, jooq)
        }
    }
}

tasks.named("check") { dependsOn("verifyOssDependencies") }
