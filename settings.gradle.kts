pluginManagement {
    repositories {
        google()
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
    }
}

rootProject.name = "NovaOS"

include(":app")
include(":launcher-core")
include(":launcher-ui")
include(":app-manager")
include(":virtual-memory-manager")
include(":virtual-gpu-manager")
include(":virtual-storage-manager")
include(":cpu-resource-manager")
include(":performance-monitor")
include(":settings-module")
