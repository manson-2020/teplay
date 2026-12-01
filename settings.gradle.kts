pluginManagement {
    repositories {
        // Fixed domestic mirror for this project. Official repositories remain
        // as fallbacks so a missing artifact in the mirror does not break the build.
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Optional offline cache for this workstation; clean clones use the mirror below.
        val localMaven = file(".local/maven")
        if (localMaven.isDirectory) maven { url = uri(localMaven) }
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
        google()
        mavenCentral()
    }
}

rootProject.name = "teplay"





include(":app")
include(":host")
include(":engine")
include(":design")
