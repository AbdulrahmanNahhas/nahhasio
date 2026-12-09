package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.FacetCatalog
import io.nahhasio.client.api.model.FacetGroup
import io.nahhasio.client.api.model.FacetOption
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseFiltersDialog(
    options: BrowseOptions, canApply: Boolean, load: suspend (BrowseOptions) -> FacetCatalog?, dismiss: () -> Unit,
    apply: (BrowseFilters) -> Unit,
) {
    var draft by remember(options.filters) { mutableStateOf(options.filters) }
    var catalog by remember { mutableStateOf<FacetCatalog?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var activeKey by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var review by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    LaunchedEffect(options.view, options.publicOnly, retry) {
        catalog = null
        error = null
        try {
            catalog = load(options)
            if (catalog == null) error = ViewerError.Expired.message
        } catch (failure: ViewerException) {
            error = failure.reason.message
        }
    }
    val groups = remember(catalog) { catalog?.groups.orEmpty().filter { it.options.isNotEmpty() } }
    val active = groups.firstOrNull { it.key == activeKey } ?: groups.firstOrNull()
    val rating = activeKey == "rating"
    val term = remember(query) { normalizeFilterQuery(query) }
    val pickedGroups = remember(groups, draft.facets, active, term, review, rating) {
        when {
            review -> groups.mapNotNull { group ->
                val facet = draft.facets.firstOrNull { it.key == group.key } ?: return@mapNotNull null
                val selected = (facet.include + facet.exclude).toSet()
                group.options.filter { it.value in selected }.takeIf { it.isNotEmpty() }?.let { group to it }
            }
            term.isNotBlank() -> groups.mapNotNull { group ->
                val matches = if (normalizeFilterQuery(group.label).contains(term)) group.options
                    else group.options.filter { it.matchesFilterQuery(term) }
                matches.takeIf { it.isNotEmpty() }?.let { group to it }
            }
            !rating && active != null -> listOf(active to active.options)
            else -> emptyList()
        }
    }
    val fixed = options.library.facets.toList() +
        listOfNotNull(options.watch.value?.let { BrowseFacet("watchStates", listOf(it)) },
            BrowseFacet("releaseStates", listOf("released")).takeIf { options.releasedOnly })
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 760.dp, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = colors.background, tonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.86f).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (review) "الاختيارات" else "تصفية النتائج", Modifier.weight(1f).semantics { heading() }, style = type.titleLarge)
                if (draft.count != 0 || review) WorkButton(if (review) "خيارات التصفية" else "الاختيارات · ⁦${draft.count}⁩",
                    if (review) ViewerGlyph.Layers else ViewerGlyph.Check, { review = !review })
                WorkIconButton("إغلاق التصفية", ViewerGlyph.Close, dismiss, Modifier.size(ViewerSurfaceTokens.touchTarget))
            }
            if (!review) {
                ViewerCatalogSearch(query, { query = it.take(100) }, searchFocus, submit = {},
                    modifier = Modifier.fillMaxWidth(), hint = "ابحث في كل الفئات…")
                if (term.isBlank()) LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item(key = "rating") {
                        FilterChip(selected = rating, onClick = { activeKey = "rating" }, shape = CircleShape,
                            label = { Text(filterTabLabel("التقييم", draft.ratingCount)) })
                    }
                    items(groups, key = { it.key }) { group ->
                        val selection = draft.facets.find { it.key == group.key }
                        FilterChip(selected = !rating && active == group, onClick = { activeKey = group.key }, shape = CircleShape,
                            label = { Text(filterTabLabel(group.label, selection?.let { it.include.size + it.exclude.size } ?: 0)) })
                    }
                }
            }
            HorizontalDivider(color = viewerLine)
            key(review, activeKey, term) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 3.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if ((rating && term.isBlank() && !review) || (review && draft.ratingCount > 0)) {
                        item(key = "general-score") { OverallFilterScore(draft) { draft = it } }
                        items(BrowseCriterion.entries, key = { it.key }) { criterion ->
                            CriterionFilterScore(criterion, draft.minimumScores[criterion] ?: 0) { draft = draft.withScore(criterion, it) }
                        }
                    }
                    if (!rating || term.isNotBlank() || review) {
                        if (error != null) item(key = "error") {
                            SourceNotice(error.orEmpty(), error = true)
                            WorkButton("إعادة تحميل الفئات", ViewerGlyph.Reset, { retry++ })
                        } else if (catalog == null) item(key = "loading") {
                            SourceNotice("جارٍ تحميل فئات التصفية…", busy = true)
                        } else if (pickedGroups.isEmpty() && (!review || draft.ratingCount == 0)) item(key = "empty") {
                            SourceNotice(if (review) "لا توجد اختيارات مفعّلة." else "لا توجد خيارات مطابقة.")
                        }
                        var remaining = if (review) Int.MAX_VALUE else 120
                        for ((group, matches) in pickedGroups) {
                            if (remaining <= 0) break
                            val visible = matches.take(remaining)
                            remaining -= visible.size
                            if (term.isNotBlank() || review) item(key = "group:${group.key}") {
                                Text(group.label, Modifier.padding(top = 5.dp).semantics { heading() },
                                    color = colors.onSurfaceVariant, style = type.labelLarge)
                            }
                            items(visible, key = { "facet:${group.key}:${it.value}" }) { option ->
                                val selection = draft.facets.firstOrNull { it.key == group.key }
                                val fixedValue = fixed.any { it.key == group.key && (option.value in it.include || option.value in it.exclude) }
                                FilterOptionRow(group.key, option, option.value in selection?.include.orEmpty(),
                                    option.value in selection?.exclude.orEmpty(), fixedValue) { excluded ->
                                    draft = draft.withFacet(group.key, option.value, excluded)
                                }
                            }
                        }
                        if (!review && pickedGroups.sumOf { it.second.size } > 120) item(key = "limit") {
                            SourceNotice("ضيّق البحث لعرض خيارات أخرى.")
                        }
                    }
                }
            }
            HorizontalDivider(color = viewerLine)
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                WorkButton(if (draft.count == 0) "تطبيق" else "تطبيق · ⁦${draft.count}⁩", ViewerGlyph.Check,
                    { apply(draft); dismiss() }, Modifier.weight(1f), enabled = canApply, primary = true)
                WorkButton("إعادة ضبط", ViewerGlyph.Reset, { draft = BrowseFilters(); review = false },
                    enabled = draft.count > 0)
            }
        }
    }
}

private fun filterTabLabel(label: String, count: Int) = if (count > 0) "$label · ⁦$count⁩" else label

private val filterMarks = Regex("[\\u0640\\u064B-\\u065F\\u0670]")
private val filterAlef = Regex("[أإآٱ]")
private fun normalizeFilterQuery(value: String) = value.trim().lowercase()
    .replace(filterMarks, "").replace(filterAlef, "ا").replace('ى', 'ي')

private fun FacetOption.matchesFilterQuery(term: String) =
    (listOf(label, value) + searchTerms.orEmpty()).any { normalizeFilterQuery(it).contains(term) }

@Composable
private fun FilterOptionRow(
    group: String, option: FacetOption, included: Boolean, excluded: Boolean, fixed: Boolean, choose: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp), color = colors.surface,
        border = BorderStroke(1.dp, if (included || excluded) colors.onSurface.copy(alpha = .24f) else viewerLine)) {
        Row(Modifier.padding(start = 11.dp, end = 5.dp, top = 2.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (group == WorkFacet.Genres.key) ViewerIcon(genreGlyph(option.value), colors.onSurfaceVariant, Modifier.size(16.dp))
            Text("⁨${option.label}⁩", Modifier.weight(1f), style = type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("⁦${option.count}⁩", Modifier.semantics { contentDescription = "${option.count} نتيجة" },
                color = colors.onSurfaceVariant, style = type.labelMedium)
            if (fixed) {
                Text("ثابت", Modifier.padding(horizontal = 5.dp, vertical = 10.dp), style = type.labelMedium,
                    color = colors.onSurfaceVariant)
            } else {
                WorkIconButton(if (included) "إلغاء تضمين ${option.label}" else "تضمين ${option.label}",
                    ViewerGlyph.Plus, { choose(false) }, Modifier.size(44.dp), active = included)
                WorkIconButton(if (excluded) "إلغاء استبعاد ${option.label}" else "استبعاد ${option.label}",
                    ViewerGlyph.Close, { choose(true) }, Modifier.size(44.dp), active = excluded)
            }
        }
    }
}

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
                    FilterChip(selected = draft.minimumRating == value && draft.maximumRating == 10,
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
