package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

internal val editorialLabels = mapOf(
    "sortTitle" to "عنوان الفرز", "releaseYear" to "سنة الإصدار", "releaseDate" to "تاريخ الإصدار (YYYY-MM-DD)",
    "runtimeMinutes" to "المدّة بالدقائق", "status" to "حالة الإصدار", "languages" to "اللغات الأصلية",
    "dubLanguages" to "لغات الدبلجة", "dubbingNotes" to "ملاحظات الدبلجة", "aliases" to "العناوين البديلة",
    "trivia" to "معلومات إضافية", "qualityScore" to "درجة الجودة", "age" to "الفئة العمرية",
    "audience" to "الجمهور", "sexualityRisk" to "المحتوى الجنسي", "behavioralRisk" to "السلوكيات",
    "theologyRisk" to "المحتوى العقدي", "contentWarnings" to "تحذيرات المحتوى", "analysisNotes" to "ملاحظات التحليل",
    "curatorNotes" to "ملاحظات الفهرسة", "credits" to "طاقم العمل", "relations" to "أعمال مرتبطة",
    "tones" to "الأجواء", "countries" to "بلدان الإنتاج", "planets" to "الكوكب", "trailers" to "المقاطع",
    "score.story" to "القصة", "score.characters" to "الشخصيات", "score.depth" to "العمق",
    "score.worldBuilding" to "بناء العالم", "score.originality" to "الأصالة", "score.craft" to "الإتقان",
)

internal val workAudiences = mapOf("general" to "عام", "teen" to "يافعون", "young-adult" to "شباب", "adult" to "بالغون")
internal val workAges = listOf("all", "7+", "10+", "13+", "16+", "18+").associateWith { if (it == "all") "كل الأعمار" else "⁦$it⁩" }
internal val workRisks = mapOf("none" to "لا يوجد", "low" to "منخفض", "medium" to "متوسط", "high" to "مرتفع")
internal val releaseStatuses = mapOf("unknown" to "غير محدّد", "announced" to "مُعلن", "airing" to "قيد العرض", "completed" to "مكتمل")
private val relationKinds = mapOf("related" to "مرتبط", "sequel" to "تكملة", "adaptation" to "اقتباس",
    "spin-off" to "عمل مشتق", "side-story" to "قصة جانبية", "compilation" to "تجميعي", "alternative" to "بديل")

private enum class EditorialArea(val label: String) {
    Release("الإصدار والدبلجة"), Ratings("التقييم والمحتوى"), Connections("الطاقم والعلاقات"), Extras("إضافات"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkEditorialFields(
    doc: StudioSnapshot, service: ArtworkStudioService, fields: Map<WorkField, JsonElement>,
    busy: Boolean, change: (WorkField, JsonElement) -> Unit,
) {
    var area by remember { mutableStateOf(EditorialArea.Release) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            ViewerTabs(EditorialArea.entries, area, EditorialArea::label, compact = maxWidth < 560.dp) { area = it }
        }
        when (area) {
            EditorialArea.Release -> ViewerPagePanel(Modifier.fillMaxWidth()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.widthIn(max = 180.dp)) {
                        WorkEditorText(doc, WorkField("releaseYear"), fields, busy, change, nullable = true, numeric = true, ltr = true)
                    }
                    Box(Modifier.widthIn(max = 380.dp)) {
                        WorkEditorText(doc, WorkField("sortTitle"), fields, busy, change)
                    }
                }
                WorkLineList(doc, WorkField("aliases"), fields, busy, change)
                WorkLineList(doc, WorkField("languages"), fields, busy, change, languageCodes = true)
                WorkLineList(doc, WorkField("dubLanguages"), fields, busy, change, languageCodes = true)
                WorkEditorText(doc, WorkField("dubbingNotes"), fields, busy, change, multiline = true)
            }
            EditorialArea.Ratings -> ViewerPagePanel(Modifier.fillMaxWidth()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkEnumField(doc, WorkField("audience"), workAudiences, fields, busy, change)
                    WorkEnumField(doc, WorkField("age"), workAges, fields, busy, change)
                    listOf("sexualityRisk", "behavioralRisk", "theologyRisk").forEach {
                        WorkEnumField(doc, WorkField(it), workRisks, fields, busy, change)
                    }
                    Box(Modifier.widthIn(max = 170.dp)) {
                        WorkEditorText(doc, WorkField("qualityScore"), fields, busy, change, numeric = true, ltr = true)
                    }
                }
                WorkEditorText(doc, WorkField("contentWarnings"), fields, busy, change, nullable = true, multiline = true)
                WorkEditorText(doc, WorkField("analysisNotes"), fields, busy, change, nullable = true, multiline = true)
                WorkEditorText(doc, WorkField("curatorNotes"), fields, busy, change, multiline = true)
            }
            EditorialArea.Connections -> {
                WorkConnectionList("credits", service, doc, fields, busy, change)
                WorkConnectionList("relations", service, doc, fields, busy, change)
            }
            EditorialArea.Extras -> ViewerPagePanel(Modifier.fillMaxWidth()) {
                WorkLineList(doc, WorkField("trivia"), fields, busy, change)
                listOf("tones", "countries", "planets").forEach { kind ->
                    WorkTaxonomyField(kind, doc, service, fields, busy, change)
                }
                WorkTrailers(doc, fields, busy, change)
            }
        }
    }
}

@Composable
internal fun WorkEnumField(
    doc: StudioSnapshot, field: WorkField, options: Map<String, String>, fields: Map<WorkField, JsonElement>,
    busy: Boolean, change: (WorkField, JsonElement) -> Unit, inherit: Boolean = false,
) {
    val value = ((fields[field] ?: field.value(doc)) as? JsonPrimitive)?.contentOrNull
    val choices = (if (inherit) listOf(null) else emptyList()) + options.keys
    ViewerLabeledChoice(workFieldLabels[field.name.removeSuffix("Override")] ?: field.name, value, choices, {
        if (it == null) "من العمل" else options[it] ?: it
    }, Modifier.width(166.dp), enabled = !busy) {
        change(field, it?.let(::JsonPrimitive) ?: JsonNull)
    }
}

@Composable
internal fun WorkLineList(
    doc: StudioSnapshot, field: WorkField, fields: Map<WorkField, JsonElement>, busy: Boolean,
    change: (WorkField, JsonElement) -> Unit, languageCodes: Boolean = false,
) {
    var text by remember(doc.revision, field) {
        mutableStateOf(((fields[field] ?: field.value(doc)) as? JsonArray).orEmpty().joinToString(
            if (languageCodes) ", " else "\n",
        ) { (it as JsonPrimitive).content })
    }
    ViewerField(text, { entered ->
        text = entered
        val entries = if (languageCodes) entered.split(',', '،', '\n', ' ') else entered.lines()
        val values = entries.map(String::trim).filter(String::isNotEmpty).distinct()
        change(field, JsonArray((if (field.name == "aliases") values.sorted() else values).map(::JsonPrimitive)))
    }, Modifier.fillMaxWidth(), label = workFieldLabels[field.name],
        placeholder = if (languageCodes) "ar, en, ja" else "عنصر في كل سطر",
        singleLine = languageCodes, minLines = if (languageCodes) 1 else 2, maxLines = if (languageCodes) 1 else 5,
        enabled = !busy, style = ViewerFieldStyle.Editor,
        error = fields[field]?.let { workFieldError(field, it) })
}

@Composable
private fun WorkTaxonomyField(
    kind: String, doc: StudioSnapshot, service: ArtworkStudioService,
    fields: Map<WorkField, JsonElement>, busy: Boolean, change: (WorkField, JsonElement) -> Unit,
) {
    val field = WorkField(kind)
    val existing = ((fields[field] ?: field.value(doc)) as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }
    var choose by remember(kind) { mutableStateOf(false) }
    WorkSectionLink("${workFieldLabels.getValue(kind)} · ${existing.size}", ViewerGlyph.Browse, !busy) { choose = true }
    if (choose) {
        WorkReferencePicker(service, kind, workFieldLabels.getValue(kind), { choose = false }) { row ->
            val slug = row.string("slug").orEmpty()
            if (slug.isNotBlank()) {
                val next = if (kind == "planets") listOf(slug) else (existing + slug).distinct().sorted()
                change(field, JsonArray(next.map(::JsonPrimitive)))
                choose = false
            }
        }
    }
    existing.forEach { slug ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⁨$slug⁩", Modifier.weight(1f))
            WorkIconButton("إزالة $slug", ViewerGlyph.Close, {
                change(field, JsonArray((existing - slug).map(::JsonPrimitive)))
            }, enabled = !busy)
        }
    }
}

@Composable
private fun WorkConnectionList(
    name: String, service: ArtworkStudioService, doc: StudioSnapshot, fields: Map<WorkField, JsonElement>,
    busy: Boolean, change: (WorkField, JsonElement) -> Unit,
) {
    val field = WorkField(name)
    val rows = ((fields[field] ?: field.value(doc)) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    val credits = name == "credits"
    var edit by remember(name) { mutableStateOf<Int?>(null) }
    ViewerPagePanel(Modifier.fillMaxWidth()) {
        Text(workFieldLabels.getValue(name), style = MaterialTheme.typography.titleMedium)
        rows.forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val title = row.string(if (credits) "entity" else "target").orEmpty()
                val kind = row.string(if (credits) "role" else "kind").orEmpty()
                Text("$title · ${if (credits) kind else relationKinds[kind] ?: kind}", Modifier.weight(1f))
                WorkIconButton("تحرير $title", ViewerGlyph.Settings, { edit = index }, enabled = !busy)
                WorkIconButton("إزالة $title", ViewerGlyph.Close, {
                    change(field, JsonArray(rows.filterIndexed { rowIndex, _ -> rowIndex != index }))
                }, enabled = !busy)
            }
        }
        WorkButton(if (credits) "أضف مساهمة" else "اربط عملاً", ViewerGlyph.Plus, { edit = rows.size }, enabled = !busy, filled = true)
    }
    edit?.let { index ->
        val original = rows.getOrNull(index)
        WorkConnectionDialog(credits, service, doc, original, { edit = null }) { updated ->
            val others = rows.filterIndexed { rowIndex, _ -> rowIndex != index }
            val key = if (credits) "entity" else "target"
            val type = if (credits) "role" else "kind"
            if (others.none { it.string(key) == updated.string(key) && it.string(type) == updated.string(type) }) {
                val next = rows.toMutableList()
                if (original != null) next[index] = updated else next.add(if (credits) buildJsonObject {
                    updated.forEach { (key, value) -> put(key, value) }
                    put("position", (rows.mapNotNull { it.string("position")?.toLongOrNull() }.maxOrNull() ?: -1) + 1)
                } else updated)
                change(field, JsonArray(next))
                edit = null
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkConnectionDialog(
    credits: Boolean, service: ArtworkStudioService, doc: StudioSnapshot, initial: JsonObject?,
    close: () -> Unit, save: (JsonObject) -> Unit,
) {
    val key = if (credits) "entity" else "target"
    val kindKey = if (credits) "role" else "kind"
    var name by remember { mutableStateOf(initial?.string(key).orEmpty()) }
    var kind by remember { mutableStateOf(initial?.string(kindKey) ?: if (credits) "" else "related") }
    var kindLabel by remember { mutableStateOf(kind) }
    var entityKind by remember { mutableStateOf<String?>(null) }
    var primary by remember { mutableStateOf(initial?.get("isPrimary") == JsonPrimitive(true)) }
    var note by remember { mutableStateOf(initial?.string("notes").orEmpty()) }
    var languages by remember { mutableStateOf((initial?.get("languages") as? JsonArray).orEmpty().joinToString(", ") { (it as JsonPrimitive).content }) }
    var table by remember { mutableStateOf<String?>(null) }
    val codes = languages.split(',', '،', ' ').filter(String::isNotBlank).distinct()
    ViewerPanelDialog(close, Modifier.widthIn(max = 520.dp).fillMaxWidth(.94f)) {
        Text(if (credits) "مساهمة في العمل" else "علاقة بين عملين", style = MaterialTheme.typography.titleLarge)
        if (credits) WorkSectionLink(kindLabel.ifBlank { "اختر الدور" }, ViewerGlyph.People) { table = "roles" }
        else ViewerLabeledChoice("نوع العلاقة", kind, relationKinds.keys.toList(), { relationKinds[it].orEmpty() }) { kind = it }
        WorkSectionLink(name.ifBlank { if (credits) "اختر صانعًا أو استوديو" else "اختر العمل المرتبط" }, ViewerGlyph.Search) {
            table = if (credits) "entities" else "titles"
        }
        if (credits) {
            ViewerChip(primary, { primary = !primary }, { Text("مساهمة رئيسية") })
            ViewerField(languages, { languages = it }, Modifier.fillMaxWidth(), label = "لغات المساهمة", placeholder = "ar, ja", style = ViewerFieldStyle.Editor)
        } else ViewerField(note, { note = it }, Modifier.fillMaxWidth(), label = "ملاحظات", style = ViewerFieldStyle.Editor)
        WorkButton("تمّ", ViewerGlyph.Check, {
            save(buildJsonObject {
                initial?.forEach { (field, value) -> put(field, value) }
                put(key, name)
                put(kindKey, kind)
                if (credits) {
                    put("isPrimary", primary)
                    put("languages", JsonArray(codes.map(::JsonPrimitive)))
                } else put("notes", note)
            })
        }, enabled = name.isNotBlank() && kind.isNotBlank() && codes.size <= 30 && codes.all(workLanguageCode::matches), filled = true)
    }
    table?.let { source ->
        WorkReferencePicker(service, source, "اختر من الفهرس", { table = null }, exclude = if (source == "titles") doc.id else null,
            entityKind = entityKind.takeIf { source == "entities" }) { row ->
            if (source == "roles") {
                kind = row.string("slug").orEmpty()
                kindLabel = referenceLabel(row)
                val next = row.string("entity_kind")
                if (entityKind != null && entityKind != next) name = ""
                entityKind = next
            } else name = row.string(if (source == "titles") "canonical_title" else "name").orEmpty()
            table = null
        }
    }
}

private fun referenceLabel(row: JsonObject): String =
    listOf("title_ar", "label_ar", "name_ar", "name", "canonical_title", "label_en", "slug")
        .firstNotNullOfOrNull { row.string(it)?.takeIf(String::isNotBlank) }.orEmpty()

@Composable
internal fun WorkReferencePicker(
    service: ArtworkStudioService, table: String, title: String, close: () -> Unit, exclude: String? = null,
    entityKind: String? = null,
    select: (JsonObject) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var offset by remember { mutableIntStateOf(0) }
    var result by remember(query, offset) { mutableStateOf<JsonObject?>(null) }
    var error by remember(query, offset) { mutableStateOf<String?>(null) }
    LaunchedEffect(query, offset) {
        delay(150)
        runStudio({ error = it }) {
            result = service.call(StudioOperation.Refs, buildJsonObject {
                put("table", table)
                put("search", query.trim())
                put("offset", offset)
                entityKind?.let { putJsonObject("filters") { put("entity_kind", it) } }
            }) as? JsonObject ?: throw ViewerException(ViewerError.InvalidResponse)
        }
    }
    ViewerPanelDialog(close, Modifier.widthIn(max = 560.dp).fillMaxWidth(.94f).fillMaxHeight(.82f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            WorkIconButton("إغلاق", ViewerGlyph.Close, close)
        }
        ViewerCatalogSearch(query, { query = it.take(200); offset = 0 }, remember { FocusRequester() }, {}, Modifier.fillMaxWidth())
        val rows = result?.children("rows").orEmpty().filterNot { exclude != null && it.string("id") == exclude }
        when {
            error != null -> SourceNotice(error.orEmpty(), error = true)
            result == null -> SourceNotice("جارٍ تحميل النتائج…", busy = true)
            rows.isEmpty() -> SourceNotice("لا توجد نتائج مطابقة.")
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(rows, key = { it.string("id") ?: it.toString() }) { row ->
                WorkSectionLink(referenceLabel(row), ViewerGlyph.Forward) { select(row) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkIconButton("السابق", ViewerGlyph.Back, { offset -= 50 }, enabled = offset > 0)
            WorkIconButton("التالي", ViewerGlyph.Forward, { offset += 50 },
                enabled = offset + 50 < (result?.string("total")?.toIntOrNull() ?: 0))
        }
    }
}

@Composable
private fun WorkTrailers(
    doc: StudioSnapshot, fields: Map<WorkField, JsonElement>, busy: Boolean, change: (WorkField, JsonElement) -> Unit,
) {
    val field = WorkField("trailers")
    val rows = ((fields[field] ?: field.value(doc)) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    var id by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    ViewerFieldLabel("المقاطع والملحقات")
    rows.forEach { row ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(row.string("title")?.takeIf(String::isNotBlank) ?: row.string("youtubeVideoId").orEmpty(), Modifier.weight(1f))
            WorkIconButton("إزالة المقطع", ViewerGlyph.Close, { change(field, JsonArray(rows - row)) }, enabled = !busy)
        }
    }
    ViewerField(id, { id = it.take(11) }, Modifier.fillMaxWidth(), label = "معرّف فيديو YouTube", enabled = !busy, style = ViewerFieldStyle.Editor)
    ViewerField(title, { title = it.take(300) }, Modifier.fillMaxWidth(), label = "عنوان المقطع", enabled = !busy, style = ViewerFieldStyle.Editor)
    WorkButton("أضف المقطع", ViewerGlyph.Plus, {
        val added = buildJsonObject {
            put("youtubeVideoId", id)
            put("title", title)
            put("language", JsonNull)
            put("isPrimary", rows.isEmpty())
            put("position", (rows.mapNotNull { it.string("position")?.toIntOrNull() }.maxOrNull() ?: -1) + 1)
        }
        change(field, JsonArray(rows + added))
        id = ""
        title = ""
    }, enabled = !busy && rows.size < 30 && Regex("[A-Za-z0-9_-]{11}").matches(id) && rows.none { it.string("youtubeVideoId") == id }, filled = true)
}
