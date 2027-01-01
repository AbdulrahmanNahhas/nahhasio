pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

val androidEnabled = providers.gradleProperty("nahhasio.android").orNull == "true"

dependencyResolutionManagement {
    repositories {
        google {
            // The desktop dependency graph only needs AndroidX from Google Maven.
            if (!androidEnabled) content { includeGroupByRegex("androidx\\..*") }
        }
        mavenCentral()
    }
}

rootProject.name = "nahhasio-client"
if (androidEnabled) include(":androidApp")
