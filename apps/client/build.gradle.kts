import groovy.json.JsonOutput
import groovy.json.JsonSlurper

plugins {
    kotlin("multiplatform") version "2.4.21"
    kotlin("plugin.compose") version "2.4.21"
    kotlin("plugin.serialization") version "2.4.21"
    id("org.jetbrains.compose") version "1.12.2"
    id("org.openapi.generator") version "7.22.0"
}

val ktorVersion = "3.6.2"
val generatedContract = layout.buildDirectory.dir("generated/nahhasio-contract")
val openApi = layout.projectDirectory.file("../../packages/api-contract/openapi.json")
val serverProbeContract = layout.buildDirectory.file("contracts/server-probe.json")

// Keep strict generator validation for this slice. Other parts of the server's 3.0
// document still use JSON Schema keywords that the generator only accepts in 3.1.
val prepareServerProbeContract by tasks.registering {
    inputs.file(openApi)
    outputs.file(serverProbeContract)
    doLast {
        val source = JsonSlurper().parse(openApi.asFile) as Map<*, *>
        val paths = source["paths"] as Map<*, *>
        val components = source["components"] as Map<*, *>
        val schemas = components["schemas"] as Map<*, *>
        val probePath = "/api/v1/server/info"
        val contract = mapOf(
            "openapi" to checkNotNull(source["openapi"]),
            "info" to checkNotNull(source["info"]),
            "paths" to mapOf(probePath to checkNotNull(paths[probePath])),
            "components" to mapOf("schemas" to mapOf("ServerInfo" to checkNotNull(schemas["ServerInfo"]))),
        )
        val output = serverProbeContract.get().asFile
        output.parentFile.mkdirs()
        output.writeText(JsonOutput.toJson(contract))
    }
}

openApiGenerate {
    generatorName.set("kotlin")
    library.set("multiplatform")
    inputSpec.set(serverProbeContract)
    outputDir.set(generatedContract.get().asFile.path)
    packageName.set("io.nahhasio.client.api")
    modelPackage.set("io.nahhasio.client.api.model")
    configOptions.set(mapOf("dateLibrary" to "string"))
    globalProperties.set(mapOf(
        "models" to "",
        "modelDocs" to "false",
        "modelTests" to "false",
    ))
}
tasks.named("openApiGenerate") { dependsOn(prepareServerProbeContract) }

kotlin {
    jvmToolchain(21)
    jvm("desktop")
    sourceSets {
        commonMain {
            kotlin.srcDir(tasks.named("openApiGenerate").map {
                generatedContract.get().dir("src/commonMain/kotlin")
            })
            dependencies {
                implementation("org.jetbrains.compose.foundation:foundation:1.12.2")
                implementation("org.jetbrains.compose.material3:material3:1.9.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
                implementation("io.ktor:ktor-client-core:$ktorVersion")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0")
            }
        }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation("io.ktor:ktor-client-java:$ktorVersion")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation("io.ktor:ktor-client-mock:$ktorVersion")
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "io.nahhasio.client.MainKt"
        javaHome = System.getenv("JAVA_HOME")
    }
}
