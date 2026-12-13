package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.FacetGroup
import io.nahhasio.client.ui.*

@Composable
internal fun AppliedBrowseFilters(
    options: BrowseOptions, groups: Map<String, FacetGroup>, clear: Boolean = true, change: (BrowseOptions) -> Unit,
) {
    val filters = options.filters
    if (options.watch == BrowseWatch.All && !options.releasedOnly && !options.publicOnly && filters.count == 0) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (options.watch != BrowseWatch.All && !options.hasAdvancedWatch) AppliedFilter(options.watch.label, ViewerGlyph.Eye) {
            change(options.copy(watch = BrowseWatch.All))
        }
        if (options.releasedOnly) AppliedFilter("صدر بالفعل", ViewerGlyph.Calendar) {
            change(options.copy(releasedOnly = false))
        }
        if (options.publicOnly || filters.privacy != BrowsePrivacy.Public) {
            AppliedFilter(if (options.publicOnly) "الأعمال العامة" else filters.privacy.label, ViewerGlyph.Lock) {
                change(options.copy(publicOnly = false, filters = filters.copy(privacy = BrowsePrivacy.Public)))
            }
        }
        if (filters.yearFrom != null || filters.yearTo != null) {
            val label = when {
                filters.yearFrom == null -> "حتى ⁦${filters.yearTo}⁩"
                filters.yearTo == null -> "من ⁦${filters.yearFrom}⁩"
                else -> "⁦${filters.yearFrom} – ${filters.yearTo}⁩"
            }
            AppliedFilter("الإصدار: $label", ViewerGlyph.Calendar) {
                change(options.copy(filters = filters.copy(yearFrom = null, yearTo = null)))
            }
        }
        if (filters.minimumRating > 0 || filters.maximumRating < 10) {
            AppliedFilter("التقييم العام: ⁦${filters.minimumRating} – ${filters.maximumRating}⁩", ViewerGlyph.Star) {
                change(options.copy(filters = filters.copy(minimumRating = 0, maximumRating = 10)))
            }
        }
        for ((criterion, value) in filters.minimumScores) {
            AppliedFilter("${criterion.label}: ⁦$value⁩ فأعلى", ViewerGlyph.Star) {
                change(options.copy(filters = filters.withScore(criterion, 0)))
            }
        }
        for (facet in filters.facets) {
            val group = groups[facet.key]
            for (selection in facet.selectedOptions(group)) {
                val localized = browseOptionLabel(facet.key, selection.value, selection.label)
                val value = localized.takeUnless { group?.options?.none { option -> option.value == selection.value } != false &&
                    localized == selection.value && (isServerId(it) || it.matches(rawFacetSlug)) }
                    ?: group?.label ?: facetFallbackLabels[facet.key] ?: "خيار تصفية"
                val prefix = if (selection.excluded) "استبعاد" else "تضمين"
                AppliedFilter("$prefix: ⁨$value⁩", browseFacetIcon(facet.key), selection.excluded) {
                    change(options.copy(filters = filters.withFacet(facet.key, selection.value, selection.excluded)))
                }
            }
        }
        if (clear) WorkButton("مسح التصفية", ViewerGlyph.Reset, {
            change(options.copy(watch = BrowseWatch.All, releasedOnly = false, publicOnly = false, filters = BrowseFilters()))
        }, compact = true)
    }
}

private val rawFacetSlug = Regex("[a-z0-9]+(?:[-_][a-z0-9]+)*")
private val facetFallbackLabels = mapOf(
    "planets" to "الكواكب", "genres" to "الأنواع", "tones" to "الطابع", "tags" to "الوسوم",
    "countries" to "البلدان", "people" to "الصنّاع", "contributors" to "الصنّاع", "studios" to "الاستوديوهات",
    "languages" to "اللغات", "dubLanguages" to "لغات الدبلجة", "kinds" to "أنواع الأعمال",
)

@Composable
private fun AppliedFilter(label: String, icon: ViewerGlyph, excluded: Boolean = false, remove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (excluded) colors.error else colors.primary
    ViewerChip(true, remove, label = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, Modifier.widthIn(max = 224.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            ViewerIcon(ViewerGlyph.Close, tint, Modifier.size(14.dp))
        }
    }, modifier = Modifier.semantics { contentDescription = "إزالة عامل التصفية: $label" },
        leadingIcon = { ViewerIcon(icon, tint, Modifier.size(16.dp)) })
}
