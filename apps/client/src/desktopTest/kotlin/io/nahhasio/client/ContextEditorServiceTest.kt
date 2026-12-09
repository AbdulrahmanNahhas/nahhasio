package io.nahhasio.client

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ContextEditorServiceTest {
    private val id = "91000000-0000-4000-8000-000000000001"
    private val work = "91000000-0000-4000-8000-000000000003"
    private val revision = "a".repeat(64)
    private val draft = buildJsonObject {
        put("name", "Fixture"); put("sortName", "Fixture"); put("profileAssetId", JsonNull)
        put("icon", "🪐"); put("primaryColor", "#345678"); put("secondaryColor", "#123456")
    }

    private fun service(
        kind: ContextKind, call: suspend (StudioOperation, JsonObject) -> JsonElement,
    ) = ContextEditorService(ArtworkStudioService(call, { _, _ -> error("unexpected browse") },
        { error("unexpected work") }), ContextTarget(kind, id))

    @Test
    fun revisionMismatchStopsBeforeMaterializingProviderImage() = runBlocking {
        val calls = mutableListOf<StudioOperation>()
        val editor = service(ContextKind.Person) { op, _ ->
            calls += op
            buildJsonObject { put("revision", "b".repeat(64)); put("draft", draft) }
        }
        val pick = StudioDraft.Pick(StudioCandidate("download", "preview", "fixture", null, null, null, null))
        assertFailsWith<IllegalStateException> {
            editor.save(ContextRecord(revision, draft, null), draft,
                mapOf(ContextKind.Person.artwork.single() to pick), emptyList())
        }
        assertEquals(listOf(StudioOperation.EntityDetail), calls)
    }

    @Test
    fun sendsReviewedPlanetChangesAndMembershipInOneWrite() = runBlocking {
        val calls = mutableListOf<StudioOperation>()
        val editor = service(ContextKind.Planet) { op, data ->
            calls += op
            if (op == StudioOperation.PlanetSave) {
                assertEquals(id, data.string("id"))
                assertEquals(revision, data.string("revision"))
                assertEquals(listOf(buildJsonObject {
                    put("id", work); put("revision", revision); put("destination", id)
                }), data.children("membership"))
            }
            buildJsonObject {
                put("revision", revision)
                put("draft", data["draft"] ?: draft)
            }
        }
        val member = MembershipEdit(buildJsonObject { put("id", work); put("revision", revision) }, id, "Fixture planet")
        val saved = editor.save(ContextRecord(revision, draft, null), draft, emptyMap(), listOf(member))
        assertEquals(draft, saved.draft)
        assertEquals(listOf(StudioOperation.PlanetDetail, StudioOperation.PlanetSave), calls)
    }
}
