pluginManagement {
    repositories {
        google()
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

rootProject.name = "FujiRecipeManager"

include(
    ":app",
    ":local-storage",
    ":recipe-library",
    ":recipe-editor",
    ":recipe-preview",
    ":camera-connection",
    ":camera-protocol",
    ":recipe-transfer",
    ":github-sync",
    ":app-updater"
)
