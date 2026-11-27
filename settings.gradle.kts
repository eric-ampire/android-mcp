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
        // Same AndroidX snapshot build as Google's AppFunctions Testing Agent
        // (github.com/android/appfunctions/agent). Only the :agent module uses it.
        maven {
            url = uri("https://androidx.dev/snapshots/builds/16877260/artifacts/repository")
            content { includeGroup("androidx.appfunctions") }
        }
    }
}

rootProject.name = "AndroidMcpDemo"
include(":garage")
include(":agent")
