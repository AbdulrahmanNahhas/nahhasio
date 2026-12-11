package io.nahhasio.client

import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.WorkDetail

@Composable
internal fun ReleaseDetails(work: WorkDetail, part: Installment, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?) {
    val status = if (part.releaseState == Installment.ReleaseState.upcoming) "قريبًا"
        else statusLabel(part.status.value) ?: statusLabel(part.releaseState.value)
    val languages = languageChips(workLanguageCodes(work, part))
    val rating = remember(part.scores) { installmentScore(criterionScores(part.scores)) }
    val facts = listOfNotNull(
        part.releaseDate?.let { "تاريخ الإصدار" to it.replace('-', '/') },
        status?.let { "الحالة" to it },
        part.runtimeMinutes?.let { "المدة" to "⁦$it⁩ دقيقة" },
        part.episodes.size.takeIf { it > 0 }?.let { "الحلقات" to it.toString() },
        rating?.let { "التقييم" to "$it / 10" },
    )
    if (facts.isNotEmpty() || languages.isNotEmpty()) {
        val languageCell: (@Composable () -> Unit)? = if (languages.isEmpty()) null else ({
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("اللغات", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                WorkFacetChips(languages, model)
            }
        })
        WorkFactGrid(facts, trailing = languageCell)
    }

    val classification = part.classification
    val changed = listOfNotNull(
        workAge(classification.age).takeIf { classification.age != work.age }?.let { "الفئة العمرية" to it },
        audienceLabel(classification.audience.value).takeIf { classification.audience.value != work.audience.value }?.let { "الجمهور" to it },
        guideRiskLabel(classification.sexualityRisk.value).takeIf { classification.sexualityRisk.value != work.sexualityRisk.value }?.let { "المحتوى الجنسي" to it },
        guideRiskLabel(classification.behavioralRisk.value).takeIf { classification.behavioralRisk.value != work.behavioralRisk.value }?.let { "العنف والسلوك" to it },
        guideRiskLabel(classification.theologyRisk.value).takeIf { classification.theologyRisk.value != work.theologyRisk.value }?.let { "الموضوعات العقدية" to it },
    )
    if (changed.isNotEmpty()) ReleaseDetailsGroup("تصنيف هذا الإصدار") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(19.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            changed.forEach { (label, value) -> WorkFact(label, value) }
        }
    }
    val tracks = part.mediaFiles.flatMap { it.tracks }
    fun trackLanguages(kind: String) = tracks.filter { it.kind.value == kind }.mapNotNull { it.language?.takeIf(String::isNotBlank) }
        .map(::workLanguage).distinct()
    val audio = trackLanguages("audio")
    val subtitles = trackLanguages("subtitle")
    if (audio.isNotEmpty() || subtitles.isNotEmpty()) ReleaseDetailsGroup("مسارات الفيديو المسجّل") {
        if (audio.isNotEmpty()) {
            Text("الصوت", style = MaterialTheme.typography.labelMedium)
            WorkTags(audio, compact = true)
        }
        if (subtitles.isNotEmpty()) {
            Text("الترجمة", style = MaterialTheme.typography.labelMedium)
            WorkTags(subtitles, compact = true)
        }
    }

    val sharedLinks = work.externalReferences.mapNotNull { releaseReference(it.url) }.toSet()
    val refs = part.externalReferences.mapNotNull { ref ->
        releaseReference(ref.url)?.takeUnless(sharedLinks::contains)?.let { it to ref.provider.ifBlank { "مرجع الإصدار" } }
    }.distinctBy { it.first }
    val ids = part.externalIds
    val sharedIds = work.externalIds
    val coveredIds = part.externalReferences.filter { ref -> refs.any { it.first == releaseReference(ref.url) } }
        .map { it.externalId }.toSet()
    val distinctIds = listOfNotNull(
        ids.imdbId?.takeIf { it != sharedIds.imdbId }?.let { "IMDb" to it },
        ids.tmdbId?.takeIf { it != sharedIds.tmdbId }?.let { "TMDB" to it.toString() },
        ids.anilistId?.takeIf { it != sharedIds.anilistId }?.let { "AniList" to it.toString() },
        ids.malId?.takeIf { it != sharedIds.malId }?.let { "MyAnimeList" to it.toString() },
    ).filterNot { it.second in coveredIds }
    if (refs.isNotEmpty() || distinctIds.isNotEmpty()) {
        val uri = LocalUriHandler.current
        ReleaseDetailsGroup("مراجع الإصدار") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                refs.forEach { (url, label) -> WorkButton(label, ViewerGlyph.External, { runCatching { uri.openUri(url) } }) }
                distinctIds.forEach { (label, id) -> WorkFact(label, id) }
            }
        }
    }
    val sharedArtwork = work.artwork.map { it.id to it.role.value }.toSet()
    val artwork = part.artwork.filter { it.role.value != "poster" && (it.id to it.role.value) !in sharedArtwork }
    if (artwork.isNotEmpty()) ReleaseDetailsGroup("صور الإصدار") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            artwork.take(8).forEach { image ->
                val bitmap by rememberCatalogBitmapId(image.id, 320, model, decodeImage)
                Surface(Modifier.width(136.dp).aspectRatio(16f / 9f), shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, viewerLine)) {
                    bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                }
            }
        }
    }
    part.summary.trim().takeIf { it.isNotBlank() && it != work.summary.trim() }?.let {
        ReleaseDetailsGroup("الملخّص") { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun ReleaseDetailsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, viewerLine),
            color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp), content = content)
        }
    }
}

internal fun releaseReference(raw: String?): String? {
    if (raw == null || raw.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
    if (!raw.startsWith("https://", ignoreCase = true) && !raw.startsWith("http://", ignoreCase = true)) return null
    val url = runCatching { Url(raw) }.getOrNull() ?: return null
    return raw.takeIf { url.protocol in setOf(URLProtocol.HTTP, URLProtocol.HTTPS) && url.host.isNotBlank() && url.user == null }
}
