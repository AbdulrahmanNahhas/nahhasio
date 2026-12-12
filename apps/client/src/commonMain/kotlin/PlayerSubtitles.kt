package io.nahhasio.client

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

internal const val subtitleLimit = 2 * 1024 * 1024
private val subdlId = Regex("[A-Za-z0-9_-]{1,96}")

@Serializable
internal enum class SubtitleLanguage(val label: String, val wire: String) {
    Arabic("العربية", "ar"), English("الإنجليزية", "en"), French("الفرنسية", "fr"), Spanish("الإسبانية", "es"),
}

internal enum class SubtitleProvider(val label: String) { OpenSubtitles("OpenSubtitles"), SubDl("SubDL") }

@Serializable
internal data class SubtitleQuery(
    val query: String,
    val language: String,
    val page: Int = 1,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val imdbId: String? = null,
    val tmdbId: Int? = null,
)

@Serializable
internal data class SubtitleChoice(
    val fileId: JsonPrimitive,
    val release: String,
    val fileName: String,
    val language: String,
    val releaseId: String? = null,
    val machineTranslated: Boolean = false,
    val aiTranslated: Boolean = false,
) {
    fun validFor(provider: SubtitleProvider): Boolean = when (provider) {
        SubtitleProvider.OpenSubtitles -> !fileId.isString && fileId.content.toLongOrNull()
            ?.let { it in 1..9_007_199_254_740_991L } == true
        SubtitleProvider.SubDl -> fileId.isString && subdlId.matches(fileId.content) && releaseId?.let(subdlId::matches) == true
    }

}

@Serializable
internal data class SubtitleResults(val items: List<SubtitleChoice>, val page: Int, val totalPages: Int)

internal data class PlayerSubtitleContext(
    val storageKey: String?,
    val initialQuery: String,
    val lookup: (suspend (SubtitleProvider, String, SubtitleLanguage, Int) -> SubtitleResults)? = null,
    val download: (suspend (SubtitleProvider, SubtitleChoice) -> ByteArray)? = null,
)

internal val LocalPlayerSubtitleContext = staticCompositionLocalOf<PlayerSubtitleContext?> { null }
