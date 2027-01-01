import org.gradle.kotlin.dsl.withGroovyBuilder

buildscript {
    if (providers.gradleProperty("nahhasio.android").orNull == "true") {
        repositories {
            google()
            mavenCentral()
        }
        dependencies {
            val catalog = project.extensions.getByType<VersionCatalogsExtension>().named("libs")
            val agpVersion = catalog.findVersion("agp").get().requiredVersion
            classpath("com.android.tools.build:gradle:$agpVersion")
        }
    }
}

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose)
    alias(libs.plugins.compose.hot.reload) apply false
    alias(libs.plugins.openapi)
}

val androidEnabled = findProject(":androidApp") != null
val componentLab = providers.gradleProperty("nahhasio.componentLab")
    .orElse(providers.environmentVariable("NAHHASIO_COMPONENT_LAB")).orNull == "true"
if (androidEnabled) apply(plugin = "com.android.kotlin.multiplatform.library")

if (providers.environmentVariable("NAHHASIO_COMPOSE_HOT").orNull == "1") {
    check(!androidEnabled) { "Nahhasio Hot Reload is desktop-only." }
    apply(plugin = "org.jetbrains.compose.hot-reload")
    // Hot Reload registers the MCP task during its deferred configuration.
    afterEvaluate {
        afterEvaluate {
            tasks.named("hotMcpServerDesktop") {
                // In 1.3.0 the task prepares a headless classpath even with
                // headless tools off. That preparation wipes live hot classes.
                @Suppress("UNCHECKED_CAST")
                val headlessArgFile = withGroovyBuilder { getProperty("headlessArgFile") } as Property<String>
                headlessArgFile.set(layout.buildDirectory.file("run/unused-headless.argfile").map { it.asFile.path })
                setDependsOn(emptyList<Any>())
            }
        }
    }
}

providers.environmentVariable("NAHHASIO_COMPOSE_BUILD_DIR").orNull?.let {
    layout.buildDirectory.set(file(it))
}
val clientVersion = providers.gradleProperty("nahhasioVersion")
val generateClientVersion = tasks.register("generateClientVersion") {
    inputs.property("version", clientVersion)
    val output = layout.buildDirectory.dir("generated/nahhasio-version")
    outputs.dir(output)
    doLast {
        val version = clientVersion.get()
        require(Regex("[0-9]+\\.[0-9]+\\.[0-9]+[0-9A-Za-z.+-]*").matches(version))
        val source = output.get().file("ClientVersion.kt").asFile
        source.parentFile.mkdirs()
        source.writeText("package io.nahhasio.client\ninternal const val clientBuildVersion = \"$version\"\n")
    }
}

val generatedContract = layout.buildDirectory.dir("generated/nahhasio-contract")
val openApi = layout.projectDirectory.file("../api/openapi.json")
openApiGenerate {
    generatorName.set("kotlin")
    library.set("multiplatform")
    inputSpec.set(openApi)
    outputDir.set(generatedContract.get().asFile.path)
    packageName.set("io.nahhasio.client.api")
    modelPackage.set("io.nahhasio.client.api.model")
    configOptions.set(mapOf("dateLibrary" to "string"))
    typeMappings.set(mapOf("AnyType" to "JsonElement"))
    importMappings.set(mapOf("JsonElement" to "kotlinx.serialization.json.JsonElement"))
    inlineSchemaNameMappings.set(mapOf(
        "ServerInfo_capabilities" to "ServerInfoCapabilities",
        "CatalogEntry_watchProgress" to "CatalogEntryWatchProgress",
        "CatalogPage_groups_inner" to "CatalogPageGroup",
        "FacetOption_roles_inner" to "FacetOptionRolesInner",
        "ReleasesPage_days_inner" to "ReleaseDay",
        "ProfileOverview_stats_inner" to "ProfileStat",
        "ProfileOverview_viewing" to "ProfileViewing",
    ))
    globalProperties.set(mapOf(
        "models" to listOf(
            "ServerInfo", "ServerInfoCapabilities", "EmailLogin", "LoginResponse", "RenewalRequest", "User",
            "DeviceRegistration", "DeviceRegistered",
            "CatalogPage", "CatalogPageGroup", "CatalogEntry", "CatalogEntryWatchProgress", "CatalogCriteria",
            "FacetCatalog", "FacetGroup", "FacetOption", "FacetOptionRolesInner", "CatalogFilters", "CatalogPlanet",
            "ReleasesPage", "ReleaseEntry", "ReleaseDay",
            "WorkSummary", "WorkDetail", "UpcomingInstallment", "Installment", "Episode", "Artwork",
            "Alias", "ArtworkAssignment", "AwardCategory", "AwardCeremony", "AwardOrganization", "AwardRecognition",
            "Classification", "ClassificationOverrides", "Contribution", "EntityAlias", "EntityContributionRole",
            "ExternalIds", "ExternalReference", "MediaFile", "MediaTrack", "Planet", "Relation", "ScoreSummary",
            "Scores", "Trailer", "TrailerEntry", "TrailersPage", "Vocabulary", "WatchedRequest", "WorkViewerState",
            "FavoriteRequest", "ProfileSection", "ProfileEntry", "ProfileEntries",
            "ActivityAuthor", "WorkActivityItem", "WorkActivityPage", "CommentMutation", "CommentChanged",
            "ProfileOverview", "ProfileStat", "ProfileViewing", "MediaJob",
            "PublicProfile", "ProfileUpdate", "PasswordUpdate", "AwardsPage", "AwardProgram", "AwardEntry",
            "WatchSummary", "ViewerUnitState", "InstallmentViewerState",
            "TorrentSourceChoice", "TorrentSources", "TorrentSourceSelection", "TorrentPlaybackLease",
            "HomeFeed", "HomeViewingItem", "EpisodesPage", "RecommendationPage", "WorkMatch", "RecommendationReason", "FamilyActivity",
        ).joinToString(","),
        "modelDocs" to "false",
        "modelTests" to "false",
    ))
}


configurations.matching {
    it.name in setOf("desktopCompileClasspath", "desktopRuntimeClasspath",
        "desktopTestCompileClasspath", "desktopTestRuntimeClasspath")
}.configureEach {
    resolutionStrategy.activateDependencyLocking()
}

kotlin {
    jvmToolchain(21)
    jvm("desktop")
    if (androidEnabled) {
        // The Android DSL is only on the buildscript classpath for opt-in builds.
        extensions.getByName("android").withGroovyBuilder {
            setProperty("namespace", "io.nahhasio.client.shared")
            setProperty("compileSdk", 37)
            setProperty("minSdk", 26)
            "androidResources" {
                setProperty("enable", true)
            }
        }
    }
    sourceSets {
        commonMain {
            kotlin.srcDir(generateClientVersion)
            kotlin.srcDir(tasks.named("openApiGenerate").map {
                generatedContract.get().dir("src/commonMain/kotlin")
            })
            dependencies {
                implementation(libs.compose.foundation)
                implementation(libs.compose.material3)
                implementation(libs.compose.unstyled.button)
                implementation(libs.compose.unstyled.separators)
                implementation(libs.compose.unstyled.dialog)
                implementation(libs.compose.unstyled.dropdown)
                implementation(libs.haze.core)
                implementation(libs.haze.glass)
                implementation(libs.lifecycle.viewmodel)
                implementation(libs.ktor.core)
                implementation(libs.kotlinx.serialization)
                implementation(libs.kotlinx.datetime)
            }
        }
        val jvmHostMain = create("jvmHostMain") { dependsOn(commonMain.get()) }
        getByName("desktopMain") {
            dependsOn(jvmHostMain)
            if (componentLab) kotlin.srcDir("src/componentLab/kotlin")
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.ktor.java)
                implementation(libs.kotlinx.swing)
            }
        }
        if (androidEnabled) {
            getByName("androidMain") {
                dependsOn(jvmHostMain)
                dependencies {
                    implementation(libs.ktor.android)
                    implementation(libs.activity.compose)
                }
            }
        }
        getByName("desktopTest") {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.ktor.mock)
            }
        }
    }
}

tasks.named<Copy>("desktopProcessResources") {
    from("../../../assets") {
        include("brand/nahhasio.png", "fonts/IBMPlexSansArabic-*.ttf", "fonts/OFL.txt")
    }
}

compose.desktop {
    application {
        mainClass = if (componentLab) "io.nahhasio.client.ui.ComponentLabKt" else "io.nahhasio.client.Nahhasio"
        jvmArgs("--enable-native-access=ALL-UNNAMED")
        javaHome = System.getenv("JAVA_HOME")
    }
}

// Non-reparenting XWayland bridges need OpenJDK to accept window-manager resize events.
// Set this only on the launched desktop JVM, not on Gradle or the user's session.
val nonReparentingDesktop = providers.environmentVariable("XDG_CURRENT_DESKTOP").map {
    it.split(':').any { name ->
        name.equals("niri", ignoreCase = true) || name.equals("umbriel", ignoreCase = true)
    }
}
val niriSocket = providers.environmentVariable("NIRI_SOCKET")
val umbrielSocket = providers.environmentVariable("UMBRIEL_SOCKET")
val reviewRuntime = providers.environmentVariable("NAHHASIO_COMPOSE_REVIEW_RUNTIME")
val desktopArchive = tasks.named<Jar>("desktopJar").flatMap { it.archiveFile }
val buildRoot = layout.buildDirectory
tasks.register<Sync>("stageFlatpakClasspath") {
    val runtime = configurations.named("desktopRuntimeClasspath")
    val order by lazy { runtime.get().files.withIndex().associate { it.value to it.index + 1 } }
    from(desktopArchive) { rename { "0000-$it" } }
    from(runtime) {
        eachFile { name = "%04d-%s".format(order.getValue(file), name) }
    }
    into(buildRoot.dir("flatpak-classpath"))
    duplicatesStrategy = DuplicatesStrategy.FAIL
}
tasks.withType<JavaExec>().configureEach {
    // Hot reload launches the same window and needs the same XWayland setting as `run`.
    val launchesClient = name == "run" || this is org.jetbrains.compose.reload.gradle.AbstractComposeHotRun
    if (!launchesClient) return@configureEach
    if (this is org.jetbrains.compose.reload.gradle.AbstractComposeHotRun) {
        jvmArgs("--enable-native-access=ALL-UNNAMED") // Skiko and the libmpv adapter load JNI libraries.
    }
    val nonReparentingWindowManager = nonReparentingDesktop.orNull == true ||
        !niriSocket.orNull.isNullOrBlank() || !umbrielSocket.orNull.isNullOrBlank()
    if (nonReparentingWindowManager && "_JAVA_AWT_WM_NONREPARENTING" !in environment) {
        environment("_JAVA_AWT_WM_NONREPARENTING", "1")
    }
    if (name == "run" && reviewRuntime.isPresent) {
        dependsOn("desktopJar")
        val snapshot = file(reviewRuntime.get()).resolve("nahhasio-desktop.jar")
        doFirst {
            // Java can load classes long after startup. Do not serve them from outputs
            // that a subsequent desktop compilation or test may overwrite.
            desktopArchive.get().asFile.copyTo(snapshot, overwrite = true)
            val mutableRoot = buildRoot.get().asFile.toPath().toAbsolutePath().normalize()
            val dependencies = classpath.files.filter { !it.toPath().toAbsolutePath().normalize().startsWith(mutableRoot) }
            classpath = files(snapshot, dependencies)
        }
    }
}
