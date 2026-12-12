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

sourceSets.named("testFixtures") {
    java.srcDirs(rootProject.file("src/testSupport/java"), rootProject.file("src/testSupport/tls/java"))
}

tasks.jar {
    archiveBaseName.set(rootProject.name)
    archiveClassifier.set("core")
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}
