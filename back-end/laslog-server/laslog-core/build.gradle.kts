plugins {
    `java-library`
    `java-test-fixtures`
}

dependencies {
    api(libs.spring.boot.starter.jdbc)
    api(libs.mybatis.spring.boot.starter)
    api("org.springframework.boot:spring-boot-health")
    api("tools.jackson.core:jackson-databind")
    implementation(libs.commonmark)
    implementation(libs.imageio.webp)
    runtimeOnly(libs.postgresql)
}

val unitTest = sourceSets.create("unitTest") {
    compileClasspath += sourceSets.test.get().compileClasspath
    runtimeClasspath += sourceSets.test.get().runtimeClasspath
}
tasks.register<Test>("unitTest") {
    group = "verification"
    description = "Run core checks without a database, browser or SSO provider"
    testClassesDirs = unitTest.output.classesDirs
    classpath = unitTest.runtimeClasspath
}

tasks.jar {
    archiveBaseName.set(rootProject.name)
    archiveClassifier.set("core")
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}
