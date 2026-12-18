pluginManagement {
    repositories {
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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        if (providers.gradleProperty("privaOfflineOcr").orNull == "true") {
            exclusiveContent {
                forRepository { maven { url = uri("https://jitpack.io") } }
                filter { includeGroup("cz.adaptech.tesseract4android") }
            }
        }
    }
}

rootProject.name = "privagpt"
include(":app")
