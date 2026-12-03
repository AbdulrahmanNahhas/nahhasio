pluginManagement {
    plugins {
        id("com.android.kotlin.multiplatform.library") version "9.2.0"
        id("com.android.application") version "9.2.0"
    }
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
