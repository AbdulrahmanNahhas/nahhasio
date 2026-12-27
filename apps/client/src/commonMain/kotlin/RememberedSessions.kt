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
    val displayName: String? = null,
) {
    fun isValid(): Boolean = isServerId(accountId) && isServerId(installationId) &&
        accessPattern.matches(accessToken) && renewalPattern.matches(renewalToken)

}

internal data class RememberedAccount(val id: String, val name: String?)

internal interface RememberedSessions {
    suspend fun list(library: SavedLibrary): List<RememberedSession>
    suspend fun write(library: SavedLibrary, credential: RememberedSession)
    suspend fun remove(library: SavedLibrary, accountId: String)
}
