package io.nahhasio.client

import io.nahhasio.client.ui.ViewerField
import io.nahhasio.client.ui.ViewerChip
import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.ViewerActionStyle
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerSurfaceTokens
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.TorrentSourceChoice
import kotlin.math.roundToInt

internal enum class TorrentSort(val label: String) {
    Recommended("ترتيب المزوّد"), Seeders("الأكثر مشاركةً"), Smallest("الأقل حجمًا"), Quality("أعلى دقّة"),
}

internal data class TorrentFilters(
    val query: String = "",
    val provider: String? = null,
    val resolution: Int? = null,
    val language: String? = null,
    val audioTag: String? = null,
    val sort: TorrentSort = TorrentSort.Recommended,
    val codec: String? = null,
    val hdrOnly: Boolean = false,
) {
    fun apply(sources: List<TorrentSourceChoice>): List<TorrentSourceChoice> {
        val terms = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        val matching = sources.filter { source ->
            (provider == null || source.provider == provider) &&
                (resolution == null || source.resolution == resolution) &&
                (language == null || language in source.languages()) &&
                (audioTag == null || source.audioTag == audioTag) &&
                (codec == null || source.codec == codec) &&
                (!hdrOnly || source.hdr) &&
                (terms.isEmpty() || "${source.provider} ${source.playbackFacts()} ${source.languageFacts()}".let { facts ->
                    terms.all { term -> facts.contains(term, ignoreCase = true) }
                })
        }
        return when (sort) {
            TorrentSort.Recommended -> matching
            TorrentSort.Seeders -> matching.sortedByDescending { it.seeders ?: -1 }
            TorrentSort.Smallest -> matching.sortedBy { it.sizeBytes ?: Long.MAX_VALUE }
            TorrentSort.Quality -> matching.sortedWith(
                compareByDescending<TorrentSourceChoice> { it.resolution ?: -1 }.thenByDescending { it.seeders ?: -1 },
            )
        }
    }
}

internal fun TorrentSourceChoice.languages(): List<String> =
    reportedLanguages.orEmpty() + listOfNotNull("en".takeIf { englishInferred == true })

internal fun languageMarker(code: String): String = when (code) {
    "ar" -> "العربية"
    "en" -> "الإنجليزية"
    "es" -> "الإسبانية"
    "ja" -> "اليابانية"
    "fr" -> "الفرنسية"
    "de" -> "الألمانية"
    "ko" -> "الكورية"
    "zh" -> "الصينية"
    "hi" -> "الهندية"
    else -> code
}

internal fun audioLabel(tag: String): String = when (tag) {
    "dubbed" -> "مدبلج"
    "dual-audio" -> "صوت مزدوج"
    else -> tag
}

internal fun TorrentSourceChoice.languageFacts(): String = listOfNotNull(
    audioTag?.let(::audioLabel),
    reportedLanguages.orEmpty().joinToString("، ", transform = ::languageMarker).takeIf(String::isNotBlank),
    "≈ الإنجليزية (ترجيح)".takeIf { englishInferred == true },
).joinToString(" · ")

private fun TorrentSourceChoice.sourceFacts(): List<String> = listOfNotNull(
    resolution?.let { "⁦${it}p⁩" },
    codec?.let { "⁦$it⁩" },
    "HDR".takeIf { hdr },
    sizeBytes?.let(::sourceSizeLabel),
    seeders?.let { "مُشاركون حسب المزوّد: ⁦$it⁩" },
)

internal fun sourceSizeLabel(bytes: Long): String =
    if (bytes >= 1_000_000_000) {
        val tenths = (bytes / 100_000_000.0).roundToInt()
        "⁦${tenths / 10}.${tenths % 10} GB⁩"
    } else "⁦${(bytes / 1_000_000.0).roundToInt()} MB⁩"

private fun TorrentSourceChoice.playbackFacts(): String = sourceFacts().joinToString(" · ")

internal fun TorrentSourceChoice.face(label: String? = null) = PlaybackSourceFace(
    title = listOfNotNull(resolution?.let { "⁦${it}p⁩" }, codec?.let { "⁦$it⁩" }, "⁦HDR⁩".takeIf { hdr })
        .joinToString(" · ").ifEmpty { "مصدر تورنت" },
    category = "⁨$provider⁩ · خادم المنزل",
    facts = sourceFacts(),
    headingFacts = listOfNotNull(resolution?.let { "⁦${it}p⁩" }, codec?.let { "⁦$it⁩" }, "HDR"),
    note = languageFacts().takeIf(String::isNotBlank),
    label = label,
)

internal fun LazyListScope.torrentSourceRows(
    results: List<TorrentSourceChoice>,
    filters: TorrentFilters,
    card: @Composable (TorrentSourceChoice) -> Unit,
) {
    val groups = if (filters.sort == TorrentSort.Recommended && filters.provider == null)
        results.groupBy { it.provider }.takeIf { it.size > 1 } else null
    if (groups == null) {
        items(results, key = { it.id }) { card(it) }
    } else for ((provider, group) in groups) {
        item(key = "provider:$provider") {
            Text("⁨$provider⁩ · ⁦${group.size}⁩", Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
        items(group, key = { it.id }) { card(it) }
    }
}

@Composable
internal fun TorrentFilterBar(
    choices: List<TorrentSourceChoice>, filters: TorrentFilters, compact: Boolean = false,
    update: (TorrentFilters) -> Unit,
) {
    var expanded by remember(compact) { mutableStateOf(!compact) }
    val providers = choices.map { it.provider }.distinct()
    val resolutions = choices.mapNotNull { it.resolution }.distinct().sortedDescending()
    val languages = choices.flatMap { it.languages() }.distinct().sorted()
    val audioTags = choices.mapNotNull { it.audioTag }.distinct()
    if (providers.size > 1 || filters.provider != null) LazyRow(
        horizontalArrangement = Arrangement.spacedBy(ViewerSurfaceTokens.compactGap),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(listOf(null) + providers, key = { if (it == null) "all" else "provider:$it" }) { provider ->
            ViewerChip(selected = filters.provider == provider,
                onClick = { update(filters.copy(provider = provider)) },
                label = { Text(provider?.let { "⁨$it⁩" } ?: "كل المزوّدين") })
        }
    }
    if (compact) ViewerAction(style = ViewerActionStyle.Text, onClick = { expanded = !expanded }) {
        Text(if (expanded) "إخفاء خيارات التصفية" else "البحث والتصفية")
    }
    if (filters != TorrentFilters()) ViewerAction(style = ViewerActionStyle.Text, onClick = { update(TorrentFilters()) }) { Text("مسح كل عوامل التصفية") }
    if (!expanded) return
    ViewerField(filters.query, { update(filters.copy(query = it.take(100))) },
        Modifier.fillMaxWidth().padding(bottom = 8.dp), singleLine = true,
        label = "ابحث في المصادر")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (resolutions.isNotEmpty() || filters.resolution != null) {
            val label = { value: Int? -> value?.let { "⁦${it}p⁩" } ?: "كل الجودات" }
            ViewerChoice("الجودة", filters.resolution, listOf(null) + resolutions, label, Modifier.width(145.dp)) { update(filters.copy(resolution = it)) }
        }
        if (languages.isNotEmpty() || filters.language != null) {
            val label = { value: String? -> value?.let(::languageMarker) ?: "كل اللغات" }
            ViewerChoice("اللغة", filters.language, listOf(null) + languages, label, Modifier.width(145.dp)) { update(filters.copy(language = it)) }
        }
        if (audioTags.isNotEmpty() || filters.audioTag != null) {
            val label = { value: String? -> value?.let(::audioLabel) ?: "كل أنواع الصوت" }
            ViewerChoice("الصوت", filters.audioTag, listOf(null) + audioTags, label, Modifier.width(145.dp)) { update(filters.copy(audioTag = it)) }
        }
        ViewerChoice("الترتيب", filters.sort, TorrentSort.entries, { it.label }, Modifier.width(152.dp)) { update(filters.copy(sort = it)) }
    }
    Text("اللغة والدبلجة من وصف المصدر، وليستا فحصًا للمسارات.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(vertical = 5.dp))
}

@Composable
internal fun SourceNotice(message: String, busy: Boolean = false, error: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = ViewerSurfaceTokens.compactGap)
        .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(ViewerSurfaceTokens.controlGap),
        verticalAlignment = Alignment.CenterVertically) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(message, style = MaterialTheme.typography.bodyMedium,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
