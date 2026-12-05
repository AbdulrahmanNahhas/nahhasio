pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "nahhasio-client"
if (providers.gradleProperty("nahhasio.android").orNull == "true") include(":androidApp")
