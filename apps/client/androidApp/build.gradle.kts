plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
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
    compileSdk = 36
    defaultConfig {
        applicationId = "io.nahhasio.client"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.5.0-dev"
    }
}

val brandAssets = tasks.register<PrepareBrandAssets>("prepareBrandAssets") {
    assets.set(rootProject.layout.projectDirectory.dir("../linux/ui/src/assets"))
    output.set(layout.buildDirectory.dir("generated/brand-assets"))
}
androidComponents.onVariants {
    it.sources.assets?.addGeneratedSourceDirectory(brandAssets, PrepareBrandAssets::output)
}

dependencies {
    implementation(project(":"))
    implementation("androidx.activity:activity-compose:1.12.2")
}
