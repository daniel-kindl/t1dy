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

rootProject.name = "t1dy-prototypes"

include(":hello-phone", ":hello-wear", ":background:core", ":background:app")
include(":update:core", ":update:tools", ":update:data", ":update:app", ":update:wear")
