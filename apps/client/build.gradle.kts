plugins {
    kotlin("multiplatform") version "2.4.21"
    kotlin("plugin.compose") version "2.4.21"
    kotlin("plugin.serialization") version "2.4.21"
    id("org.jetbrains.compose") version "1.12.2"
    id("org.openapi.generator") version "7.22.0"
    id("com.android.kotlin.multiplatform.library") apply false
}

val androidEnabled = findProject(":androidApp") != null
if (androidEnabled) apply(plugin = "com.android.kotlin.multiplatform.library")

val ktorVersion = "3.6.2"
val generatedContract = layout.buildDirectory.dir("generated/nahhasio-contract")
val openApi = layout.projectDirectory.file("../../packages/api-contract/openapi.json")
openApiGenerate {
    generatorName.set("kotlin")
    library.set("multiplatform")
    inputSpec.set(openApi)
    outputDir.set(generatedContract.get().asFile.path)
    packageName.set("io.nahhasio.client.api")
    modelPackage.set("io.nahhasio.client.api.model")
    configOptions.set(mapOf("dateLibrary" to "string"))
    inlineSchemaNameMappings.set(mapOf(
        "ServerInfo_capabilities" to "ServerInfoCapabilities",
        "CatalogEntry_watchProgress" to "CatalogEntryWatchProgress",
        "CatalogPage_groups_inner" to "CatalogPageGroup",
        "FacetOption_roles_inner" to "FacetOptionRolesInner",
        "ReleasesPage_days_inner" to "ReleaseDay",
    ))
    globalProperties.set(mapOf(
        "models" to listOf(
            "ServerInfo", "ServerInfoCapabilities", "EmailLogin", "LoginResponse", "User",
            "CatalogPage", "CatalogPageGroup", "CatalogEntry", "CatalogEntryWatchProgress", "CatalogCriteria",
            "FacetCatalog", "FacetGroup", "FacetOption", "FacetOptionRolesInner", "CatalogFilters", "CatalogPlanet",
            "ReleasesPage", "ReleaseEntry", "ReleaseDay",
            "WorkSummary", "WorkDetail", "UpcomingInstallment", "Installment", "Episode", "Artwork",
            "Alias", "ArtworkAssignment", "AwardCategory", "AwardCeremony", "AwardOrganization", "AwardRecognition",
            "Classification", "ClassificationOverrides", "Contribution", "EntityAlias", "EntityContributionRole",
            "ExternalIds", "ExternalReference", "MediaFile", "MediaTrack", "Planet", "Relation", "ScoreSummary",
            "Scores", "Trailer", "Vocabulary", "WatchedRequest", "WorkViewerState",
            "WatchSummary", "ViewerUnitState", "InstallmentViewerState",
            "TorrentSourceChoice", "TorrentSources", "TorrentSourceSelection", "TorrentPlaybackLease",
            "HomeFeed", "HomeViewingItem", "EpisodesPage", "RecommendationPage", "WorkMatch", "RecommendationReason", "FamilyActivity",
        ).joinToString(","),
        "modelDocs" to "false",
        "modelTests" to "false",
    ))
}


kotlin {
    jvmToolchain(21)
    jvm("desktop")
    if (androidEnabled) {
        extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget>("android") {
            namespace = "io.nahhasio.client.shared"
            compileSdk = 36
            minSdk = 26
            androidResources.enable = true
        }
    }
    sourceSets {
        commonMain {
            kotlin.srcDir(tasks.named("openApiGenerate").map {
                generatedContract.get().dir("src/commonMain/kotlin")
            })
            dependencies {
                implementation("org.jetbrains.compose.foundation:foundation:1.12.2")
                implementation("org.jetbrains.compose.material3:material3:1.9.0")
                implementation("dev.chrisbanes.haze:haze:2.2.0")
                implementation("dev.chrisbanes.haze:haze-glass:2.2.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
                implementation("io.ktor:ktor-client-core:$ktorVersion")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0")
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
            }
        }
        val jvmHostMain = create("jvmHostMain") { dependsOn(commonMain.get()) }
        getByName("desktopMain") {
            dependsOn(jvmHostMain)
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation("io.ktor:ktor-client-java:$ktorVersion")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
            }
        }
        if (androidEnabled) {
            getByName("androidMain") {
                dependsOn(jvmHostMain)
                dependencies {
                    implementation("io.ktor:ktor-client-android:$ktorVersion")
                    implementation("androidx.activity:activity-compose:1.12.2")
                }
            }
        }
        getByName("desktopTest") {
            dependencies {
                implementation(kotlin("test"))
                implementation("io.ktor:ktor-client-mock:$ktorVersion")
            }
        }
    }
}

tasks.named<Copy>("desktopProcessResources") {
    from("../linux/ui/src/assets") {
        include("brand/nahhasio.png", "fonts/IBMPlexSansArabic-*.ttf", "fonts/OFL.txt")
    }
}

compose.desktop {
    application {
        mainClass = "io.nahhasio.client.Nahhasio"
        javaHome = System.getenv("JAVA_HOME")
    }
}

// Niri's non-reparenting XWayland bridge needs OpenJDK to accept window-manager resize events.
// Set this only on the launched desktop JVM, not on Gradle or the user's session.
val niriDesktop = providers.environmentVariable("XDG_CURRENT_DESKTOP").map {
    it.split(':').any { name -> name.equals("niri", ignoreCase = true) }
}
val reviewRuntime = providers.environmentVariable("NAHHASIO_COMPOSE_REVIEW_RUNTIME")
val desktopArchive = tasks.named<Jar>("desktopJar").flatMap { it.archiveFile }
val buildRoot = layout.buildDirectory
tasks.withType<JavaExec>().configureEach {
    if (name != "run") return@configureEach
    if (niriDesktop.orNull == true && "_JAVA_AWT_WM_NONREPARENTING" !in environment) {
        environment("_JAVA_AWT_WM_NONREPARENTING", "1")
    }
    if (reviewRuntime.isPresent) {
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
