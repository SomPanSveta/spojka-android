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
    }
}

rootProject.name = "spojka-android"

include(":app")
include(":core:model")
include(":core:database")
include(":core:network")
include(":core:routing")
include(":core:ui")
include(":data:gtfs")
include(":data:realtime")
include(":feature:search")
include(":feature:departures")
include(":feature:map")
include(":feature:regions")
include(":feature:widget")
