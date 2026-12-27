package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.FacetGroup
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.ui.*
import kotlinx.serialization.json.*

internal enum class WorkEditorPage(val label: String) {
    Details("البيانات"), References("المعرّفات"), Artwork("الصور"), Episodes("الحلقات"), Media("الفيديو"), Editorial("التحرير"),
}

internal val workLanguageCode = Regex("^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$")

internal val workFieldLabels = editorialLabels + mapOf(
    "canonicalTitle" to "العنوان الأصلي", "titleAr" to "العنوان العربي", "summary" to "الملخص",
    "isPrivate" to "الظهور", "workflowStatus" to "حالة التحرير", "format" to "صيغة العمل", "title" to "العنوان",
    "tmdbId" to "TMDB", "imdbId" to "IMDb", "anilistId" to "AniList", "malId" to "MyAnimeList",
    "genres" to "الأنواع الفنية", "tags" to "الوسوم", "playbackPolicy" to "مصادر التشغيل",
)

internal fun workFieldDisplay(name: String, value: JsonElement): String = when {
    value == JsonNull -> "—"
    value is JsonArray -> value.joinToString("، ") { item ->
        when (item) {
            is JsonObject -> listOfNotNull(item.string("entity"), item.string("role"), item.string("target"),
                item.string("kind"), item.string("title")?.takeIf(String::isNotBlank) ?: item.string("youtubeVideoId")).joinToString(" · ")
            is JsonPrimitive -> item.content
            else -> ""
        }
    }.ifBlank { "—" }
    name.removeSuffix("Override") == "age" -> workAges[(value as? JsonPrimitive)?.content] ?: "—"
    name.removeSuffix("Override") == "audience" -> workAudiences[(value as? JsonPrimitive)?.content] ?: "—"
    name.removeSuffix("Override") in setOf("sexualityRisk", "behavioralRisk", "theologyRisk") ->
        workRisks[(value as? JsonPrimitive)?.content] ?: "—"
    name == "status" -> releaseStatuses[(value as? JsonPrimitive)?.content] ?: "—"
    name == "isPrivate" -> if (value == JsonPrimitive(true)) "خاص" else "عام"
    name == "workflowStatus" -> EditorialState.entries.firstOrNull { it.wire == (value as? JsonPrimitive)?.content }?.label
        ?: (value as? JsonPrimitive)?.content.orEmpty()
    name == "playbackPolicy" -> WorkPlaybackPolicy.entries.firstOrNull { it.wire == (value as? JsonPrimitive)?.content }?.label ?: "—"
    name == "format" -> if (value == JsonPrimitive("animated")) "رسوم متحركة" else "تمثيل حي"
    else -> (value as? JsonPrimitive)?.content.orEmpty().ifBlank { "—" }
}

internal fun workFieldError(field: WorkField, value: JsonElement): String? = when (field.name) {
    "canonicalTitle" -> "العنوان الأصلي مطلوب.".takeIf { (value as? JsonPrimitive)?.content.isNullOrBlank() }
    "title" -> "عنوان الإصدار مطلوب.".takeIf { field.part != null && field.episode == null && (value as? JsonPrimitive)?.contentOrNull.isNullOrBlank() }
    "releaseYear" -> "أدخل سنة بين 1800 و2200.".takeIf { value != JsonNull && (value as? JsonPrimitive)?.intOrNull !in 1800..2200 }
    "runtimeMinutes", "qualityScore" -> "أدخل عددًا صحيحًا غير سالب.".takeIf {
        value != JsonNull && (value as? JsonPrimitive)?.intOrNull?.let { it >= 0 } != true
    }
    "releaseDate" -> "اكتب تاريخًا صالحًا بصيغة YYYY-MM-DD.".takeIf {
        value != JsonNull && runCatching { kotlinx.datetime.LocalDate.parse((value as JsonPrimitive).content) }.isFailure
    }
    "languages", "dubLanguages" -> "أدخل رموز لغات صالحة (مثل ar وen).".takeIf {
        value is JsonArray && (value.size > 30 || value.any { !workLanguageCode.matches((it as JsonPrimitive).content) })
    }
    in editorialLabels.keys.filter { it.startsWith("score.") } -> "أدخل درجة بين 0 و10.".takeIf {
        value != JsonNull && (value as? JsonPrimitive)?.doubleOrNull?.let { it in 0.0..10.0 && !value.isString } != true
    }
    "tmdbId", "anilistId", "malId" -> "أدخل معرّفًا رقميًا موجبًا.".takeIf {
        value != JsonNull && ((value as? JsonPrimitive)?.longOrNull ?: 0L) !in 1..9007199254740991L
    }
    "imdbId" -> "أدخل معرّف IMDb مثل ⁦tt1234567⁩.".takeIf {
        value != JsonNull && !Regex("tt[0-9]{7,10}").matches((value as? JsonPrimitive)?.content.orEmpty())
    }
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkEditorDetails(
    doc: StudioSnapshot, detail: WorkDetail, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?,
    service: ArtworkStudioService, artwork: StudioDraft?, fields: Map<WorkField, JsonElement>,
    busy: Boolean, change: (WorkField, JsonElement) -> Unit, openArt: () -> Unit,
) {
    var vocabulary by remember { mutableStateOf<String?>(null) }
    val poster by rememberCatalogBitmap(detail.poster, 640, model, decode)
    val staged = studioDraftPreview(artwork, null, service, model, decode, false)
    val title = ((fields[WorkField("titleAr")] ?: doc.document["titleAr"]) as? JsonPrimitive)
        ?.contentOrNull?.takeIf(String::isNotBlank)
        ?: ((fields[WorkField("canonicalTitle")] ?: doc.document["canonicalTitle"]) as? JsonPrimitive)?.content.orEmpty()
    val preview: @Composable (Modifier, Boolean) -> Unit = { modifier, narrow ->
        ViewerPagePanel(modifier) {
            if (narrow) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StudioImage(StudioRole.Poster, staged ?: poster, Modifier.width(54.dp), fit = true)
                WorkPreviewCaption(title, fields, doc, busy, openArt, Modifier.weight(1f))
            } else {
                StudioImage(StudioRole.Poster, staged ?: poster, Modifier.fillMaxWidth(), fit = true)
                WorkPreviewCaption(title, fields, doc, busy, openArt)
            }
        }
    }
    val form: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ViewerPagePanel(Modifier.fillMaxWidth()) {
                Text("الهوية والبيانات", style = MaterialTheme.typography.titleMedium)
                val privacy = (fields[WorkField("isPrivate")] ?: WorkField("isPrivate").value(doc)) == JsonPrimitive(true)
                val workflow = fields[WorkField("workflowStatus")] ?: WorkField("workflowStatus").value(doc)
                val options = EditorialState.entries.filter { it.wire != null }
                val current = options.firstOrNull { JsonPrimitive(it.wire) == workflow }
                val format = fields[WorkField("format")] ?: WorkField("format").value(doc)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ViewerLabeledChoice("الظهور", privacy, listOf(true, false), { if (it) "خاص" else "عام" },
                        Modifier.width(124.dp), enabled = !busy) {
                        change(WorkField("isPrivate"), JsonPrimitive(it))
                    }
                    if (current != null) ViewerLabeledChoice("حالة التحرير", current, options, { it.label },
                        Modifier.width(146.dp), enabled = !busy) {
                        change(WorkField("workflowStatus"), JsonPrimitive(it.wire))
                    }
                    ViewerLabeledChoice("صيغة العمل", format, listOf(JsonPrimitive("animated"), JsonPrimitive("live-action")),
                        { workFieldDisplay("format", it) }, Modifier.width(150.dp), enabled = !busy) {
                        change(WorkField("format"), it)
                    }
                }
                WorkEditorText(doc, WorkField("titleAr"), fields, busy, change, nullable = true)
                WorkEditorText(doc, WorkField("canonicalTitle"), fields, busy, change, ltr = true)
                WorkEditorText(doc, WorkField("summary"), fields, busy, change, multiline = true)
            }
            ViewerPagePanel(Modifier.fillMaxWidth()) {
                Text("التصنيف", style = MaterialTheme.typography.titleMedium)
                listOf("genres" to detail.genres, "tags" to detail.tags).forEach { (name, stored) ->
                    val labels = stored.associate { it.slug to if (name == "genres") it.workGenreLabel() else it.labelAr.ifBlank { it.labelEn } }
                    val field = WorkField(name)
                    val values = (fields[field] ?: field.value(doc)) as? JsonArray
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            ViewerFieldLabel(workFieldLabels.getValue(name))
                            Text(values.orEmpty().joinToString("، ") { value ->
                                val slug = (value as JsonPrimitive).content
                                labels[slug] ?: slug
                            }.ifBlank { "لم يُحدّد" }, style = MaterialTheme.typography.bodyMedium)
                        }
                        WorkIconButton("تعديل ${workFieldLabels.getValue(name)}", ViewerGlyph.Settings,
                            { vocabulary = name }, enabled = !busy)
                    }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val previewWidth = (maxWidth * .19f).coerceIn(198.dp, 258.dp)
        if (maxWidth >= 740.dp) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            preview(Modifier.width(previewWidth), false)
            form(Modifier.weight(1f))
        } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            preview(Modifier.fillMaxWidth(), true)
            form(Modifier.fillMaxWidth())
        }
    }
    vocabulary?.let { kind ->
        ViewerPanelDialog({ vocabulary = null }, Modifier.widthIn(max = 540.dp).fillMaxWidth(.94f).heightIn(max = 540.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(workFieldLabels.getValue(kind), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    WorkIconButton("إغلاق", ViewerGlyph.Close, { vocabulary = null })
                }
                WorkEditorVocabulary(doc, model, fields, busy, kind, change)
            }
        }
    }
}

@Composable
private fun WorkPreviewCaption(
    title: String, fields: Map<WorkField, JsonElement>, doc: StudioSnapshot, busy: Boolean, openArt: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ViewerFieldLabel("معاينة العمل")
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val status = listOf("isPrivate", "workflowStatus").joinToString(" · ") { name ->
            val field = WorkField(name)
            workFieldDisplay(name, fields[field] ?: field.value(doc))
        }
        Text(status, style = MaterialTheme.typography.labelMedium, color = Design.current.colors.muted)
        WorkButton("تهيئة الصور", ViewerGlyph.Artwork, openArt, enabled = !busy, filled = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkEditorReferences(
    doc: StudioSnapshot, detail: WorkDetail, fields: Map<WorkField, JsonElement>,
    busy: Boolean, change: (WorkField, JsonElement) -> Unit,
) {
    val uri = LocalUriHandler.current
    var error by remember { mutableStateOf(false) }
    val format = fields[WorkField("format")] ?: WorkField("format").value(doc)
    val television = detail.installments.any { it.kind.value == "season" }
    val providers = WorkIdProvider.entries.filterNot { it.animeOnly && format == JsonPrimitive("live-action") }
    ViewerPagePanel(Modifier.fillMaxWidth()) {
        Text("المعرّفات الخارجية", style = MaterialTheme.typography.titleMedium)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = if (maxWidth >= 560.dp) (maxWidth - 10.dp) / 2 else maxWidth
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                providers.forEach { provider ->
                    val field = WorkField(provider.field)
                    val value = fields[field] ?: field.value(doc)
                    val url = provider.url((value as? JsonPrimitive)?.contentOrNull, television)
                        .takeIf { workFieldError(field, value) == null }
                    Row(Modifier.width(width), verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.weight(1f)) {
                            WorkEditorText(doc, field, fields, busy, change, ltr = true,
                                nullable = true, numeric = provider != WorkIdProvider.Imdb)
                        }
                        WorkIconButton("فتح صفحة ${provider.label}", ViewerGlyph.External, {
                            url?.let { error = runCatching { uri.openUri(it) }.isFailure }
                        }, enabled = url != null && !busy)
                    }
                }
            }
        }
        if (error) SourceNotice("تعذّر فتح الرابط في المتصفّح.", error = true)
        val other = doc.document.children("externalIds").filter { reference ->
            val provider = WorkIdProvider.entries.firstOrNull { it.matches(reference.string("provider")) }
            provider == null || (provider in providers && reference.string("externalId") != doc.document.string(provider.field))
        }
        if (other.isNotEmpty()) {
            ViewerFieldLabel("معرّفات إضافية مسجّلة")
            other.forEach { reference ->
                val provider = providers.firstOrNull { it.matches(reference.string("provider")) }
                val id = reference.string("externalId").orEmpty()
                val url = provider?.url(id, television)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("⁦${reference.string("provider").orEmpty()} · $id⁩", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium, color = Design.current.colors.muted)
                    if (url != null) WorkIconButton("فتح صفحة ${provider.label}", ViewerGlyph.External,
                        { error = runCatching { uri.openUri(url) }.isFailure }, enabled = !busy)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkEditorVocabulary(
    doc: StudioSnapshot, model: ViewerViewModel, fields: Map<WorkField, JsonElement>,
    busy: Boolean, kind: String, change: (WorkField, JsonElement) -> Unit,
) {
    val api = model.settingsAdminApi() ?: return
    var options by remember { mutableStateOf<List<FacetGroup>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val field = WorkField(kind)
    LaunchedEffect(api, retry) {
        error = null
        runStudio({ error = it }) {
            options = api.facets(BrowseOptions(), includeHidden = true).groups.filter { it.key in setOf("genres", "tags") }
        }
    }
    if (error != null) {
        SourceNotice(error.orEmpty(), error = true)
        WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { retry++ })
    } else if (options == null) SourceNotice("جارٍ تحميل مفردات الفهرس…", busy = true)
    else {
        ViewerCatalogSearch(query, { query = it.take(100) }, remember { FocusRequester() }, {},
            Modifier.fillMaxWidth(), "ابحث في المفردات المستخدمة…")
        val available = options.orEmpty().firstOrNull { it.key == kind }?.options.orEmpty()
        val bySlug = available.associateBy { it.value }
        val selection = ((fields[field] ?: field.value(doc)) as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }
        val matches = available.filter {
            it.value !in selection && (it.label.contains(query.trim(), ignoreCase = true) ||
                it.value.contains(query.trim(), ignoreCase = true) ||
                it.searchTerms.orEmpty().any { alias -> alias.contains(query.trim(), ignoreCase = true) })
        }
        fun update(next: List<String>) = change(field, JsonArray(next.sorted().map(::JsonPrimitive)))
        if (selection.isNotEmpty()) ViewerFieldLabel("المحدّد · ⁦${selection.size}⁩")
        if (selection.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            selection.forEach { slug ->
                ViewerChip(true, { update(selection - slug) }, { Text(bySlug[slug]?.label ?: slug) }, enabled = !busy,
                    leadingIcon = { ViewerIcon(ViewerGlyph.Close, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(14.dp)) })
            }
        }
        if (matches.isEmpty()) Text("لا توجد مفردات مطابقة.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            ViewerFieldLabel(if (query.isBlank()) "اقتراحات من الفهرس" else "نتائج البحث")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                matches.take(16).forEach { option ->
                    ViewerChip(false, { update(selection + option.value) }, { Text(option.label) }, enabled = !busy,
                        leadingIcon = { ViewerIcon(ViewerGlyph.Plus, Design.current.colors.muted, Modifier.size(14.dp)) })
                }
            }
        }
        if (matches.size > 16) Text("تظهر أول ١٦ نتيجة. اكتب للعثور على خيار آخر.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun WorkEditorText(
    doc: StudioSnapshot, field: WorkField, fields: Map<WorkField, JsonElement>, busy: Boolean,
    change: (WorkField, JsonElement) -> Unit, nullable: Boolean = false, multiline: Boolean = false,
    ltr: Boolean = false, numeric: Boolean = false, decimal: Boolean = false,
) {
    val value = fields[field] ?: field.value(doc)
    val text = (value as? JsonPrimitive)?.contentOrNull.orEmpty()
    ViewerField(text, { entered ->
        change(field, when {
            nullable && entered.isBlank() -> JsonNull
            numeric -> entered.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(entered)
            decimal -> entered.toDoubleOrNull()?.takeIf(Double::isFinite)?.let(::JsonPrimitive) ?: JsonPrimitive(entered)
            else -> JsonPrimitive(entered)
        })
    }, Modifier.fillMaxWidth(), label = workFieldLabels[field.name.removeSuffix("Override")], enabled = !busy,
        singleLine = !multiline, minLines = if (multiline) 3 else 1, maxLines = if (multiline) 9 else 1,
        style = ViewerFieldStyle.Editor, direction = if (ltr) TextDirection.Ltr else TextDirection.Unspecified,
        error = if (field in fields) workFieldError(field, value) else null)
}
