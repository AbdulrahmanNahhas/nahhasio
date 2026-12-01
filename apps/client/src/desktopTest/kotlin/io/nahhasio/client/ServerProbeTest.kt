package io.nahhasio.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class ServerProbeTest {
    @Test
    fun usesPublicIdentityAndReadsTheGeneratedModel() = runBlocking {
        val result = probe(
            """{"product":"nahhasio","name":"مكتبة الأسرة","version":"0.2.0","apiVersion":1,"capabilities":{"storedMedia":true},"future":true}""",
        )
        val server = assertIs<ProbeResult.Found>(result).server
        assertEquals("مكتبة الأسرة", server.name)
        assertEquals("0.2.0", server.version)
    }

    @Test
    fun rejectsAnotherProductAndUnsupportedProtocol() = runBlocking {
        assertEquals(
            ProbeResult.NotNahhasio,
            probe("""{"product":"other","name":"Family","version":"0.2.0","apiVersion":1}"""),
        )
        assertEquals(
            ProbeResult.UnsupportedApi,
            probe("""{"product":"nahhasio","name":"Family","version":"0.2.0","apiVersion":2}"""),
        )
        assertEquals(ProbeResult.NotNahhasio, probe("x".repeat(65_537)))
        assertEquals(ProbeResult.Unavailable, probe("", HttpStatusCode.ServiceUnavailable))
    }

    @Test
    fun acceptsHttpsOriginsAndLoopbackDevelopment() {
        assertEquals("https://nahhasio.home:9443", serverOrigin(" HTTPS://NAHHASIO.HOME:9443/ "))
        assertEquals("http://127.0.0.1:23103", serverOrigin("http://127.0.0.1:23103"))
        assertEquals("http://[::1]:23103", serverOrigin("http://[::1]:23103"))
    }

    @Test
    fun rejectsLanHttpAndAddressesWithExtraComponents() {
        assertNull(serverOrigin("http://192.168.1.40"))
        assertNull(serverOrigin("https://nahhasio.home:65536"))
        assertNull(serverOrigin("https://nahhasio.home/api"))
        assertNull(serverOrigin("https://user@nahhasio.home"))
        assertNull(serverOrigin("https://nahhasio.home?mode=test"))
        assertNull(serverOrigin("https://nahhasio.home#server"))
    }

    private suspend fun probe(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): ProbeResult {
        val engine = MockEngine { request ->
            assertEquals("https://nahhasio.home/api/v1/server/info", request.url.toString())
            assertNull(request.headers["Authorization"])
            respond(body, status)
        }
        val client = HttpClient(engine)
        return try {
            ServerProbe(client).check("https://nahhasio.home")
        } finally {
            client.close()
        }
    }
}
