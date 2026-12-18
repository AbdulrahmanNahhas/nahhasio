package io.nahhasio.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.encodedPath
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ViewerApiTest {
    @Test
    fun serverDownloadActionsUseTheExactFileIdAndLinkToTheQueuedJob() = runBlocking {
        val library = fixtureLibrary()
        val fileId = "97100000-0000-4000-8000-000000000001"
        val otherId = "97100000-0000-4000-8000-000000000002"
        val jobId = "97100000-0000-4000-8000-000000000003"
        val revision = "2026-12-06 00:00:00+00"
        val pages = mutableListOf<Int>()
        val jobPages = mutableListOf<Int>()
        val actions = mutableListOf<String>()
        fun job(id: String) = """{"id":"$id","type":"media.file","status":"queued","progress":0,"result":null,
            "error":null,"createdAt":"2026-12-06T00:00:00Z","cancelRequested":false}"""
        fun file(id: String) = """{"id":"$id","workId":"${library.serverId}","workTitle":"Fixture",
            "installmentId":"$jobId","installmentTitle":"First season","episodeId":"$otherId","episodeTitle":"First episode",
            "episodeNumber":"1","relativePath":"same-name.mp4","byteSize":4294967296,"availability":"present",
            "isTrashed":false,"revision":"$revision","probeMetadata":{}}"""
        val client = HttpClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/server/info" -> respond("""{"product":"nahhasio","name":"Fixture","version":"0.2.0",
                    "apiVersion":1,"serverId":"${library.serverId}"}""")
                "/api/v1/auth/login" -> respond("""{"token":"fixture-token","expiresAt":"2099-01-01T00:00:00Z",
                    "user":{"id":"fixture","name":"Fixture","email":"fixture@example.test","role":"admin",
                    "accountId":"${library.serverId}","kind":"admin","avatarKey":"","bio":"","isAdmin":true,
                    "updatedAt":"2026-12-06T00:00:00Z"}}""")
                "/api/v1/admin/media" -> {
                    val page = checkNotNull(request.url.parameters["page"]).toInt()
                    pages += page
                    assertEquals("100", request.url.parameters["pageSize"])
                    val items = if (page == 1) List(100) { file(otherId) }.joinToString(",") else file(fileId)
                    respond("""{"items":[$items],"total":101,"page":$page,"pageSize":100}""")
                }
                "/api/v1/admin/media/jobs" -> {
                    val page = checkNotNull(request.url.parameters["page"]).toInt()
                    jobPages += page
                    assertEquals("24", request.url.parameters["pageSize"])
                    val items = if (page == 1) List(24) { job(otherId) } else listOf(job(jobId))
                    respond(items.joinToString(",", "[", "]"))
                }
                "/api/v1/admin/media/$fileId" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals("Bearer fixture-token", request.headers["Authorization"])
                    actions += (request.body as TextContent).text
                    respond("""{"id":"$jobId"}""")
                }
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }) { followRedirects = false }
        val api = ViewerApi(library, client)
        try {
            api.login("fixture@example.test", "fixture-password")
            val registration = api.serverMediaFiles(setOf(fileId)).files.getValue(fileId)
            assertEquals(listOf(1, 2), pages)
            assertEquals(4294967296L, registration.byteSize)
            for (action in ServerFileAction.entries) {
                val reviewed = registration.copy(isTrashed = action == ServerFileAction.Restore)
                assertEquals(jobId, api.queueServerFileAction(reviewed, action))
            }
            assertEquals(listOf("verify", "trash", "restore").map {
                """{"action":"$it","expectedRevision":"$revision"}"""
            }, actions)
            assertEquals(jobId, api.findServerMediaJob(jobId)?.id)
            assertEquals(listOf(1, 2), jobPages)
        } finally {
            api.close()
        }
    }

    @Test
    fun refusesToSendPasswordWhenTheLibraryIdentityChanges() = runBlocking {
        var checked = false
        val client = HttpClient(MockEngine { request ->
            assertEquals("/api/v1/server/info", request.url.encodedPath)
            assertNull(request.headers["Authorization"])
            checked = true
            respond("""{"product":"nahhasio","name":"Fixture","version":"0.2.0","apiVersion":1,
                "serverId":"00000000-0000-4000-8000-000000000002"}""")
        }) { followRedirects = false }
        val api = ViewerApi(fixtureLibrary(), client)
        try {
            val error = assertFailsWith<ViewerException> { api.login("fixture@example.test", "fixture-password") }
            assertEquals(ViewerError.Identity, error.reason)
            assertEquals(true, checked)
            assertEquals(ViewerError.Expired, assertFailsWith<ViewerException> { api.browse("", 1) }.reason)
        } finally {
            api.close()
        }
    }

    @Test
    fun rejectedCredentialsDoNotCreateASession() = runBlocking {
        var attempts = 0
        val library = fixtureLibrary()
        val client = HttpClient(MockEngine { request ->
            assertNull(request.headers["Authorization"])
            if (request.url.encodedPath == "/api/v1/server/info") {
                respond("""{"product":"nahhasio","name":"Fixture","version":"0.2.0","apiVersion":1,
                    "serverId":"${library.serverId}"}""")
            } else {
                assertEquals("/api/v1/auth/login", request.url.encodedPath)
                attempts++
                respond("", HttpStatusCode.Unauthorized)
            }
        }) { followRedirects = false }
        val api = ViewerApi(library, client)
        try {
            assertEquals(ViewerError.InvalidCredentials, assertFailsWith<ViewerException> {
                api.login("fixture@example.test", "fixture-password")
            }.reason)
            assertEquals(ViewerError.Expired, assertFailsWith<ViewerException> { api.browse("", 1) }.reason)
            api.logout()
            assertEquals(1, attempts)
        } finally {
            api.close()
        }
    }

    private fun fixtureLibrary() =
        SavedLibrary("https://library.test", "Fixture", "00000000-0000-4000-8000-000000000001")

    @Test
    fun episodeArtworkDistinguishesProviderRejectionsFromBrokenResponses() = runBlocking {
        val library = fixtureLibrary()
        var editorReply = """{"message":"مفتاح TMDB غير مفعّل."}"""
        val client = HttpClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/server/info" -> respond("""{"product":"nahhasio","name":"Fixture","version":"0.2.0","apiVersion":1,
                    "serverId":"${library.serverId}"}""")
                "/api/v1/auth/login" -> respond("""{"token":"fixture-token","expiresAt":"2099-01-01T00:00:00Z",
                    "user":{"id":"fixture","name":"Fixture","email":"fixture@example.test","role":"admin",
                    "accountId":"${library.serverId}","kind":"admin","avatarKey":"","bio":"","isAdmin":true,
                    "updatedAt":"2026-12-06T00:00:00Z"}}""")
                "/api/v1/admin/editor" -> respond(editorReply, HttpStatusCode.BadRequest)
                else -> error("Unexpected request: ${request.url.encodedPath}")
            }
        })
        val api = ViewerApi(library, client)
        try {
            api.login("fixture@example.test", "fixture-password")
            val input = buildJsonObject {}
            assertEquals(ViewerError.ArtworkProviderNotConfigured,
                assertFailsWith<ViewerException> { api.artworkEditor(StudioOperation.Season, input) }.reason)
            editorReply = """{"message":"Provider request failed"}"""
            assertEquals(ViewerError.ArtworkProviderUnavailable,
                assertFailsWith<ViewerException> { api.artworkEditor(StudioOperation.EpisodeImages, input) }.reason)
            assertEquals(ViewerError.InvalidResponse,
                assertFailsWith<ViewerException> { api.artworkEditor(StudioOperation.Read, input) }.reason)
        } finally {
            api.close()
        }
    }

    @Test
    fun settingsProbeRefreshesAdvertisedCapabilitiesOnlyForTheVerifiedLibrary() = runBlocking {
        val library = fixtureLibrary()
        var probes = 0
        val client = HttpClient(MockEngine { request ->
            assertEquals("/api/v1/server/info", request.url.encodedPath)
            assertNull(request.headers["Authorization"])
            assertEquals("include=torrent-playback", request.headers["Prefer"])
            probes++
            val id = if (probes == 3) "00000000-0000-4000-8000-000000000002" else library.serverId
            respond("""{"product":"nahhasio","name":"Fixture","version":"0.2.$probes","apiVersion":1,
                "serverId":"$id","capabilities":{"torrentPlayback":${probes == 2}}}""")
        }) { followRedirects = false }
        val api = ViewerApi(library, client)
        try {
            assertEquals(false, api.verifyLibrary().capabilities?.torrentPlayback)
            assertEquals(true, api.verifyLibrary().capabilities?.torrentPlayback)
            assertEquals(ViewerError.Identity, assertFailsWith<ViewerException> { api.verifyLibrary() }.reason)
            assertEquals("0.2.2", api.serverInfo?.version)
        } finally {
            api.close()
        }
    }

    @Test
    fun settingsUseConcreteInventoryPathsAndTreatMissingRoutesAsUnavailable() = runBlocking {
        val library = fixtureLibrary()
        val paths = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            when (val path = request.url.encodedPath) {
                "/api/v1/server/info" -> respond("""{"product":"nahhasio","name":"Fixture","version":"0.2.0",
                    "apiVersion":1,"serverId":"${library.serverId}"}""")
                "/api/v1/auth/login" -> respond("""{"token":"fixture-token","expiresAt":"2099-01-01T00:00:00Z",
                    "user":{"id":"fixture","name":"Fixture","email":"fixture@example.test","role":"admin",
                    "accountId":"${library.serverId}","kind":"admin","avatarKey":"","bio":"","isAdmin":true,
                    "updatedAt":"2026-12-06T00:00:00Z"}}""")
                "/api/v1/admin/server/torrent-addons" -> respond("", HttpStatusCode.NotFound)
                else -> {
                    paths += path
                    assertEquals("Bearer fixture-token", request.headers["Authorization"])
                    assertEquals("2", request.url.parameters["page"])
                    respond("""{"rows":[],"total":0}""")
                }
            }
        }) { followRedirects = false }
        val api = ViewerApi(library, client)
        try {
            api.login("fixture@example.test", "fixture-password")
            for (table in SettingsInventory.entries) api.settingsInventory(table, 2)
            assertEquals(listOf("accounts", "devices", "account_content_policies", "account_admin_restrictions")
                .map { "/api/v1/admin/database/$it" }, paths)
            assertEquals(ViewerError.SettingsUnavailable, assertFailsWith<ViewerException> {
                api.settingsTorrentAddons()
            }.reason)
        } finally {
            api.close()
        }
    }

    @Test
    fun artworkRequestsUseSupportedServerVariants() = runBlocking {
        val library = fixtureLibrary()
        val widths = mutableListOf<String?>()
        val id = "97100000-0000-4000-8000-000000000001"
        val client = HttpClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/server/info" -> respond("""{"product":"nahhasio","name":"Fixture","version":"0.2.0","apiVersion":1,
                    "serverId":"${library.serverId}","capabilities":{"artworkVariants":true}}""")
                "/api/v1/auth/login" -> respond("""{"token":"fixture-token","expiresAt":"2099-01-01T00:00:00Z",
                    "user":{"id":"fixture","name":"Fixture","email":"fixture@example.test","role":"admin",
                    "accountId":"${library.serverId}","kind":"admin","avatarKey":"","bio":"","isAdmin":true,
                    "updatedAt":"2026-12-06T00:00:00Z"}}""")
                "/api/v1/artwork/$id" -> {
                    widths += request.url.parameters["width"]
                    respond("image")
                }
                else -> error("Unexpected request: ${request.url.encodedPath}")
            }
        }) { followRedirects = false }
        val api = ViewerApi(library, client)
        try {
            api.login("fixture@example.test", "fixture-password")
            for (width in listOf(0, 240, 480, 960, 1920)) {
                assertEquals("image", api.artwork(id, width)?.decodeToString())
            }
            assertEquals(listOf<String?>("0", "320", "640", "1280", "1920"), widths)
        } finally {
            api.close()
        }
    }
}
