rootProject.name = "laslog-server"

// Opt-in development dependency, never an implicit dependency on the sibling working tree.
val ssoSourceBuild = providers.gradleProperty("lasSsoSourceBuild").orNull
if (ssoSourceBuild != null) {
    val source = file(ssoSourceBuild)
    require(source.resolve("settings.gradle.kts").isFile &&
        source.resolve("las-sso-spring-boot-starter/build.gradle.kts").isFile) {
        "lasSsoSourceBuild must point to the LAS SSO server build containing the starter library"
    }
    includeBuild(source) {
        dependencySubstitution {
            substitute(module("org.las:las-sso-spring-boot-starter"))
                .using(project(":las-sso-spring-boot-starter"))
        }
    }
}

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
