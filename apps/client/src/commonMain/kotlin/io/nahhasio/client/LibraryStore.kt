package io.nahhasio.client

import kotlinx.serialization.Serializable

@Serializable
internal data class HomeCertificate(val certificate: String, val fingerprint: String)

@Serializable
internal data class SavedLibrary(
    val origin: String,
    val name: String,
    val serverId: String?,
    val trust: HomeCertificate? = null,
)

@Serializable
internal data class Libraries(
    val selected: String? = null,
    val servers: List<SavedLibrary> = emptyList(),
) {
    companion object {
        const val limit = 8
    }
}

internal interface LibraryStore {
    suspend fun load(): Libraries
    suspend fun save(previous: Libraries, next: Libraries)
}
