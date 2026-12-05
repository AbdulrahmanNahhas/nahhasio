package io.nahhasio.client

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.TorrentSourceChoice
import kotlin.math.roundToInt

internal enum class TorrentSort(val label: String) {
    Recommended("ترتيب المزوّد"), Seeders("الأكثر مشاركةً"), Smallest("الأقل حجمًا"),
}

internal data class TorrentFilters(
    val query: String = "",
    val provider: String? = null,
    val resolution: Int? = null,
    val language: String? = null,
    val audioTag: String? = null,
    val sort: TorrentSort = TorrentSort.Recommended,
) {
    fun apply(sources: List<TorrentSourceChoice>): List<TorrentSourceChoice> {
        val query = query.trim()
        val matching = sources.filter { source ->
            (provider == null || source.provider == provider) &&
                (resolution == null || source.resolution == resolution) &&
                (language == null || language in source.languages()) &&
                (audioTag == null || source.audioTag == audioTag) &&
                (query.isBlank() || "${source.provider} ${source.playbackFacts()} ${source.languageFacts()}".contains(query, ignoreCase = true))
        }
        return when (sort) {
            TorrentSort.Recommended -> matching
            TorrentSort.Seeders -> matching.sortedByDescending { it.seeders ?: -1 }
            TorrentSort.Smallest -> matching.sortedBy { it.sizeBytes ?: Long.MAX_VALUE }
        }
    }
}

private fun TorrentSourceChoice.languages(): List<String> =
    reportedLanguages.orEmpty() + listOfNotNull("en".takeIf { englishInferred == true })

private fun languageMarker(code: String): String = when (code) {
    "ar" -> "🌐 العربية"
    "en" -> "🇬🇧 الإنجليزية"
    "es" -> "🇪🇸 الإسبانية"
    "ja" -> "🇯🇵 اليابانية"
    "fr" -> "🇫🇷 الفرنسية"
    "de" -> "🇩🇪 الألمانية"
    "ko" -> "🇰🇷 الكورية"
    "zh" -> "🌐 الصينية"
    "hi" -> "🇮🇳 الهندية"
    else -> code
}

private fun audioLabel(tag: String): String = when (tag) {
    "dubbed" -> "مدبلج"
    "dual-audio" -> "صوت مزدوج"
    else -> tag
}

internal fun TorrentSourceChoice.languageFacts(): String = listOfNotNull(
    audioTag?.let(::audioLabel),
    reportedLanguages.orEmpty().joinToString("، ", transform = ::languageMarker).takeIf(String::isNotBlank),
    "≈ الإنجليزية (ترجيح)".takeIf { englishInferred == true },
).joinToString(" · ")

internal fun TorrentSourceChoice.playbackFacts(): String = listOfNotNull(
    resolution?.let { "⁦${it}p⁩" },
    codec?.let { "⁦$it⁩" },
    "HDR".takeIf { hdr },
    sizeBytes?.let {
        if (it >= 1_000_000_000) {
            val tenths = (it / 100_000_000.0).roundToInt()
            "⁦${tenths / 10}.${tenths % 10} GB⁩"
        } else "⁦${(it / 1_000_000.0).roundToInt()} MB⁩"
    },
    seeders?.let { "مُشاركون حسب المزوّد: ⁦$it⁩" },
).joinToString(" · ")

@Composable
internal fun TorrentFilterBar(
    choices: List<TorrentSourceChoice>, filters: TorrentFilters, update: (TorrentFilters) -> Unit,
) {
    OutlinedTextField(filters.query, { update(filters.copy(query = it)) },
        Modifier.fillMaxWidth().padding(bottom = 8.dp), singleLine = true,
        label = { Text("ابحث في المصادر") })
    val providers = choices.map { it.provider }.distinct()
    val resolutions = choices.mapNotNull { it.resolution }.distinct().sortedDescending()
    val languages = choices.flatMap { it.languages() }.distinct().sorted()
    val audioTags = choices.mapNotNull { it.audioTag }.distinct()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (providers.size > 1 || filters.provider != null) {
            ViewerChoice("المزوّد", filters.provider, listOf(null) + providers,
                { it ?: "كل المزوّدين" }, Modifier.width(145.dp)) { update(filters.copy(provider = it)) }
        }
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
        if (filters != TorrentFilters()) TextButton(onClick = { update(TorrentFilters()) }) { Text("مسح") }
    }
    Text("اللغة والدبلجة من وصف المصدر، وليستا فحصًا للمسارات.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(vertical = 5.dp))
}
