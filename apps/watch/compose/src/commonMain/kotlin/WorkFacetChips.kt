package io.nahhasio.client

import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerPill
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Vocabulary

internal enum class WorkFacet(val key: String, val label: String) {
    Genres("genres", "الأنواع الفنية"), Tones("tones", "الطابع"), Tags("tags", "الوسوم"),
    Languages("languages", "لغات العمل"), DubLanguages("dubLanguages", "لغات الدبلجة"), Countries("countries", "البلدان"),
}

internal data class WorkFacetChip(
    val facet: WorkFacet, val value: String, val label: String, val icon: ViewerGlyph? = null,
)

internal fun genreGlyph(slug: String): ViewerGlyph = when (slug) {
    "action", "war" -> ViewerGlyph.Swords
    "adventure" -> ViewerGlyph.Browse
    "comedy", "drama", "slice-of-life" -> ViewerGlyph.People
    "crime", "mystery" -> ViewerGlyph.Search
    "fantasy", "supernatural" -> ViewerGlyph.Star
    "historical" -> ViewerGlyph.Book
    "horror", "psychological" -> ViewerGlyph.Warning
    "music" -> ViewerGlyph.Music
    "romance" -> ViewerGlyph.Heart
    "science-fiction", "mecha" -> ViewerGlyph.Orbit
    "sports" -> ViewerGlyph.Award
    "thriller" -> ViewerGlyph.Clock
    else -> ViewerGlyph.Bookmark
}

internal fun vocabularyChips(facet: WorkFacet, terms: List<Vocabulary>): List<WorkFacetChip> =
    terms.distinctBy { it.slug }.filter { it.slug.isNotBlank() }.map { term ->
        val label = when (facet) {
            WorkFacet.Genres -> term.workGenreLabel()
            WorkFacet.Countries -> countryLabel(term)
            else -> term.labelAr.ifBlank { term.labelEn }
        }
        WorkFacetChip(facet, term.slug, label.ifBlank { term.slug }, genreGlyph(term.slug).takeIf { facet == WorkFacet.Genres })
    }

internal fun languageChips(languages: List<String>, facet: WorkFacet = WorkFacet.Languages): List<WorkFacetChip> =
    languages.filter(String::isNotBlank).distinct().map { WorkFacetChip(facet, it, workLanguage(it)) }

private val commonCountries = mapOf("JP" to "اليابان", "US" to "الولايات المتحدة", "GB" to "المملكة المتحدة",
    "KR" to "كوريا الجنوبية", "CN" to "الصين", "FR" to "فرنسا", "EG" to "مصر", "SA" to "السعودية",
    "DE" to "ألمانيا", "CA" to "كندا", "IT" to "إيطاليا", "IN" to "الهند")

private fun countryLabel(term: Vocabulary): String {
    val label = term.labelAr.ifBlank { term.labelEn }
    val region = listOf(term.slug, term.labelEn, label).firstOrNull { it.matches(Regex("[A-Za-z]{2}")) }?.uppercase()
        ?: return label
    val flag = region.map { "\uD83C${(0xDDE6 + it.code - 'A'.code).toChar()}" }.joinToString("")
    val name = if (label.isBlank() || label.equals(region, ignoreCase = true)) commonCountries[region] ?: region else label
    return "$flag $name"
}

@Composable
internal fun WorkFacetChips(chips: List<WorkFacetChip>, model: ViewerViewModel) {
    if (chips.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        chips.forEach { chip ->
            ViewerPill({ model.browseWorkFacet(chip.facet, chip.value) }) {
                chip.icon?.let { ViewerIcon(it, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(15.dp)) }
                Text("⁨${chip.label}⁩", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
