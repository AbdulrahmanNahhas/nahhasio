package io.nahhasio.client

import androidx.compose.ui.graphics.ImageBitmap
import io.nahhasio.client.api.model.WorkDetail
import kotlinx.serialization.json.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.io.encoding.Base64

internal enum class StudioOperation(val wire: String) {
    Read("read"), Create("create"), Refs("refs"), Vocabulary("vocabulary"), WorkImport("workImport"), Search("search"), Season("season"), EpisodeImages("episodeImages"),
    Preview("preview"), Ingest("ingest"), Assets("assets"), Upload("upload"), Review("review"), Save("save"),
    EntityDetail("entityContextDetail"), EntitySave("entityContextSave"), EntityOptions("entityContextOptions"),
    EntityImages("entityContextImages"), PlanetDetail("planetContextDetail"), PlanetSave("planetContextSave"),
    PlanetWorks("planetContextWorks");

    val isContextual get() = when (this) {
        EntityDetail, EntitySave, EntityOptions, EntityImages, PlanetDetail, PlanetSave, PlanetWorks -> true
        else -> false
    }
}

internal enum class StudioRole(val wire: String, val label: String, val ratio: Float) {
    Poster("poster", "الملصق", 2f / 3), Banner("banner", "اللافتة", 16f / 9),
    Logo("logo", "الشعار", 16f / 9), Still("still", "صورة الحلقة", 16f / 9),
    Profile("profile", "الصورة الشخصية", 4f / 5),
}

internal data class StudioSlot(val role: StudioRole, val part: String? = null, val episode: String? = null)
internal data class WorkField(val name: String, val part: String? = null, val episode: String? = null) {
    val path get() = studioOwnerPath(part, episode) + name
    fun value(snapshot: StudioSnapshot): JsonElement =
        name.split('.').fold(snapshot.owner(StudioSlot(StudioRole.Poster, part, episode)) as JsonElement) { node, key ->
            (node as? JsonObject)?.get(key) ?: JsonNull
        }
}

private fun studioOwnerPath(part: String?, episode: String?) = buildString {
    part?.let { append("installments[$it].") }
    episode?.let { append("episodes[$it].") }
}

internal data class StudioCandidate(val url: String, val preview: String, val provider: String,
    val width: Int?, val height: Int?, val language: String?, val match: String?, val textless: Boolean = false) {
    val dimensions get() = width?.let { w -> height?.let { h -> "⁦$w × $h⁩" } } ?: "دقّة غير معروفة"
}
internal data class StudioCandidates(val images: List<StudioCandidate>, val warnings: List<String> = emptyList())
internal fun studioLanguageKey(code: String): String = when (val language = code.trim().lowercase().substringBefore('-').substringBefore('_')) {
    "ara" -> "ar"
    "eng" -> "en"
    else -> language
}

internal fun studioDefaultLanguage(slot: StudioSlot, images: List<StudioCandidate>): String? = when (slot.role) {
    StudioRole.Banner, StudioRole.Still -> ""
    StudioRole.Poster -> if (slot.part != null) "" else if (images.any { it.language?.let(::studioLanguageKey) == "ar" }) "ar" else "en"
    StudioRole.Logo, StudioRole.Profile -> null
}
internal data class StudioLibraryImage(val id: String, val path: String, val name: String, val dimensions: String)
internal data class StudioLibraryPage(val images: List<StudioLibraryImage>, val hasNext: Boolean)
internal data class StudioUpload(val name: String, val mime: String, val bytes: ByteArray)
internal const val studioUploadLimit = 10 * 1024 * 1024

internal sealed interface StudioDraft {
    data class Pick(val candidate: StudioCandidate) : StudioDraft
    data class Existing(val image: StudioLibraryImage) : StudioDraft
    data class Upload(val file: StudioUpload, val preview: ImageBitmap) : StudioDraft
    data class Restore(val path: String?) : StudioDraft
    data object Inherit : StudioDraft
}
internal expect fun studioLanguageName(code: String): String
internal data class StudioSnapshot(val revision: String, val document: JsonObject) {
    val id get() = document.string("id").orEmpty()
    val title get() = document.string("titleAr")?.takeIf(String::isNotBlank) ?: document.string("canonicalTitle").orEmpty()
    val parts get() = document.children("installments")
    fun part(id: String?) = parts.firstOrNull { it.string("id") == id }
    fun owner(slot: StudioSlot): JsonObject = when {
        slot.episode != null -> part(slot.part)?.children("episodes")?.firstOrNull { it.string("id") == slot.episode }
        slot.part != null -> part(slot.part)
        else -> document
    } ?: error("Unknown artwork slot")
    fun path(slot: StudioSlot) = (owner(slot)["media"] as? JsonObject)?.string(slot.role.wire)
    fun provider(name: String): Long? = document.string("${name}Id")?.toLongOrNull()?.takeIf { it > 0 } ?: document.children("externalIds")
        .firstOrNull { it.string("provider")?.equals(name, true) == true }?.string("externalId")?.toLongOrNull()?.takeIf { it > 0 }
}

internal fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.children(key: String) = (get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

internal class ArtworkStudioService(
    internal val call: suspend (StudioOperation, JsonObject) -> JsonElement,
    val work: suspend (String) -> WorkDetail,
) {
    private val previewLimit = Semaphore(1)
    private val previewLock = Mutex()
    private val previews = LinkedHashMap<String, ByteArray>()
    private var previewBytes = 0
    suspend fun read(id: String): StudioSnapshot {
        val result = call(StudioOperation.Read, buildJsonObject { putJsonArray("ids") { add(id) } }) as? JsonArray
        val row = result?.singleOrNull() as? JsonObject ?: throw ViewerException(ViewerError.InvalidResponse)
        val doc = row["document"] as? JsonObject ?: throw ViewerException(ViewerError.InvalidResponse)
        val rev = row.string("revision")?.takeIf { it.length == 64 } ?: throw ViewerException(ViewerError.InvalidResponse)
        if (doc.string("id") != id) throw ViewerException(ViewerError.InvalidResponse)
        return StudioSnapshot(rev, doc)
    }

    internal fun candidate(row: JsonObject, episode: Boolean): StudioCandidate? {
        val url = row.string(if (episode) "url" else "downloadUrl") ?: return null
        return StudioCandidate(url, row.string("previewUrl") ?: url, row.string("provider") ?: "TMDB",
            row.string("width")?.toIntOrNull()?.takeIf { it > 0 }, row.string("height")?.toIntOrNull()?.takeIf { it > 0 },
            row.string("language"), row.string("matchLabel"),
            textless = !episode && row.string("provider") == "tmdb" &&
                row.string("role") in setOf("poster", "banner") && row["language"] == JsonNull)
    }

    private fun seasonInput(snapshot: StudioSnapshot, slot: StudioSlot, input: JsonObjectBuilder) {
        val part = snapshot.part(slot.part) ?: error("No season")
        input.put("tmdbId", snapshot.provider("tmdb") ?: error("لا يوجد معرّف TMDB لهذا العمل."))
        val season = seasonNumber(snapshot, part)
            ?: error("لا يوجد رقم موسم مطابق.")
        input.put("season", season)
    }

    private fun seasonNumber(snapshot: StudioSnapshot, part: JsonObject): Int? =
        if (part.string("kind") == "special") 0 else snapshot.parts
            .filter { it.string("kind") == "season" }.indexOfFirst { it.string("id") == part.string("id") }
            .takeIf { it >= 0 }?.plus(1)

    private fun episodeNumber(row: JsonObject): Int? = row.string("number")?.toDoubleOrNull()?.let { number ->
        number.toInt().takeIf { it > 0 && it.toDouble() == number }
    }

    private fun episodeOffset(snapshot: StudioSnapshot, part: JsonObject): Int {
        val seasons = snapshot.parts.filter { it.string("kind") == "season" }
        val index = seasons.indexOfFirst { it.string("id") == part.string("id") }
        val previous = seasons.getOrNull(index - 1) ?: return 0
        val numbers = part.children("episodes").mapNotNull(::episodeNumber).sorted()
        val first = numbers.firstOrNull() ?: return 0
        if (first < 2 || numbers.size != part.children("episodes").size ||
            numbers.zipWithNext().any { (a, b) -> b != a + 1 } ||
            previous.children("episodes").mapNotNull(::episodeNumber).maxOrNull() != first - 1
        ) return 0
        return first - 1
    }

    suspend fun find(snapshot: StudioSnapshot, slot: StudioSlot): StudioCandidates {
        if (slot.role == StudioRole.Still) {
            val part = snapshot.part(slot.part) ?: error("No season")
            val number = episodeNumber(snapshot.owner(slot)) ?: error("رقم الحلقة لا يدعم البحث التلقائي.")
            val result = call(StudioOperation.EpisodeImages, buildJsonObject {
                seasonInput(snapshot, slot, this)
                put("episode", number - episodeOffset(snapshot, part))
            })
            if (result == JsonNull) return StudioCandidates(emptyList())
            val rows = result as? JsonArray ?: throw ViewerException(ViewerError.InvalidResponse)
            return StudioCandidates(rows.filterIsInstance<JsonObject>().mapNotNull { candidate(it, true) })
        }
        val part = snapshot.part(slot.part)
        val movie = part?.string("kind") == "movie" || (part == null && snapshot.parts.none { it.string("kind") == "season" })
        val response = call(StudioOperation.Search, buildJsonObject {
            put("title", part?.string("title")?.takeIf(String::isNotBlank)
                ?: snapshot.document.string("canonicalTitle").orEmpty())
            put("role", slot.role.wire)
            put("kind", "${if (snapshot.document.string("format") == "animated") "animated" else "live-action"}-${if (movie) "movie" else "series"}")
            (part?.string("releaseDate")?.take(4)?.toIntOrNull() ?: snapshot.document.string("releaseYear")?.toIntOrNull())
                ?.let { put("year", it) }
            if (part != null && !movie) {
                put("seriesTitle", snapshot.document.string("canonicalTitle").orEmpty())
                seasonNumber(snapshot, part)?.let { put("season", it) }
            }
            val tmdbId = if (movie) {
                val film = part ?: snapshot.parts.firstOrNull { it.string("kind") == "movie" }
                film?.string("tmdbId")?.toLongOrNull()?.takeIf { it > 0 }
                    ?: snapshot.provider("tmdb").takeIf { part == null || snapshot.parts.size == 1 }
            } else {
                snapshot.provider("tmdb")
            }
            tmdbId?.let { put("tmdbId", it) }
            (part?.string("anilistId")?.toLongOrNull()?.takeIf { it > 0 }
                ?: snapshot.provider("anilist").takeIf { part == null || snapshot.parts.size == 1 })?.let { put("anilistId", it) }
        }) as? JsonObject ?: throw ViewerException(ViewerError.InvalidResponse)
        return StudioCandidates(response.children("candidates").mapNotNull { candidate(it, false) },
            (response["warnings"] as? JsonArray).orEmpty().filterIsInstance<JsonPrimitive>().mapNotNull { it.contentOrNull })
    }

    suspend fun batch(snapshot: StudioSnapshot, partId: String): Map<Int, StudioCandidate> {
        val part = snapshot.part(partId) ?: error("No season")
        val offset = episodeOffset(snapshot, part)
        val response = call(StudioOperation.Season, buildJsonObject { seasonInput(snapshot, StudioSlot(StudioRole.Still, partId), this) })
        if (response == JsonNull) return emptyMap()
        val result = response as? JsonArray ?: throw ViewerException(ViewerError.InvalidResponse)
        return result.filterIsInstance<JsonObject>().mapNotNull { row ->
            val number = row.string("number")?.toIntOrNull() ?: return@mapNotNull null
            val url = row.string("stillUrl") ?: return@mapNotNull null
            val original = url.replace("/t/p/w300/", "/t/p/original/").replace("/t/p/w780/", "/t/p/original/")
            (number + offset) to StudioCandidate(original, original.replace("/t/p/original/", "/t/p/w300/"),
                "TMDB", null, null, null, row.string("sourceLabel"))
        }.toMap()
    }

    suspend fun preview(candidate: StudioCandidate, comparison: Boolean): ByteArray = previewLimit.withPermit {
        val url = if (comparison && candidate.provider.equals("tmdb", ignoreCase = true)) {
            candidate.preview.replace(Regex("/t/p/w(?:185|300|342|500)/"), "/t/p/w780/")
        } else candidate.preview
        previewLock.withLock { previews.remove(url)?.let { previews[url] = it; return@withPermit it } }
        val result = call(StudioOperation.Preview, buildJsonObject { put("url", url) }) as? JsonObject
        val data = result?.string("dataUrl") ?: throw ViewerException(ViewerError.InvalidResponse)
        if (!data.startsWith("data:image/") || !data.substringBefore(',').endsWith(";base64") || data.length > 14_000_100)
            throw ViewerException(ViewerError.InvalidResponse)
        val bytes = Base64.decode(data.substringAfter(','))
        previewLock.withLock {
            previews[url] = bytes
            previewBytes += bytes.size
            while (previewBytes > 16 * 1024 * 1024 || previews.size > 48) {
                val first = previews.entries.first()
                previewBytes -= first.value.size
                previews.remove(first.key)
            }
        }
        bytes
    }

    suspend fun library(query: String, page: Int, role: StudioRole?): StudioLibraryPage {
        val size = 36
        val result = call(StudioOperation.Assets, buildJsonObject {
            put("q", query.take(300)); put("page", page); put("pageSize", size); put("role", role?.wire ?: "all")
        }) as? JsonObject ?: throw ViewerException(ViewerError.InvalidResponse)
        val images = result.children("items").filter { it.string("health") == "healthy" }.mapNotNull { row ->
            val id = row.string("id") ?: return@mapNotNull null
            val path = row.string("path")?.takeIf { it.startsWith("/media/") } ?: return@mapNotNull null
            StudioLibraryImage(id, path, row.string("fileName") ?: path.substringAfterLast('/'),
                "⁦${row.string("width")} × ${row.string("height")}⁩")
        }
        val total = result.string("total")?.toLongOrNull() ?: throw ViewerException(ViewerError.InvalidResponse)
        return StudioLibraryPage(images, page < 100_000 && page.toLong() * size < total)
    }

    suspend fun resolve(draft: StudioDraft, role: StudioRole, title: String): String? {
        return when (draft) {
            is StudioDraft.Existing -> draft.image.path
            StudioDraft.Inherit -> null
            is StudioDraft.Restore -> draft.path
            else -> materialize(draft, role, title).string("path")?.takeIf { it.startsWith("/media/") }
                ?: throw ViewerException(ViewerError.InvalidResponse)
        }
    }

    suspend fun resolveAsset(draft: StudioDraft, role: StudioRole, title: String): String? =
        when (draft) {
            is StudioDraft.Existing -> draft.image.id
            StudioDraft.Inherit -> null
            is StudioDraft.Restore -> error("استعادة الصورة تتطلب اختيارها من المكتبة.")
            else -> materialize(draft, role, title).string("id")?.takeIf(::isServerId)
                ?: throw ViewerException(ViewerError.InvalidResponse)
        }

    private suspend fun materialize(draft: StudioDraft, role: StudioRole, title: String): JsonObject {
        val operation = when (draft) {
            is StudioDraft.Pick -> StudioOperation.Ingest
            is StudioDraft.Upload -> StudioOperation.Upload
            else -> error("Invalid artwork acquisition")
        }
        val uploadData = (draft as? StudioDraft.Upload)?.file?.let { file ->
            require(file.bytes.size in 1..studioUploadLimit)
            withContext(Dispatchers.Default) { "data:${file.mime};base64,${Base64.encode(file.bytes)}" }
        }
        val result = call(operation, buildJsonObject {
            put("role", role.wire); put("ownerName", title.take(200))
            when (draft) {
                is StudioDraft.Pick -> put("url", draft.candidate.url)
                is StudioDraft.Upload -> {
                    val file = draft.file
                    put("dataUrl", uploadData)
                    put("fileName", file.name.take(250))
                }
            }
        }) as? JsonObject
        return result ?: throw ViewerException(ViewerError.InvalidResponse)
    }

    suspend fun reviewWork(snapshot: StudioSnapshot, edits: JsonObject): JsonObject {
        val projection = buildJsonObject {
            put("schemaVersion", 1)
            putJsonArray("fields") { edits.keys.filterNot { it == "id" }.forEach { add(it) } }
            putJsonArray("records") {
                addJsonObject {
                    edits.forEach { (key, value) -> if (key != "id") put(key, value) }
                    put("id", snapshot.id)
                }
            }
        }
        return call(StudioOperation.Review, buildJsonObject {
            put("json", projection.toString())
            putJsonArray("originals") { addJsonObject { put("id", snapshot.id); put("revision", snapshot.revision) } }
        }) as? JsonObject ?: throw ViewerException(ViewerError.InvalidResponse)
    }

    suspend fun saveReviewedWork(ticket: String) {
        call(StudioOperation.Save, buildJsonObject { put("ticket", ticket) })
    }

    suspend fun apply(
        snapshot: StudioSnapshot, paths: Map<StudioSlot, String?>, fields: Map<WorkField, JsonElement> = emptyMap(),
    ): StudioSnapshot {
        val projection = studioProjection(snapshot, paths, fields)
        val reviewed = call(StudioOperation.Review, buildJsonObject {
            put("json", projection.toString())
            putJsonArray("originals") { addJsonObject { put("id", snapshot.id); put("revision", snapshot.revision) } }
        }) as? JsonObject
        val ticket = reviewed?.string("ticket") ?: throw ViewerException(ViewerError.InvalidResponse)
        val records = reviewed.children("records")
        val expected = buildMap {
            paths.forEach { (slot, value) ->
                put(studioOwnerPath(slot.part, slot.episode) + "media.${slot.role.wire}", value?.let(::JsonPrimitive) ?: JsonNull)
            }
            fields.forEach { (field, value) -> put(field.path, value) }
        }
        val actual = records.singleOrNull()?.takeIf { it.string("id") == snapshot.id }?.children("changes")
            ?: throw ViewerException(ViewerError.InvalidResponse)
        val trailers = expected["trailers"] as? JsonArray
        val expectedFields = if (trailers == null) expected else expected - "trailers"
        val trailerChanges = actual.filter { it.string("path")?.startsWith("trailers[") == true }
        val remaining = if (trailers == null) actual else actual - trailerChanges.toSet()
        val received = remaining.associate { it.string("path") to it["after"] }
        if (remaining.size != expectedFields.size || received.keys != expectedFields.keys ||
            expectedFields.any { (key, value) -> normalizedWorkValue(key, value) != normalizedWorkValue(key, received[key]) } ||
            (trailers != null && !trailerReviewMatches(snapshot.document.children("trailers"), trailers, trailerChanges)))
            error("تتضمن المراجعة تغييرات خارج المسودة. لم تُطبَّق التغييرات.")
        saveReviewedWork(ticket)
        return read(snapshot.id)
    }
}

internal fun studioProjection(
    snapshot: StudioSnapshot, changes: Map<StudioSlot, String?>, fields: Map<WorkField, JsonElement> = emptyMap(),
): JsonObject {
    require(changes.isNotEmpty() || fields.isNotEmpty())
    changes.keys.forEach(snapshot::owner)
    fields.keys.forEach { it.value(snapshot) }
    val parts = (changes.keys.map { it.part } + fields.keys.map { it.part }).filterNotNull().toSet()
    val episodeParts = (changes.keys.filter { it.episode != null }.map { it.part } +
        fields.keys.filter { it.episode != null }.map { it.part }).toSet()
    fun JsonObjectBuilder.editOwner(part: String?, episode: String?) {
        fields.forEach { (field, value) ->
            if (field.part == part && field.episode == episode && !field.name.startsWith("score.")) put(field.name, value)
        }
        val scores = fields.filterKeys { it.part == part && it.episode == episode && it.name.startsWith("score.") }
        if (scores.isNotEmpty()) putJsonObject("score") { scores.forEach { (field, value) -> put(field.name.substringAfter('.'), value) } }
        // Keep the existing sort title when the original title is edited.
        if (part == null && WorkField("canonicalTitle") in fields && WorkField("sortTitle") !in fields) {
            snapshot.document["sortTitle"]?.let { put("sortTitle", it) }
        }
        media(changes, part, episode).takeIf { it.isNotEmpty() }?.let { put("media", it) }
    }
    val record = buildJsonObject {
        put("id", snapshot.id)
        editOwner(null, null)
        if (parts.isNotEmpty()) putJsonArray("installments") {
            snapshot.parts.forEach { part ->
                addJsonObject {
                    val id = part.string("id")
                    put("id", id)
                    if (id in parts) editOwner(id, null)
                    if (id in episodeParts) putJsonArray("episodes") {
                        part.children("episodes").forEach { episode -> addJsonObject {
                            val episodeId = episode.string("id")
                            put("id", episodeId)
                            editOwner(id, episodeId)
                        } }
                    }
                }
            }
        }
    }
    return buildJsonObject {
        put("schemaVersion", 1)
        putJsonArray("fields") { record.keys.filterNot { it == "id" }.forEach { add(it) } }
        putJsonArray("records") { add(record) }
    }
}

private fun media(changes: Map<StudioSlot, String?>, part: String?, episode: String?) = buildJsonObject {
    changes.forEach { (slot, value) ->
        if (slot.part == part && slot.episode == episode) put(slot.role.wire, value?.let(::JsonPrimitive) ?: JsonNull)
    }
}

private fun normalizedWorkValue(path: String, value: JsonElement?): JsonElement? {
    if (path.contains(".score.")) (value as? JsonPrimitive)?.doubleOrNull?.let { return JsonPrimitive(it) }
    val items = value as? JsonArray ?: return value
    return when (path) {
        "aliases", "genres", "tags", "tones", "countries", "planets" -> JsonArray(items.sortedBy { it.toString() })
        "credits", "relations", "externalIds" -> JsonArray(items.sortedBy { row ->
            (row as? JsonObject)?.entries?.sortedBy { it.key }?.joinToString() ?: row.toString()
        })
        else -> value
    }
}

private fun trailerReviewMatches(before: List<JsonObject>, expected: JsonArray, changes: List<JsonObject>): Boolean {
    val result = before.associateBy { it.string("id").orEmpty() }.toMutableMap()
    val originals = result.keys.toSet()
    val fieldPath = Regex("""trailers\[([^]]+)](?:\.([A-Za-z]+))?""")
    for (change in changes) {
        val path = fieldPath.matchEntire(change.string("path").orEmpty()) ?: return false
        val (_, id, field) = path.groupValues
        if (!isServerId(id)) return false
        val updated = change["after"] ?: return false
        if (field.isEmpty()) {
            if (updated == JsonNull) result.remove(id)
            else result[id] = updated as? JsonObject ?: return false
        } else {
            val row = result[id] ?: return false
            result[id] = JsonObject(row + (field to updated))
        }
    }
    fun normalized(rows: List<JsonObject>) = rows.map { row ->
        if (row.string("id") in originals) row else JsonObject(row - "id")
    }.sortedBy { it.string("position")?.toIntOrNull() }
    return normalized(result.values.toList()) == normalized(expected.filterIsInstance<JsonObject>())
}
