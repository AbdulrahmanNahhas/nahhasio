package io.nahhasio.client

import kotlinx.serialization.json.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal enum class ContextKind(
    val wire: String, val label: String, val artwork: List<ContextImage>,
) {
    Studio("organization", "تحرير الاستوديو", listOf(ContextImage("profileAssetId", StudioRole.Logo))),
    Person("person", "تحرير الصانع", listOf(ContextImage("profileAssetId", StudioRole.Profile))),
    Planet("planet", "تحرير الكوكب", emptyList());

    val isPlanet get() = this == Planet
}
internal data class ContextImage(val key: String, val role: StudioRole)
internal data class ContextTarget(val kind: ContextKind, val id: String)
internal data class ContextRecord(val revision: String, val draft: JsonObject, val fallbackImage: String?)
internal data class MembershipEdit(val work: JsonObject, val destinationId: String?, val destinationName: String?)

internal data class ContextLinkedWork(val title: String, val posterId: String?, val logoId: String?)

internal class ContextEditorService(val images: ArtworkStudioService, val target: ContextTarget) {
    private val kind = target.kind
    private val workReads = Semaphore(1)
    private val linkedWorks = mutableMapOf<String, ContextLinkedWork>()

    private suspend fun call(operation: StudioOperation, input: JsonObjectBuilder.() -> Unit = {}): JsonObject =
        images.call(operation, buildJsonObject(input)) as? JsonObject ?: invalid()

    private fun JsonObjectBuilder.target() {
        put("id", target.id)
        if (!kind.isPlanet) put("kind", kind.wire)
    }

    private fun record(response: JsonObject): ContextRecord = ContextRecord(
        response.string("revision")?.takeIf { it.length == 64 } ?: invalid(),
        response["draft"] as? JsonObject ?: invalid(), response.string("fallbackImage"),
    )

    suspend fun read(): ContextRecord = record(call(
        if (kind.isPlanet) StudioOperation.PlanetDetail else StudioOperation.EntityDetail,
    ) { target() })

    suspend fun options(query: String, page: Int, members: Boolean, source: String? = null): JsonObject = call(
        if (kind.isPlanet) StudioOperation.PlanetWorks else StudioOperation.EntityOptions,
    ) {
        target()
        put("q", query.take(200))
        put("page", page)
        if (kind.isPlanet) {
            put("members", members)
            if (source != null) put("source", source)
        }
    }

    suspend fun linkedWork(id: String): ContextLinkedWork = workReads.withPermit {
        linkedWorks[id]?.let { return@withPermit it }
        val work = images.work(id)
        val details = ContextLinkedWork(work.titleAr?.takeIf(String::isNotBlank) ?: work.canonicalTitle,
            work.poster?.id, work.logo?.id)
        if (linkedWorks.size >= 100) linkedWorks.remove(linkedWorks.keys.first())
        linkedWorks[id] = details
        details
    }

    suspend fun suggestions(slot: ContextImage, title: String): StudioCandidates {
        val result = call(StudioOperation.EntityImages) {
            put("id", target.id)
            put("kind", kind.wire)
            put("role", slot.role.wire)
            put("q", title.trim().take(200))
        }
        return StudioCandidates(result.children("candidates").mapNotNull { images.candidate(it, false) },
            (result["warnings"] as? JsonArray).orEmpty().filterIsInstance<JsonPrimitive>().mapNotNull { it.contentOrNull })
    }

    suspend fun save(
        before: ContextRecord, draft: JsonObject, artwork: Map<ContextImage, StudioDraft>,
        membership: Collection<MembershipEdit>,
    ): ContextRecord {
        checkContextDraft(kind, draft)?.let { error(it) }
        check(read().revision == before.revision) { "تغيّر السجل منذ فتحه. لم تُحفظ المسودة." }
        val name = draft.string("name").orEmpty().trim()
        val assets = artwork.mapValues { (slot, staged) -> images.resolveAsset(staged, slot.role, name) }
        return record(call(if (kind.isPlanet) StudioOperation.PlanetSave else StudioOperation.EntitySave) {
            target()
            put("revision", before.revision)
            putJsonObject("draft") {
                draft.forEach { (key, value) -> if (assets.keys.none { it.key == key }) put(key, value) }
                assets.forEach { (slot, id) -> put(slot.key, id?.let(::JsonPrimitive) ?: JsonNull) }
            }
            if (kind.isPlanet) putJsonArray("membership") {
                membership.forEach { edit ->
                    addJsonObject {
                        put("id", edit.work.string("id") ?: invalid())
                        put("revision", edit.work.string("revision") ?: invalid())
                        put("destination", edit.destinationId)
                    }
                }
            }
        })
    }

    private fun invalid(): Nothing = throw ViewerException(ViewerError.InvalidResponse)
}

internal fun checkContextDraft(kind: ContextKind, draft: JsonObject): String? {
    if (draft.string("name").isNullOrBlank()) return "الاسم مطلوب."
    if (kind.isPlanet) {
        if (draft.string("icon").isNullOrBlank()) return "أيقونة الكوكب مطلوبة."
        val color = Regex("^#[0-9a-fA-F]{6}$")
        if (listOf("primaryColor", "secondaryColor").any { !color.matches(draft.string(it).orEmpty()) })
            return "اكتب اللونين بصيغة ‎#RRGGBB."
    } else {
        if (draft.string("sortName").isNullOrBlank()) return "اسم الفرز مطلوب."
        if (draft.children("aliases").any { it.string("alias").isNullOrBlank() }) return "أكمل الأسماء البديلة أو أزل الصف الفارغ."
        if (draft.children("urls").any { it.string("label").isNullOrBlank() || it.string("url").isNullOrBlank() })
            return "أكمل اسم المرجع ورابطه أو أزل الصف الفارغ."
    }
    val translations = if (kind.isPlanet) emptyList() else draft.children("translations")
    val languages = translations.map { it.string("language").orEmpty().lowercase() }
    val language = Regex("^[a-z]{2,3}(-[a-z0-9]{2,8})*$")
    if (languages.any { !language.matches(it) } || languages.distinct().size != languages.size ||
        translations.any { it.string("name").isNullOrBlank() && it.string("description").isNullOrBlank() })
        return "أكمل كل ترجمة برمز لغة فريد ونص مترجم، أو أزل الصف الفارغ."
    return null
}
