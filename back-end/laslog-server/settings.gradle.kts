rootProject.name = "laslog-server"
include("laslog-core", "laslog-application", "laslog-host-tool", "integration-tests")

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        providers.gradleProperty("lasSsoArtifactRepository").orNull?.let { repository ->
            maven {
                name = "lasSsoArtifacts"
                url = uri(repository)
                content { includeModule("org.las", "las-sso-spring-boot-starter") }
                if (providers.gradleProperty("lasSsoPomOnly").map(String::toBoolean).getOrElse(false)) {
                    metadataSources {
                        mavenPom()
                        ignoreGradleMetadataRedirection()
                    }
                }
            }
        }
        mavenCentral()
    }
}
