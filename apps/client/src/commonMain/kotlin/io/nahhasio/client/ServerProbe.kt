package io.nahhasio.client

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.readBuffer
import io.nahhasio.client.api.model.ServerInfo
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal sealed interface ProbeResult {
    data class Found(val server: ServerInfo) : ProbeResult
    data object NotNahhasio : ProbeResult
    data object UnsupportedApi : ProbeResult
    data object Unavailable : ProbeResult
    data object CertificateRejected : ProbeResult
    data object IdentityChanged : ProbeResult
}

private val serverIdPattern = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

internal fun isServerId(value: String) = serverIdPattern.matches(value)

internal class ServerProbe(private val client: HttpClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val maximumResponseBytes = 64 * 1024

    suspend fun check(origin: String, requestTorrentPlayback: Boolean = false): ProbeResult =
        client.prepareGet("$origin/api/v1/server/info") {
            if (requestTorrentPlayback) header("Prefer", "include=torrent-playback")
        }.execute { response ->
            when (response.status) {
                HttpStatusCode.OK -> {
                    val bytes = response.bodyAsChannel().readBuffer(maximumResponseBytes + 1L).readByteArray()
                    if (bytes.size > maximumResponseBytes) ProbeResult.NotNahhasio
                    else identify(bytes.decodeToString())
                }
                HttpStatusCode.NotFound -> ProbeResult.NotNahhasio
                else -> ProbeResult.Unavailable
            }
        }

    private fun identify(body: String): ProbeResult {
        val server = try {
            json.decodeFromString<ServerInfo>(body)
        } catch (_: SerializationException) {
            return ProbeResult.NotNahhasio
        } catch (_: IllegalArgumentException) {
            return ProbeResult.NotNahhasio
        }
        return when {
            server.name.isBlank() || server.name.length > 100 ||
                server.version.isBlank() || server.version.length > 64 ||
                server.serverId?.let { !isServerId(it) } == true -> ProbeResult.NotNahhasio
            server.apiVersion != 1 -> ProbeResult.UnsupportedApi
            else -> ProbeResult.Found(server)
        }
    }
}
