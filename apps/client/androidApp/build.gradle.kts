plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

abstract class PrepareBrandAssets @javax.inject.Inject constructor(
    private val files: FileSystemOperations,
) : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val assets: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun prepare() {
        files.sync {
            from(assets) {
                include("brand/nahhasio.png", "fonts/IBMPlexSansArabic-*.ttf", "fonts/OFL.txt")
            }
            into(output)
        }
    }
}

android {
    namespace = "io.nahhasio.client.android"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.nahhasio.client"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = providers.gradleProperty("nahhasioVersion").get()
    }
}

val brandAssets = tasks.register<PrepareBrandAssets>("prepareBrandAssets") {
    assets.set(rootProject.layout.projectDirectory.dir("../../assets"))
    output.set(layout.buildDirectory.dir("generated/brand-assets"))
}
androidComponents.onVariants {
    it.sources.assets?.addGeneratedSourceDirectory(brandAssets, PrepareBrandAssets::output)
}

dependencies {
    implementation(project(":"))
    implementation(libs.activity.compose)
}
