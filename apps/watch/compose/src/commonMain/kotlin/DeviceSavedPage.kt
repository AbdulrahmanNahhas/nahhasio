package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.ViewerUnitState
import io.nahhasio.client.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SavedPosterCard(
    entry: SavedWorkEntry, state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    modifier: Modifier = Modifier, open: () -> Unit,
) {
    val poster by rememberSavedPoster(entry, state, model, decodeImage)
    val status = when {
        !entry.availableOffline -> "تحتاج النسخة إلى التحقّق"
        (entry.pendingCount ?: 0) > 0 -> "تغييرات محلية غير متزامنة"
        else -> "البيانات والصورة محفوظتان"
    }
    WorkPosterCard(entry.title, status, poster, modifier, enabled = !state.busy,
        onClickLabel = "فتح النسخة المحفوظة", open = open)
}

@Composable
private fun rememberSavedPoster(
    entry: SavedWorkEntry, state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
): State<ImageBitmap?> = produceState(null, entry.id, entry.authorizedUntil, state.library, state.viewerAccountId) {
    value = null
    val bytes = model.savedPoster(entry.id)
    value = withContext(Dispatchers.Default) { bytes?.let { runCatching { decodeImage(it) }.getOrNull() } }
}

@Composable
internal fun DeviceSavedPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState,
    decodeImage: (ByteArray) -> ImageBitmap?,
) {
    var query by remember(state.viewerAccountId) { mutableStateOf("") }
    val saved = state.savedDetail
    val columns = if (saved != null) 1 else ((layout.width - layout.gutter * 2) / 170.dp).toInt().coerceIn(2, 7)
    DiscoveryGrid(layout, grid, columns) {
        fullWidth("saved-heading") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.canGoBack && (saved != null || state.offlineOnly)) WorkBack(model::back)
                if (saved == null) {
                    ViewerPageHeading(ViewerDestination.DeviceSaved.label, "بيانات الأعمال وصورها التي احتفظت بها للتصفّح دون اتصال.",
                        ViewerDestination.DeviceSaved.glyph)
                    if (!state.offlineOnly) LibraryNavigation(ViewerDestination.DeviceSaved, model)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ViewerField(query, { query = it.take(100) }, Modifier.weight(1f).widthIn(max = 520.dp),
                            label = "البحث في الأعمال المحفوظة")
                        DesignBadge("⁦${state.deviceSaved.orEmpty().size}⁩ أعمال")
                    }
                } else {
                    SavedWorkHeader(saved, state, model, layout, decodeImage)
                }
                if (state.offlineOnly) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkButton("إعادة الاتصال", ViewerGlyph.Server, model::reconnectRemembered, enabled = !state.busy)
                    WorkButton("التنزيلات", ViewerGlyph.Download, { model.navigate(ViewerDestination.Downloads) })
                    WorkButton("إغلاق مكتبة الجهاز", ViewerGlyph.Back, model::leaveOffline, enabled = !state.busy)
                }
                state.offlineNotice?.let { Status(it) }
                if (state.busy) Status("جارٍ التحميل…")
                state.error?.let { Status(it.message, error = true) }
            }
        }
        if (saved == null) {
            val matching = state.deviceSaved.orEmpty().filter { it.matches(query) }
            items(matching, key = SavedWorkEntry::id) { entry ->
                SavedPosterCard(entry, state, model, decodeImage) { model.openDeviceSaved(entry.id) }
            }
            if (!state.busy && matching.isEmpty()) fullWidth("saved-empty") {
                DesignEmpty(if (query.isBlank()) "لم تحفظ أي عمل بعد" else "لا توجد أعمال مطابقة",
                    if (query.isBlank()) "استخدم علامة الحفظ على غلاف العمل أو في صفحته." else "جرّب عنوانًا آخر أو امسح البحث.",
                    ViewerGlyph.Bookmark)
            }
        } else {
            val releases = saved.work.installments.associateBy { it.id }
            val episodes = releases.mapValues { (_, part) -> part.episodes.associateBy { it.id } }
            val units = saved.viewing.units.filter(ViewerUnitState::isReleased)
            if (units.isNotEmpty()) fullWidth("saved-watch-heading") {
                Text("حالة مشاهدة الحلقات والإصدارات", style = MaterialTheme.typography.titleLarge)
            }
            items(units, key = { "${it.installmentId}:${it.episodeId.orEmpty()}" }) { unit ->
                val part = releases[unit.installmentId]
                val episode = episodes[unit.installmentId]?.get(unit.episodeId)
                val label = episode?.displayTitle() ?: part?.displayTitle() ?: saved.entry.title
                val change = saved.pending.firstOrNull { it.matches(unit) }
                val watched = change?.watchedOnDevice(unit) ?: unit.isPlayed
                val file = state.downloadFor(saved.entry.id, unit.installmentId, unit.episodeId)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("⁨$label⁩", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (file != null) WorkIconButton("شاهد من الجهاز", ViewerGlyph.Play, { model.openDeviceDownload(file) },
                        enabled = !state.busy && (!state.offlineOnly || file.availableOffline))
                    WorkIconButton(if (watched) "إلغاء علامة المشاهدة" else "تعيين كمُشاهد", ViewerGlyph.Tick,
                        { model.queueOfflineWatch(unit, !watched) }, enabled = !state.busy, active = watched)
                }
            }
        }
    }
}

@Composable
private fun SavedWorkHeader(
    saved: SavedWork, state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val poster by rememberSavedPoster(saved.entry, state, model, decodeImage)
    var removing by remember(saved.entry.id) { mutableStateOf(false) }
    var discarding by remember(saved.entry.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (layout.narrow) 12.dp else 22.dp)) {
        poster?.let { Image(it, null, Modifier.width(if (layout.narrow) 80.dp else 124.dp).aspectRatio(2f / 3), contentScale = ContentScale.Crop) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ViewerPageHeading(saved.entry.title, "نسخة محفوظة على هذا الجهاز", ViewerGlyph.Bookmark)
            saved.work.summary.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = if (layout.narrow) 4 else 6,
                    overflow = TextOverflow.Ellipsis)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (saved.pending.isNotEmpty()) DesignBadge("⁦${saved.pending.size}⁩ تغييرات محلية غير متزامنة")
                if (!state.offlineOnly) WorkButton("فتح صفحة العمل", ViewerGlyph.Browse,
                    { model.openWork(saved.entry.id) }, enabled = !state.busy)
                if (saved.pending.isNotEmpty()) {
                    if (!state.offlineOnly) WorkButton("مزامنة", ViewerGlyph.Reset, model::syncDeviceSaved, enabled = !state.busy)
                    WorkButton("تجاهل التغييرات", ViewerGlyph.Back, { discarding = true }, enabled = !state.busy)
                }
                WorkButton("إلغاء الحفظ", ViewerGlyph.FilledBookmark, { removing = true }, enabled = !state.busy && saved.pending.isEmpty())
            }
        }
    }
    if (removing) ConfirmDeviceSave(saved.entry.title, saved = true, state.busy, dismiss = { removing = false }) {
        removing = false
        model.removeDeviceSaved(saved.entry.id)
    }
    if (discarding) ViewerConfirmation("تجاهل تغييرات المشاهدة؟", "تجاهل", ViewerGlyph.Back, state.busy,
        dismiss = { discarding = false }, confirm = { discarding = false; model.discardOfflineWatch() }) {
        Text("ستُزال التغييرات المحلية التي لم تُزامن مع الخادم.")
    }
}
