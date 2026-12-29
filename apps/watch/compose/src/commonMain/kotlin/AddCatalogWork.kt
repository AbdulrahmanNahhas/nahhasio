package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private enum class ImportProvider(val wire: String, val label: String, val field: String) {
    Tmdb("tmdb", "TMDB", "tmdbId"), Imdb("imdb", "IMDb", "imdbId"),
    AniList("anilist", "AniList", "anilistId"), Mal("mal", "MyAnimeList", "malId"),
}

private enum class ImportKind(val wire: String, val label: String) {
    Series("tv", "مسلسل"), Movie("movie", "فيلم"),
}

private data class WorkImportIdentifier(val provider: ImportProvider, val id: String, val kind: ImportKind)

private fun workImportIdentifier(input: String, provider: ImportProvider, kind: ImportKind): WorkImportIdentifier? {
    val value = input.trim()
    val tmdb = Regex("""https?://(?:www\.)?themoviedb\.org/(movie|tv)/([1-9][0-9]{0,9})(?:[-/?#].*)?""").matchEntire(value)
    if (tmdb != null) return WorkImportIdentifier(ImportProvider.Tmdb, tmdb.groupValues[2],
        ImportKind.entries.first { it.wire == tmdb.groupValues[1] })
    val links = mapOf(
        ImportProvider.Imdb to """https?://(?:www\.)?imdb\.com/title/(tt[0-9]{7,10})(?:[/?#].*)?""",
        ImportProvider.AniList to """https?://(?:www\.)?anilist\.co/anime/([1-9][0-9]{0,9})(?:[/?#].*)?""",
        ImportProvider.Mal to """https?://(?:www\.)?myanimelist\.net/anime/([1-9][0-9]{0,9})(?:[/?#].*)?""",
    )
    links.forEach { (source, pattern) ->
        Regex(pattern).matchEntire(value)?.let { return WorkImportIdentifier(source, it.groupValues[1], kind) }
    }
    val shape = if (provider == ImportProvider.Imdb) "tt[0-9]{7,10}" else "[1-9][0-9]{0,9}"
    return value.takeIf { Regex(shape).matches(it) }?.let { WorkImportIdentifier(provider, it, kind) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddCatalogWork(service: ArtworkStudioService, close: () -> Unit, created: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(ImportProvider.Tmdb) }
    var kind by remember { mutableStateOf(ImportKind.Series) }
    var input by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var titleAr by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var releaseStatus by remember { mutableStateOf("unknown") }
    var count by remember { mutableStateOf("") }
    var releaseTitle by remember { mutableStateOf("") }
    var animated by remember { mutableStateOf(false) }
    var includeRelease by remember { mutableStateOf(true) }
    var identifiers by remember { mutableStateOf(emptyMap<String, JsonPrimitive>()) }
    var draftRelease by remember { mutableStateOf<JsonObject?>(null) }
    var genres by remember { mutableStateOf(emptyList<String>()) }
    var tags by remember { mutableStateOf(emptyList<String>()) }
    var picker by remember { mutableStateOf<String?>(null) }
    var imported by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf<Pair<JsonObject, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmClose by remember { mutableStateOf(false) }
    fun leave() {
        if (busy) return
        if (title.isNotBlank() || titleAr.isNotBlank() || summary.isNotBlank() || identifiers.isNotEmpty()) confirmClose = true
        else close()
    }
    fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch { try { runStudio({ error = it }, block) } finally { busy = false } }
    }
    val identifier = workImportIdentifier(input, provider, kind)
    val invalidYear = year.isNotBlank() && year.toIntOrNull() !in 1800..2200
    val invalidCount = includeRelease && kind == ImportKind.Series && count.isNotBlank() && count.toIntOrNull() !in 1..500
    val invalidDate = includeRelease && date.isNotBlank() && runCatching { kotlinx.datetime.LocalDate.parse(date) }.isFailure
    fun draft() = buildJsonObject {
        put("canonicalTitle", title.trim())
        put("titleAr", titleAr.trim().takeIf(String::isNotBlank))
        put("summary", summary.trim())
        put("format", if (animated) "animated" else "live-action")
        put("isPrivate", true)
        put("workflowStatus", "draft")
        put("releaseYear", year.toIntOrNull())
        identifiers.forEach { (name, value) ->
            if (animated || name !in setOf("anilistId", "malId")) put(name, value)
        }
        identifier?.takeUnless { imported || it.provider in setOf(ImportProvider.AniList, ImportProvider.Mal) && !animated }?.let {
            put(it.provider.field, if (it.provider == ImportProvider.Imdb) JsonPrimitive(it.id) else JsonPrimitive(it.id.toLong()))
        }
        put("genres", JsonArray(genres.sorted().map(::JsonPrimitive)))
        put("tags", JsonArray(tags.sorted().map(::JsonPrimitive)))
        if (includeRelease) putJsonArray("installments") {
            addJsonObject {
                put("kind", if (kind == ImportKind.Series) "season" else "movie")
                put("title", releaseTitle.trim().ifBlank { if (kind == ImportKind.Series) "الموسم الأول" else titleAr.trim().ifBlank { title.trim() } })
                put("releaseDate", date.trim().takeIf(String::isNotBlank))
                put("status", releaseStatus)
                draftRelease?.get("runtimeMinutes")?.let { put("runtimeMinutes", it) }
                val episodes = if (kind == ImportKind.Series) count.toIntOrNull() ?: 0 else 0
                if (episodes > 0) putJsonArray("episodes") { (1..episodes).forEach { addJsonObject { put("number", it) } } }
            }
        }
    }

    ViewerPanelDialog(::leave, Modifier.widthIn(max = 780.dp).fillMaxWidth(.96f).fillMaxHeight(.94f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("إضافة عمل", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            WorkIconButton("إغلاق", ViewerGlyph.Close, ::leave, enabled = !busy)
        }
        error?.let { SourceNotice(it, error = true) }
        if (busy) SourceNotice("جارٍ معالجة الطلب…", busy = true)
        val reviewed = review
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (reviewed == null) {
                Text("ابدأ بمعرّف أو رابط، أو أدخل البيانات يدويًا. يُنشأ العمل بصفة مسودة خاصة.",
                    color = Design.current.colors.muted, style = MaterialTheme.typography.bodyMedium)
                ViewerField(input, { input = it.take(300); imported = false }, Modifier.fillMaxWidth(),
                    label = "رابط المصدر أو معرّفه", enabled = !busy, style = ViewerFieldStyle.Editor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.Bottom) {
                    ViewerLabeledChoice("المزوّد", provider, ImportProvider.entries, ImportProvider::label,
                        Modifier.width(164.dp), enabled = !busy) {
                        provider = it
                        imported = false
                    }
                    ViewerLabeledChoice("نوع الإصدار", kind, ImportKind.entries, ImportKind::label, Modifier.width(138.dp), enabled = !busy) { kind = it }
                    WorkButton("اجلب البيانات", ViewerGlyph.Download, {
                        val source = identifier ?: return@WorkButton
                        task {
                            val result = service.call(StudioOperation.WorkImport, buildJsonObject {
                                put("provider", source.provider.wire)
                                put("id", source.id)
                                put("kind", source.kind.wire)
                            }) as? JsonObject ?: throw ViewerException(ViewerError.InvalidResponse)
                            val doc = result["document"] as? JsonObject ?: throw ViewerException(ViewerError.InvalidResponse)
                            val original = doc.string("canonicalTitle") ?: throw ViewerException(ViewerError.InvalidResponse)
                            title = original
                            titleAr = doc.string("titleAr").orEmpty()
                            summary = doc.string("summary").orEmpty()
                            year = doc.string("releaseYear").orEmpty()
                            animated = doc.string("format") == "animated"
                            draftRelease = doc.children("installments").firstOrNull()
                            kind = if (draftRelease?.string("kind") == "movie") ImportKind.Movie else ImportKind.Series
                            releaseTitle = if (kind == ImportKind.Movie) draftRelease?.string("title").orEmpty() else ""
                            date = draftRelease?.string("releaseDate").orEmpty()
                            releaseStatus = draftRelease?.string("status")?.takeIf { it in releaseStatuses } ?: "unknown"
                            count = doc.string("episodeCount")?.toIntOrNull()?.takeIf { it in 1..500 }?.toString().orEmpty()
                            // Provider genres are suggestions; keep only entries present in this catalog's vocabulary.
                            val labels = (result["genres"] as? JsonArray).orEmpty().filterIsInstance<JsonPrimitive>()
                                .map { it.content.lowercase() }.toSet()
                            identifiers = doc.filterKeys { key -> ImportProvider.entries.any { it.field == key } }
                                .mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeUnless { it is JsonNull }?.let { key to it } }.toMap()
                            imported = true
                            runStudio({}) {
                                val groups = service.call(StudioOperation.Vocabulary, buildJsonObject {
                                    putJsonArray("tables") { add("genres") }
                                }) as? JsonArray
                                genres = (groups?.singleOrNull() as? JsonObject)?.children("options").orEmpty()
                                    .filter { it.string("value")?.replace('-', ' ')?.lowercase() in labels || it.string("label")?.lowercase() in labels }
                                    .mapNotNull { it.string("value") }.distinct()
                            }
                        }
                    }, enabled = !busy && identifier != null, filled = true)
                }
                ViewerField(title, { title = it.take(350) }, Modifier.fillMaxWidth(), label = "العنوان الأصلي", enabled = !busy, style = ViewerFieldStyle.Editor)
                ViewerField(titleAr, { titleAr = it.take(350) }, Modifier.fillMaxWidth(), label = "العنوان العربي", enabled = !busy, style = ViewerFieldStyle.Editor)
                ViewerField(summary, { summary = it.take(20000) }, Modifier.fillMaxWidth(), label = "الملخص (يمكن تحريره أو ترجمته)",
                    enabled = !busy, style = ViewerFieldStyle.Editor, singleLine = false, minLines = 2, maxLines = 5)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ViewerField(year, { year = it.take(4) }, Modifier.width(126.dp), label = "السنة", enabled = !busy, style = ViewerFieldStyle.Editor,
                        error = "سنة غير صالحة".takeIf { invalidYear })
                    ViewerLabeledChoice("الصيغة", animated, listOf(false, true), { if (it) "رسوم متحركة" else "تمثيل حي" },
                        Modifier.width(165.dp), enabled = !busy) { animated = it }
                }
                listOf("genres" to genres, "tags" to tags).forEach { (key, values) ->
                    val label = workFieldLabels.getValue(key)
                    WorkSectionLink(label, ViewerGlyph.Browse, !busy) { picker = key }
                    if (values.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        values.forEach { value -> ViewerChip(true, {
                            if (key == "genres") genres = genres - value else tags = tags - value
                        }, { Text(value) }, enabled = !busy) }
                    }
                }
                ViewerChip(includeRelease, { includeRelease = !includeRelease }, { Text("أضف إصدارًا للبدء") }, enabled = !busy)
                if (includeRelease) {
                    ViewerField(releaseTitle, { releaseTitle = it.take(300) }, Modifier.fillMaxWidth(), label = "اسم الإصدار", enabled = !busy,
                        style = ViewerFieldStyle.Editor)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViewerLabeledChoice("حالة الإصدار", releaseStatus, releaseStatuses.keys.toList(), releaseStatuses::getValue,
                            Modifier.width(152.dp), enabled = !busy) { releaseStatus = it }
                        ViewerField(date, { date = it.take(10) }, Modifier.width(175.dp), label = "تاريخ الإصدار", placeholder = "YYYY-MM-DD",
                            enabled = !busy, style = ViewerFieldStyle.Editor, error = "تاريخ غير صالح".takeIf { invalidDate })
                        if (kind == ImportKind.Series) ViewerField(count, { count = it.take(3) }, Modifier.width(140.dp), label = "عدد الحلقات",
                            enabled = !busy, style = ViewerFieldStyle.Editor, error = "من 1 إلى 500".takeIf { invalidCount })
                    }
                }
            } else {
                val doc = reviewed.first
                Text("مراجعة العمل الجديد", style = MaterialTheme.typography.titleMedium)
                Text(doc.string("titleAr") ?: doc.string("canonicalTitle").orEmpty(), style = MaterialTheme.typography.titleLarge)
                Text("مسودة خاصة · ${if (doc["format"] == JsonPrimitive("animated")) "رسوم متحركة" else "تمثيل حي"}")
                doc.string("summary")?.takeIf(String::isNotBlank)?.let { Text(it) }
                ImportProvider.entries.forEach { source -> doc.string(source.field)?.let { Text("⁦${source.label}: $it⁩") } }
                doc.children("installments").forEach { release ->
                    val details = listOfNotNull(
                        release.string("title"),
                        releaseStatuses[release.string("status")],
                        release.string("releaseDate"),
                        "${release.children("episodes").size} حلقة".takeIf { release.string("kind") == "season" },
                    )
                    Text(details.joinToString(" · "))
                }
                Text("فحص الخادم التكرار. راجع البيانات قبل إنشاء المسودة.", color = Design.current.colors.muted)
            }
        }
        if (reviewed == null) WorkButton("راجع الإضافة", ViewerGlyph.Check, {
            task {
                val document = draft()
                val response = service.call(StudioOperation.Create, buildJsonObject { put("json", document.toString()) }) as? JsonObject
                val ticket = response?.string("ticket") ?: throw ViewerException(ViewerError.InvalidResponse)
                review = document to ticket
            }
        }, primary = true, compact = true, enabled = !busy && title.isNotBlank() && !invalidYear && !invalidCount && !invalidDate)
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkButton("العودة للتحرير", ViewerGlyph.Back, { review = null }, enabled = !busy, filled = true)
            WorkButton("أنشئ المسودة", ViewerGlyph.Check, {
                task {
                    val response = service.call(StudioOperation.Save, buildJsonObject { put("ticket", reviewed.second) }) as? JsonObject
                    val id = response?.string("createdId")?.takeIf(::isServerId) ?: throw ViewerException(ViewerError.InvalidResponse)
                    created(id)
                }
            }, primary = true, compact = true, enabled = !busy)
        }
    }
    picker?.let { group ->
        WorkReferencePicker(service, group, workFieldLabels.getValue(group), { picker = null }) { row ->
            row.string("slug")?.let {
                if (group == "genres") genres = (genres + it).distinct() else tags = (tags + it).distinct()
            }
            picker = null
        }
    }
    if (confirmClose) ViewerConfirmation("تجاهل العمل الجديد؟", "تجاهل", ViewerGlyph.Close, false,
        dismiss = { confirmClose = false }, confirm = close) { Text("لن تُضاف المسودة إلى الفهرس.") }
}
