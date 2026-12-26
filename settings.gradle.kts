pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    // مرآة جوجل لـMaven Central: بتخفف 429 (Too Many Requests) اللي بيوقف
    // البناء كله لما نبني كتير. لو الحاجة مش موجودة فيها، Gradle بيكمّل
    // على mavenCentral() عادي.
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
  }
}

rootProject.name = "رفيق الطالب"

include(":app")
