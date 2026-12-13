package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.TorrentSourceChoice
import io.nahhasio.client.ui.*

internal data class DownloadRequest(
    val workId: String, val installmentId: String, val episodeId: String?,
    val linked: Boolean, val sourceId: String? = null, val downloadKey: String? = null,
) {
    fun status() = DeviceDownloadStatus(workId, installmentId, episodeId, sourceId = sourceId,
        downloadKey = downloadKey, linked = linked)
}

internal fun DeviceDownload.matches(target: LinkedTarget) =
    workId == target.workId && installmentId == target.installmentId && episodeId == target.episodeId

internal data class SeasonDownloadEpisode(
    val episode: Episode,
    val completed: DeviceDownload? = null,
    val partial: PartialDeviceDownload? = null,
    val linked: LinkedFile? = null,
    val torrentAllowed: Boolean = false,
    val sources: List<TorrentSourceChoice> = emptyList(),
) {
    val selectable get() = completed == null && (linked != null || torrentAllowed)
    val hasSource get() = linked != null || sources.isNotEmpty()
}

internal data class SeasonPack(val key: String, val provider: String, val episodes: Int)

internal data class SeasonDownloadPlan(
    val workId: String, val installmentId: String, val title: String, val episodes: List<SeasonDownloadEpisode>,
    val selected: Set<String> = emptySet(), val loading: Boolean = false, val searched: Boolean = false,
    val packKey: String? = null, val error: ViewerError? = null, val availableBytes: Long? = null,
) {
    val selectedEpisodes get() = episodes.filter { it.selectable && it.episode.id in selected }

    val packs get() = episodes.flatMap { row -> row.sources.map { row.episode.id to it } }
        .filter { (_, source) -> source.packKey != null && source.fileKey != null }
        .groupBy { (_, source) -> checkNotNull(source.packKey) }
        .mapNotNull { (key, choices) ->
            // Reject ambiguous mappings, including the same file offered for different episodes.
            val mappings = choices.groupBy({ it.first }, { it.second.fileKey })
            if (mappings.size < 2 || mappings.values.any { it.distinct().size != 1 } ||
                mappings.values.map { it.first() }.distinct().size != mappings.size
            ) null else SeasonPack(key, choices.first().second.provider, mappings.size)
        }.sortedByDescending { it.episodes }

    fun sourceFor(row: SeasonDownloadEpisode): TorrentSourceChoice? =
        row.sources.firstOrNull { packKey != null && it.packKey == packKey }
            ?: row.sources.firstOrNull { it.downloadKey == row.partial?.record?.fileId }
            ?: if (row.linked == null) row.sources.maxByOrNull { it.seeders ?: 0 } else null

    val ready get() = selectedEpisodes.isNotEmpty() && selectedEpisodes.all { it.linked != null || sourceFor(it) != null }
}

@Composable
internal fun SeasonDownloadDialog(plan: SeasonDownloadPlan, state: ViewerState, model: ViewerViewModel) {
    val selected = plan.selectedEpisodes
    val sources = selected.associate { it.episode.id to plan.sourceFor(it) }
    val reusableBytes = { row: SeasonDownloadEpisode, key: String? ->
        row.partial?.takeIf { it.record.fileId == key }?.bytes ?: 0L
    }
    val exactBytes = selected.sumOf { row ->
        if (sources[row.episode.id] != null) 0L
        else (row.linked?.size ?: 0L) - reusableBytes(row, row.linked?.id)
    }
    val torrentEstimates = selected.mapNotNull { row ->
        sources[row.episode.id]?.let { source ->
            (source.packKey ?: source.id) to (source.sizeBytes ?: 0L).coerceIn(0L, 1024L * maximumDeviceVideo)
        }
    }.groupBy({ it.first }, { it.second }).values.sumOf { it.max() }
    val unresolved = selected.count { row ->
        val source = sources[row.episode.id]
        if (source != null) source.sizeBytes == null else row.linked == null
    }
    val packs = plan.packs
    ViewerPanelDialog(model::closeSeasonDownload, Modifier.widthIn(max = 630.dp).fillMaxWidth(.94f).fillMaxHeight(.88f)) {
        Text("تنزيل الموسم", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text("⁨${plan.title}⁩ · ⁦${plan.episodes.count { it.completed != null }}⁩ حلقة على الجهاز")
        if (plan.loading) Status(if (plan.episodes.any { it.selectable }) "جارٍ البحث عن مصادر الحلقات والحزم…"
            else "جارٍ فحص الملفات على الجهاز وخادم المنزل…")
        plan.error?.let { Status(it.message, error = true) }
        if (plan.episodes.any { it.torrentAllowed && it.completed == null }) {
            WorkButton(if (plan.searched) "إعادة البحث عن حزم الموسم" else "البحث عن حزم الموسم ومصادر الحلقات",
                ViewerGlyph.Search, model::findSeasonSources, enabled = !plan.loading && !state.busy)
        }
        if (packs.isNotEmpty()) {
            val options = listOf(SeasonPack("", "", 0)) + packs
            ViewerChoice("مصدر التنزيل", options.firstOrNull { it.key == plan.packKey } ?: options.first(), options,
                { if (it.key.isEmpty()) "أفضل مصدر لكل حلقة" else "حزمة ⁨${it.provider}⁩ · ⁦${it.episodes}⁩ حلقات" },
                Modifier.fillMaxWidth(), leading = ViewerGlyph.Layers, choose = { model.chooseSeasonPack(it.key) })
        } else if (plan.searched && !plan.loading) {
            Status("لم تظهر حزمة تربط أكثر من حلقة بملفات مميّزة. يمكنك تنزيل الحلقات المتاحة منفردة.")
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(plan.episodes, key = { it.episode.id }) { row ->
                val source = plan.sourceFor(row)
                val description = when {
                    row.completed != null -> "على الجهاز · ${sourceSizeLabel(row.completed.size)}"
                    row.partial != null -> "محفوظ جزئيًا · ${sourceSizeLabel(row.partial.bytes)}"
                    source != null -> if (plan.packKey != null && source.packKey == plan.packKey) "من حزمة الموسم" else "من التورنت"
                    row.linked != null -> "ملف المنزل · ${sourceSizeLabel(row.linked.size)}"
                    row.episode.releaseState == Episode.ReleaseState.upcoming -> "لم تصدر بعد"
                    row.torrentAllowed && !plan.searched -> "يتطلّب البحث عن مصدر"
                    else -> "لا يوجد مصدر تنزيل متاح"
                }
                DesignPanel(Modifier.fillMaxWidth(), highlighted = row.episode.id in plan.selected) {
                    Text("⁨${row.episode.displayTitle()}⁩", style = MaterialTheme.typography.titleMedium)
                    Text(description, color = Design.current.colors.muted, style = MaterialTheme.typography.bodyMedium)
                    if (row.selectable) {
                        val checked = row.episode.id in plan.selected
                        DesignAction(if (checked) "إلغاء تحديد الحلقة" else "تحديد الحلقة", { model.toggleSeasonEpisode(row.episode.id) },
                            tone = ActionTone.Secondary, icon = if (checked) ViewerGlyph.Check else ViewerGlyph.Download,
                            selected = checked, enabled = !plan.loading)
                    }
                }
            }
        }
        if (selected.isNotEmpty()) {
            val estimates = listOfNotNull(
                "ملفات المنزل: ${sourceSizeLabel(exactBytes)}".takeIf { exactBytes > 0 },
                "أحجام أفاد بها المزوّد: نحو ${sourceSizeLabel(torrentEstimates)} (قد تشمل الحزمة كاملة)".takeIf { torrentEstimates > 0 },
                "⁦$unresolved⁩ دون حجم معروف".takeIf { unresolved > 0 },
                plan.availableBytes?.let { "متاح للتنزيل: ${sourceSizeLabel(it)}" },
            )
            Text((listOf("⁦${selected.size}⁩ محدّدة") + estimates).joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        }
        val knownSpaceShortage = plan.availableBytes?.let { exactBytes > it } == true
        if (knownSpaceShortage) Status("المساحة المتاحة لا تكفي لملفات المنزل المحدّدة.", error = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            WorkButton("تنزيل المحدّد", ViewerGlyph.Download, model::startSeasonDownload, primary = true,
                enabled = plan.ready && !plan.loading && !state.busy && state.transfer?.running != true && !knownSpaceShortage)
            WorkButton("إغلاق", ViewerGlyph.Close, model::closeSeasonDownload)
        }
    }
}
