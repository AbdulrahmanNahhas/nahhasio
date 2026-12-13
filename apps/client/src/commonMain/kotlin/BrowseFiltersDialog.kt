package io.nahhasio.client

import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerChip
import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerCatalogSearch
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerPagePanel
import io.nahhasio.client.ui.ViewerPanelDialog
import io.nahhasio.client.ui.ViewerSurfaceTokens
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.FacetCatalog
import io.nahhasio.client.api.model.FacetOption
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class FilterSection(val label: String, val hint: String, val glyph: ViewerGlyph, vararg val groups: String) {
    Library("مكتبتي", "المشاهدة والمفضّلة", ViewerGlyph.Bookmark, "watchStates", "favoriteStates"),
    Playback("الإصدار والتشغيل", "الصدور والملفات ومصادر التشغيل", ViewerGlyph.Play, "releaseStates", "playableStates", "playbackPolicies"),
    Release("تفاصيل الإصدار", "الصيغة والسنة والحالة واللغة", ViewerGlyph.Calendar, "kinds", "releaseStatuses", "structureStates", "languages", "dubLanguages", "formats"),
    Story("الحكاية والعالم", "الكواكب والأنواع والطابع والوسوم", ViewerGlyph.Orbit, "planets", "genres", "tones", "tags", "countries"),
    Family("العائلة والمحتوى", "الجمهور والتصنيف العمري ومستويات المحتوى", ViewerGlyph.Lock, "audiences", "ages", "sexualityRisks", "behavioralRisks", "theologyRisks"),
    Scores("التقييم", "التقييم العام والمعايير الستة", ViewerGlyph.Star, "ratingStates"),
    Credits("الصنّاع والجوائز", "الأشخاص والاستوديوهات والتكريمات", ViewerGlyph.Award, "studios", "contributors", "contributionRoles", "awardPrograms", "awardCategories", "awardResults"),
}

private val facetOrder = FilterSection.entries.flatMap { it.groups.toList() }
    .withIndex().associate { it.value to it.index }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseFiltersDialog(
    options: BrowseOptions, layout: ViewerLayout, admin: Boolean, canApply: Boolean,
    load: suspend (BrowseOptions) -> FacetCatalog?, preview: suspend (BrowseOptions) -> Int?,
    dismiss: () -> Unit, apply: (BrowseFilters) -> Unit,
) {
    var draft by remember(options.filters) { mutableStateOf(options.filters) }
    var catalog by remember { mutableStateOf<FacetCatalog?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var active by remember { mutableStateOf(FilterSection.Release) }
    var query by remember { mutableStateOf("") }
    var review by remember { mutableStateOf(false) }
    var total by remember { mutableStateOf<Int?>(null) }
    var previewUnavailable by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val focusOnOpen = LocalViewerKeyboardNavigation.current
    val currentPreview by rememberUpdatedState(preview)
    val term = remember(query) { normalizeCatalogQuery(query) }
    val colors = MaterialTheme.colorScheme
    val condensed = layout.height < 460.dp
    val groups = remember(catalog) {
        catalog?.groups.orEmpty().filter { it.options.isNotEmpty() }.sortedBy { facetOrder[it.key] ?: Int.MAX_VALUE }
    }
    val previewOptions = options.withAdvancedFilters(draft).copy(group = BrowseGroup.None)

    LaunchedEffect(options.view, draft.privacy, retry) {
        catalog = null
        error = null
        try {
            catalog = load(options.copy(filters = BrowseFilters(privacy = draft.privacy), publicOnly = false))
            if (catalog == null) error = ViewerError.Expired.message
        } catch (failure: ViewerException) {
            error = failure.reason.message
        }
    }
    LaunchedEffect(previewOptions, retry) {
        total = null
        previewUnavailable = false
        delay(300)
        try {
            total = currentPreview(previewOptions)
            previewUnavailable = total == null
        } catch (_: ViewerException) {
            previewUnavailable = true
        }
    }
    val chooseSection: (FilterSection) -> Unit = { active = it; review = false; query = "" }
    val panel: @Composable ColumnScope.() -> Unit = {
        LaunchedEffect(Unit) { if (focusOnOpen) searchFocus.requestFocus() }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ViewerIcon(ViewerGlyph.Sort, colors.primary, Modifier.size(26.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("تصفية المكتبة", Modifier.semantics { heading() },
                    style = if (condensed) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
                if (!condensed) Text("${options.library.label} · ${options.view.label}",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            WorkIconButton("إغلاق التصفية", ViewerGlyph.Close, dismiss, Modifier.size(ViewerSurfaceTokens.touchTarget))
        }
        ViewerCatalogSearch(query, { query = it.take(100); review = false }, searchFocus, {},
            Modifier.fillMaxWidth(), "ابحث بالعربية أو الإنجليزية…")
        if (layout.narrow && term.isBlank() && !review) {
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(FilterSection.entries, key = { it.name }) { section ->
                    ViewerChip(section == active, { chooseSection(section) }, { Text(section.label) },
                        leadingIcon = { ViewerIcon(section.glyph, colors.primary, Modifier.size(16.dp)) })
                }
            }
        }
        ViewerDivider()
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            key(active, term, review) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 6.dp)) {
                    item("section-heading") {
                        Text(when {
                            review -> "الاختيارات المفعّلة"
                            term.isNotBlank() -> "نتائج البحث في التصفية"
                            else -> active.label
                        }, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        Text(when {
                            review -> "أزل أي اختيار دون تغيير بقية المسوّدة."
                            term.isNotBlank() -> "البحث يشمل جميع الأقسام."
                            else -> active.hint
                        }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    if (review) {
                        item("active-filters") {
                            AppliedBrowseFilters(options.copy(filters = draft, watch = BrowseWatch.All,
                                releasedOnly = false, publicOnly = false), groups.associateBy { it.key },
                                clear = false, change = { draft = it.filters })
                        }
                        if (draft.count == 0) item("none") { Status("لا توجد اختيارات مفعّلة.") }
                    } else {
                        val min = catalog?.yearMin
                        val max = catalog?.yearMax
                        if (term.isBlank() && active == FilterSection.Release && (admin || (min != null && max != null))) item("years") {
                            ViewerPagePanel(Modifier.fillMaxWidth()) {
                                if (admin) ViewerChoice("الخصوصية", draft.privacy, BrowsePrivacy.entries, BrowsePrivacy::label) {
                                    draft = draft.copy(privacy = it)
                                }
                                if (min != null && max != null && min <= max) ReleaseYearRange(draft, min, max) { draft = it }
                            }
                        }
                        if (term.isBlank() && active == FilterSection.Scores) {
                            item("score") { OverallFilterScore(draft) { draft = it } }
                            items(BrowseCriterion.entries, key = { it.key }) { criterion ->
                                CriterionFilterScore(criterion, draft.minimumScores[criterion] ?: 0) { draft = draft.withScore(criterion, it) }
                            }
                        }
                        when {
                            error != null -> item("error") {
                                Status(error.orEmpty(), error = true)
                                WorkButton("إعادة تحميل الخيارات", ViewerGlyph.Reset, { retry++ })
                            }
                            catalog == null -> item("loading") { Status("جارٍ تحميل خيارات التصفية…") }
                            else -> {
                                val visible = groups.mapNotNull { group ->
                                    if (term.isBlank() && group.key !in active.groups &&
                                        !(active == FilterSection.Release && group.key !in facetOrder)) return@mapNotNull null
                                    val section = FilterSection.entries.firstOrNull { group.key in it.groups }
                                    val all = term.isBlank() || normalizeCatalogQuery(group.label).contains(term) ||
                                        (section != null && normalizeCatalogQuery("${section.label} ${section.hint}").contains(term))
                                    val matches = if (all) group.options else group.options.filter { it.matchesFilterQuery(group.key, term) }
                                    matches.takeIf { it.isNotEmpty() }?.let { group to it }
                                }
                                if (visible.isEmpty() && (term.isNotBlank() || active != FilterSection.Scores)) {
                                    item("empty") { Status("لا توجد خيارات مطابقة.") }
                                }
                                if (visible.isNotEmpty()) item("selection-hint") {
                                    Text("اضغط للتضمين، ثم للاستبعاد، ثم لإزالة الاختيار.",
                                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                }
                                for ((group, matches) in visible) item("group:${group.key}") {
                                    FilterOptionGroup(group.key, group.label, matches, draft, options.fixedFacets.filterNot { it.key == "watchStates" }) {
                                        draft = it
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!layout.narrow) {
                Surface(Modifier.width(if (layout.width < 1020.dp) 184.dp else 214.dp).fillMaxHeight(),
                    color = colors.surfaceVariant.copy(alpha = .28f), shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, viewerLine)) {
                    LazyColumn(Modifier.fillMaxSize().selectableGroup().focusGroup(),
                        contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        item("categories") {
                            Text("أقسام التصفية", Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                .semantics { heading() }, color = colors.onSurfaceVariant)
                        }
                        items(FilterSection.entries, key = { it.name }) { section ->
                            val count = draft.facets.filter { it.key in section.groups }.sumOf { it.include.size + it.exclude.size } +
                                when (section) {
                                    FilterSection.Scores -> draft.ratingCount
                                    FilterSection.Release -> (if (draft.yearFrom != null || draft.yearTo != null) 1 else 0) +
                                        (if (draft.privacy != BrowsePrivacy.Public) 1 else 0)
                                    else -> 0
                                }
                            FilterSidebarItem(section, count, !review && term.isBlank() && section == active) { chooseSection(section) }
                        }
                    }
                }
            }
        }
        ViewerDivider()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(when {
                previewUnavailable -> "تعذّرت معاينة العدد؛ يمكنك تطبيق التصفية."
                total == null -> "جارٍ حساب النتائج…"
                else -> "⁦$total⁩ ${options.view.resultLabel} مطابق"
            }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WorkButton(when {
                    condensed -> "تطبيق"
                    total == null -> "تطبيق التصفية"
                    else -> "عرض النتائج · ⁦$total⁩"
                }, ViewerGlyph.Check, { apply(draft); dismiss() }, enabled = canApply, primary = true, compact = condensed)
                WorkButton(if (review) "الخيارات" else "المختارة · ⁦${draft.count}⁩",
                    ViewerGlyph.Layers, { review = !review; query = "" }, enabled = review || draft.count > 0, compact = condensed)
                WorkButton(if (condensed) "مسح" else "إعادة ضبط", ViewerGlyph.Reset,
                    { draft = BrowseFilters(); review = false }, enabled = draft.count > 0, compact = condensed)
            }
        }
    }
    if (layout.narrow) {
        ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = colors.background,
            tonalElevation = 0.dp, dragHandle = { if (!condensed) BottomSheetDefaults.DragHandle() }) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(.95f).padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(if (condensed) 5.dp else 8.dp), content = panel)
        }
    } else {
        ViewerPanelDialog(dismiss, Modifier.widthIn(max = 1080.dp).fillMaxWidth(.96f).fillMaxHeight(.93f), content = panel)
    }
}

@Composable
private fun FilterSidebarItem(section: FilterSection, count: Int, active: Boolean, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val input = remember { MutableInteractionSource() }
    val focused by input.collectIsFocusedAsState()
    Surface(shape = RoundedCornerShape(12.dp), color = if (active) colors.primaryContainer else colors.surface,
        border = if (focused) BorderStroke(2.dp, colors.primary) else null) {
        Row(Modifier.fillMaxWidth().selectable(active, input, null, role = Role.Tab, onClick = choose)
            .height(48.dp).padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ViewerIcon(section.glyph, colors.primary, Modifier.size(20.dp))
            Text(section.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (count > 0) Text("⁦$count⁩", color = if (active) colors.onPrimaryContainer else colors.primary,
                style = MaterialTheme.typography.labelMedium)
        }
    }
}

internal fun browseFacetIcon(key: String) = FilterSection.entries.firstOrNull { key in it.groups }?.glyph ?: ViewerGlyph.Sort

@Composable
private fun FilterOptionGroup(key: String, label: String, matches: List<FacetOption>, draft: BrowseFilters,
    locked: List<BrowseFacet>, change: (BrowseFilters) -> Unit,
) {
    var limit by remember { mutableIntStateOf(24) }
    val selection = draft.facets.firstOrNull { it.key == key }
    val fixed = locked.filter { it.key == key }
    ViewerPagePanel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ViewerIcon(browseFacetIcon(key), MaterialTheme.colorScheme.primary, Modifier.size(19.dp))
            Text(label, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (selection != null) WorkButton("مسح $label", ViewerGlyph.Reset, { change(draft.withoutFacet(key)) }, compact = true)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 7.dp
            val columns = ((maxWidth + gap) / 170.dp).toInt().coerceIn(1, 4)
            val buttonWidth = (maxWidth - gap * (columns - 1)) / columns
            FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (option in matches.take(limit)) {
                    val optionLabel = browseOptionLabel(key, option.value, option.label)
                    val included = option.value in selection?.include.orEmpty()
                    val excluded = option.value in selection?.exclude.orEmpty()
                    val fixedValue = fixed.any { option.value in it.include || option.value in it.exclude }
                    val glyph = when {
                        fixedValue -> ViewerGlyph.Lock
                        excluded -> ViewerGlyph.Close
                        included -> ViewerGlyph.Check
                        else -> ViewerGlyph.Plus
                    }
                    val colors = MaterialTheme.colorScheme
                    val tint = when {
                        excluded -> colors.error
                        included -> colors.primary
                        else -> colors.onSurfaceVariant
                    }
                    ViewerChip(
                        selected = included || excluded || fixedValue,
                        onClick = { change(draft.withFacet(key, option.value, excluded = included || excluded)) },
                        enabled = !fixedValue,
                        shape = CircleShape,
                        modifier = Modifier.width(buttonWidth).height(46.dp).semantics {
                            contentDescription = "$optionLabel، ${option.count} نتيجة"
                            stateDescription = when {
                                fixedValue -> "ثابت"
                                excluded -> "مستبعد، اضغط لإزالة الاختيار"
                                included -> "مضمّن، اضغط للاستبعاد"
                                else -> "اضغط للتضمين"
                            }
                        },
                        leadingIcon = { ViewerIcon(glyph, tint, Modifier.size(16.dp)) },
                        label = {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("⁨$optionLabel⁩", Modifier.weight(1f), color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("⁦${option.count}⁩", color = tint, style = MaterialTheme.typography.labelSmall)
                            }
                        },
                    )
                }
            }
        }
        if (matches.size > limit) WorkButton("عرض مزيد من الخيارات", ViewerGlyph.More, { limit += 24 }, compact = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReleaseYearRange(draft: BrowseFilters, domainStart: Int, domainEnd: Int, update: (BrowseFilters) -> Unit) {
    val lower = minOf(domainStart, draft.yearFrom ?: domainStart, draft.yearTo ?: domainStart, 9998).coerceAtLeast(1)
    val upper = maxOf(domainEnd, draft.yearTo ?: domainEnd, draft.yearFrom ?: domainEnd, lower + 1).coerceAtMost(9999)
    val from = draft.yearFrom ?: lower
    val to = draft.yearTo ?: upper
    Text("سنوات الإصدار · ⁦$from – $to⁩", style = MaterialTheme.typography.titleSmall)
    RangeSlider(from.toFloat()..to.toFloat(), onValueChange = { value ->
        update(draft.copy(yearFrom = value.start.roundToInt().takeIf { it != lower },
            yearTo = value.endInclusive.roundToInt().takeIf { it != upper }))
    }, valueRange = lower.toFloat()..upper.toFloat(),
        modifier = Modifier.semantics { contentDescription = "نطاق سنوات الإصدار" })
}

private fun FacetOption.matchesFilterQuery(key: String, term: String) =
    (listOf(browseOptionLabel(key, value, label), label, value) + searchTerms.orEmpty()).any { normalizeCatalogQuery(it).contains(term) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverallFilterScore(draft: BrowseFilters, update: (BrowseFilters) -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, viewerLine)) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("التقييم العام", style = MaterialTheme.typography.titleSmall)
                Text("⁦${draft.minimumRating} – ${draft.maximumRating}⁩",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RangeSlider(value = draft.minimumRating.toFloat()..draft.maximumRating.toFloat(),
                onValueChange = { update(draft.copy(minimumRating = it.start.roundToInt(), maximumRating = it.endInclusive.roundToInt())) },
                valueRange = 0f..10f, steps = 9,
                modifier = Modifier.semantics { contentDescription = "نطاق التقييم العام" })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 6, 7, 8, 9).forEach { value ->
                    ViewerChip(selected = draft.minimumRating == value && draft.maximumRating == 10,
                        onClick = { update(draft.copy(minimumRating = value, maximumRating = 10)) }, shape = CircleShape,
                        label = { Text(if (value == 0) "كل التقييمات" else "⁦$value⁩ فأعلى") })
                }
            }
        }
    }
}

@Composable
private fun CriterionFilterScore(criterion: BrowseCriterion, value: Int, update: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(criterion.label, style = MaterialTheme.typography.bodyMedium)
            Text(if (value == 0) "بلا حد" else "⁦$value⁩ فأعلى", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge)
        }
        Slider(value.toFloat(), { update(it.roundToInt()) }, valueRange = 0f..10f, steps = 9,
            modifier = Modifier.semantics { contentDescription = "أدنى تقييم: ${criterion.label}" })
    }
}
