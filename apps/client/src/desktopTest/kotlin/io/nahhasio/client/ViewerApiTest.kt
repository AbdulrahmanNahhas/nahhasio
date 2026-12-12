package io.nahhasio.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ViewerApiTest {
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
