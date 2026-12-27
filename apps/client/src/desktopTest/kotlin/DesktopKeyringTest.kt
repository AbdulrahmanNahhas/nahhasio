package io.nahhasio.client

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopKeyringTest {
    private val firstId = "97100000-0000-4000-8000-000000000001"
    private val secondId = "97100000-0000-4000-8000-000000000002"
    private val installation = "97100000-0000-4000-8000-000000000003"

    private fun session(id: String, name: String? = null) =
        RememberedSession(id, installation, "nh1_" + "a".repeat(64), "nhr1_" + "b".repeat(64), name)

    @Test
    fun acceptsTheLegacySingleCredentialAndTheMultiAccountPayload() {
        val legacy = decodeDesktopRememberedSessions(Json.encodeToString(session(firstId))).single()
        assertEquals(firstId, legacy.accountId)
        assertNull(legacy.displayName)

        val saved = listOf(session(firstId, "حساب العائلة"), session(secondId, "حساب المدير"))
        val loaded = decodeDesktopRememberedSessions(Json.encodeToString(saved))
        assertEquals(saved.map { it.accountId }, loaded.map { it.accountId })
        assertEquals(saved.map { it.displayName }, loaded.map { it.displayName })
    }

    @Test
    fun twoSavedAccountsStayOnTheChooserUntilSelected() = runBlocking {
        val store = object : RememberedSessions {
            override suspend fun list(library: SavedLibrary) = listOf(session(firstId), session(secondId))
            override suspend fun write(library: SavedLibrary, credential: RememberedSession) = error("Unexpected write")
            override suspend fun remove(library: SavedLibrary, accountId: String) = error("Unexpected remove")
        }
        val model = ViewerViewModel({ _, _ -> error("The chooser must not contact the server") }, store, { installation })
        assertTrue(model.openRememberedLibrary(SavedLibrary("http://127.0.0.1:23103", "Fixture", installation)))
        model.tryAutomaticSignIn()
        assertFalse(model.state.value.busy)
        assertFalse(model.state.value.autoSignIn)
        assertEquals(listOf(firstId, secondId), model.state.value.rememberedAccounts.orEmpty().map { it.id })
    }

    @Test
    fun rejectsADuplicateAccountInsteadOfChoosingAnAmbiguousCredential() {
        val payload = Json.encodeToString(listOf(session(firstId), session(firstId)))
        val failure = assertFailsWith<ViewerException> { decodeDesktopRememberedSessions(payload) }
        assertEquals(ViewerError.SecureStoreUnavailable, failure.reason)
    }
}
