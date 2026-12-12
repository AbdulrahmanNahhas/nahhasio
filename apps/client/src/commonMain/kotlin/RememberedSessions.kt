package io.nahhasio.client

import kotlinx.serialization.Serializable

private val accessPattern = Regex("nh1_[a-fA-F0-9]{64}")
private val renewalPattern = Regex("nhr1_[a-fA-F0-9]{64}")

@Serializable
internal class RememberedSession(
    val accountId: String,
    val installationId: String,
    val accessToken: String,
    val renewalToken: String,
) {
    fun isValid(): Boolean = isServerId(accountId) && isServerId(installationId) &&
        accessPattern.matches(accessToken) && renewalPattern.matches(renewalToken)

}

internal interface RememberedSessions {
    suspend fun read(library: SavedLibrary): RememberedSession?
    suspend fun write(library: SavedLibrary, credential: RememberedSession)
    suspend fun remove(library: SavedLibrary)
}
