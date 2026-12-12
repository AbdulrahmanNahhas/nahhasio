package io.nahhasio.client

import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerChip
import io.nahhasio.client.ui.ViewerChipStyle
import io.nahhasio.client.ui.ViewerCatalogSearch
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

@Composable
internal fun ContextWorks(
    service: ContextEditorService, target: ContextTarget, revision: String, draft: JsonObject,
    staged: MutableMap<String, MembershipEdit>, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?,
    enabled: Boolean, change: (JsonArray) -> Unit,
) {
    val planet = target.kind.isPlanet
    var related by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var source by remember { mutableStateOf<String?>(null) }
    var showSources by remember { mutableStateOf(false) }
    var destination by remember { mutableStateOf<String?>(null) }
    val selected = remember { mutableStateMapOf<String, JsonObject>() }
    var page by remember { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var rows by remember(service, revision, query, related, source) { mutableStateOf<List<JsonObject>>(emptyList()) }
    var options by remember(service, revision, query, related, source) { mutableStateOf<JsonObject?>(null) }
    var knownPlanets by remember(service) { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var shownRows by remember(service, revision, query, related) { mutableIntStateOf(2) }
    var selectedWork by remember(service, related) { mutableStateOf<JsonObject?>(null) }
    var selectedCredit by remember(service, related) { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val picker = planet || !related
    LaunchedEffect(service, revision, query, page, related, source, retry) {
        error = null
        if (!picker) return@LaunchedEffect
        loading = true
        try {
            delay(140)
            runStudio({ error = it }) {
                val result = service.options(query, page, related, source.takeIf { planet && !related })
                rows = ((if (page == 1) emptyList() else rows) + result.children("items")).distinctBy { it.string("id") }
                options = result
                if (planet) knownPlanets = result.children("planets")
            }
        } finally { loading = false }
    }
    val credits = draft.children("credits")
    val catalogPlanets = model.state.collectAsState().value.planets.orEmpty()
    LaunchedEffect(planet, model) {
        if (planet) runStudio({}) { model.loadContextPlanets() }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (planet) "أعمال الكوكب" else "الأعمال والأدوار", Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            ViewerChip(related, { related = true; page = 1; source = null; selected.clear(); destination = null },
                { Text(if (planet) "في هذا الكوكب" else "الارتباطات · ⁦${credits.size}⁩") },
                enabled = enabled, style = ViewerChipStyle.Editor, shape = CircleShape,
                modifier = if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            ViewerChip(!related, { related = false; page = 1; selected.clear(); destination = null }, { Text(if (planet) "أضف أو انقل إلى هنا" else "ربط عمل") },
                enabled = enabled, style = ViewerChipStyle.Editor, shape = CircleShape,
                modifier = if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        }
        if (planet && staged.isNotEmpty()) Text("⁦${staged.size}⁩ تغيير في مسودة الانتماء. راجع الوجهات قبل الحفظ.",
            style = MaterialTheme.typography.labelLarge)
        if (!picker) {
            if (credits.isEmpty()) Text("لا توجد أعمال مرتبطة الآن.")
            val groups = credits.groupBy { it.string("workId") }.entries.toList()
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = ((maxWidth + 10.dp) / 146.dp).toInt().coerceIn(1, 6)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosterGrid(groups.take(columns * shownRows), columns) { (id, roles), modifier ->
                        if (id != null) key(id) {
                            val work by produceState<ContextLinkedWork?>(null, service, id) {
                                runStudio({}) { value = service.linkedWork(id) }
                            }
                            val poster by rememberCatalogBitmapId(work?.posterId, 320, model, decode)
                            WorkPosterCard(work?.title ?: roles.first().string("workTitle").orEmpty(),
                                roles.joinToString(" · ") { it.string("roleLabel").orEmpty() }, poster, modifier,
                                enabled = enabled, onClickLabel = "عرض الأدوار المرتبطة") { selectedCredit = id }
                        }
                    }
                    if (groups.size > columns * shownRows) WorkButton("عرض مزيد من الارتباطات", ViewerGlyph.Plus,
                        { shownRows += 2 }, enabled = enabled)
                }
            }
        } else {
            if (planet) Text(if (related) "اختر عملًا وحدّد كوكب الوجهة. يمكنك أيضًا إلغاء انتمائه."
                else "إضافة عمل غير مرتبط، أو نقله من كوكبه الحالي إلى هذا الكوكب.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val search: @Composable (Modifier) -> Unit = { modifier ->
                ViewerCatalogSearch(query, { query = it.take(200); page = 1 }, focus, {}, modifier, "ابحث عن عمل…")
            }
            if (planet && !related) {
                val sourceField: @Composable (Modifier) -> Unit = { modifier ->
                    val sources = knownPlanets
                    val keys = listOf(null, "unassigned") + sources.mapNotNull { it.string("id") }
                    val display = when (source) {
                        null -> "كل الأعمال"
                        "unassigned" -> "بلا كوكب"
                        else -> sources.firstOrNull { it.string("id") == source }?.string("name") ?: "الكوكب المحدد"
                    }
                    ContextSelectField("مصدر الأعمال", display, ViewerGlyph.Chevron,
                        modifier, enabled) { showSources = true }
                    if (showSources) ContextDialog("مصدر الأعمال", { showSources = false }) {
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            keys.forEach { key ->
                                val label = when (key) {
                                    null -> "كل الأعمال"
                                    "unassigned" -> "بلا كوكب"
                                    else -> sources.firstOrNull { it.string("id") == key }?.string("name").orEmpty()
                                }
                                val info = catalogPlanets.firstOrNull { it.id == key }
                                val icon = info?.icon?.takeIf(String::isNotBlank)
                                ContextOption(if (icon != null) "$icon  $label" else label, source == key,
                                    accent = info?.primaryColor?.let(::planetColor),
                                    glyph = if (key == null) ViewerGlyph.Layers else if (icon == null) ViewerGlyph.Orbit else null) {
                                    source = key
                                    page = 1
                                    showSources = false
                                }
                            }
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 540.dp) Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        search(Modifier.weight(1f))
                        sourceField(Modifier.width(250.dp))
                    } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        search(Modifier.fillMaxWidth())
                        sourceField(Modifier.fillMaxWidth())
                    }
                }
            } else search(Modifier.fillMaxWidth())
            if (planet) {
                val selectedRows = selected.values.toList()
                val actionable = rows.filter { it.string("id") !in staged }
                val allVisible = actionable.isNotEmpty() && actionable.all { it.string("id") in selected }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkButton(if (allVisible) "إلغاء تحديد الظاهر" else "تحديد الظاهر", ViewerGlyph.Check, {
                        if (allVisible) actionable.forEach { selected.remove(it.string("id")) }
                        else rows.forEach { row -> row.string("id")?.takeIf { it !in staged && selected.size + staged.size < 50 }
                            ?.let { selected[it] = row } }
                    }, enabled = enabled && actionable.isNotEmpty())
                    Text("⁦${selected.size}⁩ محدد · الحد 50", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                }
                ContextActions {
                    if (related) {
                        val destinations = knownPlanets
                            .filter { it["active"] == JsonPrimitive(true) }
                        val keys = listOf("-") + destinations.mapNotNull { it.string("id") }
                        ViewerChoice("الوجهة", destination, keys, { id ->
                            if (id == "-") "بلا كوكب" else destinations.firstOrNull { it.string("id") == id }
                                ?.string("name") ?: "اختر وجهة"
                        }, Modifier.width(190.dp)) { destination = it }
                    }
                    val label = if (related) "أضف النقل إلى المسودة" else "انقل المحدد إلى هنا"
                    WorkButton(label, ViewerGlyph.Forward, {
                        selectedRows.forEach { row ->
                            val id = row.string("id") ?: return@forEach
                            val next = if (related) destination?.takeUnless { it == "-" } else target.id
                            val name = if (related) knownPlanets
                                .firstOrNull { it.string("id") == next }?.string("name") else draft.string("name")
                            staged[id] = MembershipEdit(row, next, name)
                        }
                        selected.clear()
                    }, enabled = enabled && selectedRows.isNotEmpty() && (!related || destination != null))
                    if (staged.isNotEmpty()) WorkButton("تراجع عن النقل", ViewerGlyph.Reset, { staged.clear() }, enabled = enabled)
                }
            }
            error?.let { SourceNotice(it, error = true); WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { retry++ }) }
            if (loading && rows.isEmpty()) SourceNotice("جارٍ تحميل الأعمال…", busy = true)
            if (options != null && rows.isEmpty()) SourceNotice("لا توجد أعمال مطابقة.")
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = ((maxWidth + 10.dp) / (if (planet) 170.dp else 146.dp)).toInt().coerceIn(1, 6)
                val displayLimit = columns * shownRows
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    (if (planet) rows else rows.take(displayLimit)).chunked(columns).forEach { batch ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            batch.forEach { work ->
                                val id = work.string("id") ?: return@forEach
                                key(id) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        val title = work.string("titleAr")?.takeIf(String::isNotBlank) ?: work.string("title").orEmpty()
                                        val poster by rememberCatalogBitmapId(work.string("posterId"), 320, model, decode)
                                        if (!planet) {
                                            WorkPosterCard(title, work.string("year").orEmpty(), poster,
                                                enabled = enabled, onClickLabel = "ربط العمل") { selectedWork = work }
                                        } else {
                                            val from = work.children("memberships").firstOrNull()?.string("name") ?: "بلا كوكب"
                                            StudioTile(StudioRole.Poster, poster, title,
                                                when {
                                                    id in staged -> "في المسودة · ${staged[id]?.destinationName ?: "بلا كوكب"}"
                                                    id in selected -> "محدّد · $from"
                                                    else -> from
                                                },
                                                Modifier.fillMaxWidth(), selected = id in staged || id in selected, enabled = enabled,
                                                selectionMark = if (id in staged) ViewerGlyph.Forward else ViewerGlyph.Check.takeIf { id in selected },
                                            ) {
                                                if (id in staged) staged.remove(id)
                                                else if (id in selected) selected.remove(id)
                                                else if (selected.size + staged.size < 50) selected[id] = work
                                            }
                                        }
                                    }
                                }
                            }
                            repeat(columns - batch.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    val hasNext = options?.get("hasNext") == JsonPrimitive(true)
                    if (hasNext || (!planet && rows.size > displayLimit)) {
                        WorkButton(if (loading) "جارٍ التحميل…" else "عرض المزيد", ViewerGlyph.Plus, {
                            if (!planet) shownRows += 2
                            if (planet || (rows.size < columns * shownRows && hasNext)) page++
                        }, enabled = enabled && !loading && error == null)
                    }
                }
            }
        }
        selectedWork?.let { work ->
            CreditWorkDialog(work, options?.children("roles").orEmpty(), credits, service, model, decode,
                close = { selectedWork = null }, change = change)
        }
        selectedCredit?.let { id ->
            val roles = credits.filter { it.string("workId") == id }
            if (roles.isNotEmpty()) {
                val work by produceState<ContextLinkedWork?>(null, service, id) {
                    runStudio({}) { value = service.linkedWork(id) }
                }
                val poster by rememberCatalogBitmapId(work?.posterId, 320, model, decode)
                val logo by rememberCatalogBitmapId(work?.logoId, 320, model, decode)
                ContextDialog("الأدوار المرتبطة", { selectedCredit = null }) {
                    CreditWorkHeader(work?.title ?: roles.first().string("workTitle").orEmpty(), null, logo, poster)
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        CreditGroup(roles, credits, enabled, change)
                    }
                    ContextActions {
                        WorkButton("تمّ", ViewerGlyph.Check, { selectedCredit = null }, primary = true,
                            neutralPrimary = true, compact = true)
                    }
                }
            } else LaunchedEffect(id) { selectedCredit = null }
        }
    }
}

@Composable
private fun <T> PosterGrid(items: List<T>, columns: Int, cell: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { cell(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CreditGroup(roles: List<JsonObject>, credits: List<JsonObject>, enabled: Boolean, change: (JsonArray) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        roles.forEach { credit ->
            key(credit.string("roleId")) {
                fun replace(key: String, value: JsonElement) = change(JsonArray(credits.map {
                    if (it == credit) JsonObject(it + (key to value)) else it
                }))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("⁨${credit.string("roleLabel").orEmpty()}⁩", Modifier.weight(1f))
                    ViewerChip(credit["isPrimary"] == JsonPrimitive(true), {
                        replace("isPrimary", JsonPrimitive(credit["isPrimary"] != JsonPrimitive(true)))
                    }, { Text("رئيسي") }, enabled = enabled, style = ViewerChipStyle.Editor)
                    WorkIconButton("إزالة الدور", ViewerGlyph.Close, {
                        change(JsonArray(credits.filterNot { it == credit }))
                    }, Modifier.size(40.dp), enabled = enabled)
                }
                val languages = (credit["languages"] as? JsonArray).orEmpty().filterIsInstance<JsonPrimitive>().map { it.content }
                ContextLanguages(languages, enabled) { replace("languages", JsonArray(it.map(::JsonPrimitive))) }
            }
        }
        ViewerDivider()
    }
}

@Composable
private fun CreditWorkDialog(
    work: JsonObject, roles: List<JsonObject>, credits: List<JsonObject>, service: ContextEditorService, model: ViewerViewModel,
    decode: (ByteArray) -> ImageBitmap?, close: () -> Unit, change: (JsonArray) -> Unit,
) {
    val id = work.string("id") ?: return
    val choices = roles.filter { it["active"] == JsonPrimitive(true) && credits.none { credit ->
        credit.string("workId") == id && credit.string("roleId") == it.string("id")
    } }
    var roleId by remember(id) { mutableStateOf<String?>(null) }
    var main by remember(id) { mutableStateOf(false) }
    var languages by remember(id) { mutableStateOf<List<String>>(emptyList()) }
    val role = choices.firstOrNull { it.string("id") == roleId }
    val title = work.string("titleAr")?.takeIf(String::isNotBlank) ?: work.string("title").orEmpty()
    val poster by rememberCatalogBitmapId(work.string("posterId"), 320, model, decode)
    ContextDialog("ربط عمل", close) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val workDetails by produceState<ContextLinkedWork?>(null, service, id) {
                runStudio({}) { value = service.linkedWork(id) }
            }
            val logo by rememberCatalogBitmapId(workDetails?.logoId, 320, model, decode)
            CreditWorkHeader(title, work.string("year"), logo, poster)
            if (choices.isEmpty()) Text("لا تتوفر أدوار إضافية لهذا العمل.")
            else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ViewerChoice("الدور", role, choices, { it?.string("label").orEmpty().ifBlank { "اختر الدور" } },
                        Modifier.weight(1f)) { roleId = it?.string("id") }
                    ViewerChip(main, { main = !main }, { Text("دور رئيسي") },
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand), style = ViewerChipStyle.Editor)
                }
                ContextLanguages(languages, true) { languages = it }
            }
        }
        ContextActions {
            WorkButton("إضافة الارتباط", ViewerGlyph.Check, {
                if (role != null) {
                    change(JsonArray(credits + buildJsonObject {
                        put("workId", id); put("workTitle", work.string("title"))
                        put("roleId", role.string("id")); put("roleName", role.string("name")); put("roleLabel", role.string("label"))
                        put("position", ((credits.maxOfOrNull { it.string("position")?.toIntOrNull() ?: 0 } ?: -1) + 1).coerceAtMost(1_000_000))
                        put("isPrimary", main); put("languages", JsonArray(languages.map(::JsonPrimitive)))
                    }))
                    close()
                }
            }, enabled = role != null && credits.size < 500, primary = true, neutralPrimary = true, compact = true)
        }
    }
}

@Composable
private fun CreditWorkHeader(title: String, year: String?, logo: ImageBitmap?, poster: ImageBitmap?) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (logo != null) StudioImage(StudioRole.Logo, logo, Modifier.width(110.dp), fit = true, previewHeight = 62.dp)
        else StudioImage(StudioRole.Poster, poster, Modifier.width(46.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("⁨$title⁩", style = MaterialTheme.typography.titleMedium)
            if (!year.isNullOrBlank()) Text(year, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
