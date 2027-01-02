package io.nahhasio.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

@Serializable
private data class LegacyConnections(val version: Int, val selected: String, val servers: List<LegacyConnection>)

@Serializable
private data class LegacyConnection(
    val url: String,
    val name: String,
    @SerialName("server_id") val serverId: String? = null,
    val trust: HomeCertificate? = null,
)

internal data class LegacyConnectionImport(val added: Int, val existing: Int, val unverified: Int)

internal suspend fun importLegacyConnections(source: Path, store: LibraryStore): LegacyConnectionImport {
    val old = withContext(Dispatchers.IO) {
        require(Files.isRegularFile(source, NOFOLLOW_LINKS)) { "Select a regular legacy connections.json file" }
        val bytes = Files.newInputStream(source, NOFOLLOW_LINKS).use { it.readNBytes(maximumLibraryBytes + 1) }
        require(bytes.size <= maximumLibraryBytes) { "Legacy connections file exceeds the format limit" }
        Json.decodeFromString<LegacyConnections>(bytes.decodeToString(throwOnInvalidSequence = true))
    }
    require(old.version in 1..3 && old.servers.size in 1..Libraries.limit)
    val parsed = Libraries(old.selected, old.servers.map { SavedLibrary(it.url, it.name, it.serverId, it.trust) })
    val validated = validateLibraries(parsed)
    val verified = validated.servers.filter { it.serverId != null }
    val previous = store.load()
    // The destination may already have a different certificate or server identity for this
    // origin. Leave the existing enrollment and selection intact on every retry.
    val missing = verified.filterNot { imported -> previous.servers.any { it.origin == imported.origin } }
    require(previous.servers.size + missing.size <= Libraries.limit) { "No room for all verified connections" }
    missing.forEach { requireJvmTrust(it.origin, it.trust) }
    val selected = previous.selected ?: validated.selected?.takeIf { origin -> missing.any { it.origin == origin } }
    val next = Libraries(selected, previous.servers + missing)
    if (next != previous) store.save(previous, next)
    return LegacyConnectionImport(missing.size, verified.size - missing.size, validated.servers.size - verified.size)
}
