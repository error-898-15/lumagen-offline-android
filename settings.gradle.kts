pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        // Official Google-hosted mirror of Maven Central (fallback if Central is unreachable/flaky)
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    }
}

rootProject.name = "LumaGenOffline"
include(":app")
