package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.ViewerUnitState
import io.nahhasio.client.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64

@Composable
internal fun DeviceSavedPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState,
    decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val saved = state.savedDetail
    var query by remember { mutableStateOf("") }
    var removing by remember(saved?.entry?.id) { mutableStateOf(false) }
    var discarding by remember(saved?.entry?.id) { mutableStateOf(false) }
    val posterText = saved?.posterBase64
    val poster by produceState<ImageBitmap?>(null, posterText) {
        value = withContext(Dispatchers.Default) {
            posterText?.let { runCatching { decodeImage(Base64.decode(it)) }.getOrNull() }
        }
    }
    DiscoveryGrid(layout, grid, columns = if (saved != null || layout.narrow) 1 else 3) {
        fullWidth("device-saved-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.canGoBack) WorkBack(model::back)
                if (state.offlineOnly) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        WorkButton("إعادة الاتصال", ViewerGlyph.Server, model::resumeRemembered, enabled = !state.busy)
                        WorkButton("تنزيلات الجهاز", ViewerGlyph.Download, { model.navigate(ViewerDestination.DeviceDownloads) })
                        WorkButton("إغلاق مكتبة الجهاز", ViewerGlyph.Back, model::leaveOffline, enabled = !state.busy)
                    }
                }
                ViewerPageHeading(saved?.entry?.title ?: "المحفوظ على هذا الجهاز",
                    if (state.offlineOnly) "وضع عدم الاتصال" else "نسخ للأعمال وصورها وحالة مشاهدتها", ViewerGlyph.Bookmark)
                if (saved == null) {
                    ViewerField(query, { query = it.take(100) }, Modifier.fillMaxWidth(), label = "البحث في الأعمال المحفوظة")
                } else {
                    val work = saved.work
                    poster?.let { Image(it, null, Modifier.width(128.dp).aspectRatio(2f / 3), contentScale = ContentScale.Crop) }
                    work.summary.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val pending = saved.pending.size
                        if (pending > 0) {
                            DesignBadge("⁦$pending⁩ بانتظار المزامنة")
                            if (!state.offlineOnly) WorkButton("مزامنة", ViewerGlyph.Reset, model::syncDeviceSaved, enabled = !state.busy)
                            WorkButton("تجاهل التغييرات", ViewerGlyph.Back, { discarding = true }, enabled = !state.busy)
                        }
                        WorkButton("إزالة النسخة المحفوظة", ViewerGlyph.Back, { removing = true }, enabled = !state.busy && pending == 0)
                    }
                }
                state.offlineNotice?.let { Status(it) }
                if (state.busy) Status("جارٍ التحميل…")
                state.error?.let { Status(it.message, error = true) }
            }
        }
        if (saved == null) {
            val matching = state.deviceSaved.orEmpty().filter { it.matches(query.trim()) }
            items(matching, key = { it.id }) { entry ->
                DesignPanel {
                    WorkSectionLink(entry.title, ViewerGlyph.Bookmark, enabled = !state.busy) {
                        grid.requestScrollToItem(0)
                        model.openDeviceSaved(entry.id)
                    }
                }
            }
            if (!state.busy && matching.isEmpty()) fullWidth("no-device-saved") { Status("لا توجد أعمال محفوظة مطابقة.") }
        } else {
            val releases = saved.work.installments.associateBy { it.id }
            val episodes = releases.mapValues { (_, part) -> part.episodes.associateBy { it.id } }
            items(saved.viewing.units.filter(ViewerUnitState::isReleased),
                key = { "${it.installmentId}:${it.episodeId.orEmpty()}" }) { unit ->
                val part = releases[unit.installmentId]
                val episode = episodes[unit.installmentId]?.get(unit.episodeId)
                val label = episode?.title?.takeIf(String::isNotBlank)
                    ?: episode?.number?.let(::episodeLabel) ?: part?.displayTitle() ?: saved.entry.title
                val change = saved.pending.firstOrNull { it.matches(unit) }
                val watched = change?.watchedOnDevice(unit) ?: unit.isPlayed
                DesignPanel {
                    Text(label, style = MaterialTheme.typography.titleMedium)
                    WorkButton(if (watched) "إلغاء علامة المشاهدة" else "وضع علامة تمت مشاهدته", ViewerGlyph.Check,
                        { model.queueOfflineWatch(unit, !watched) }, enabled = !state.busy)
                }
            }
        }
    }
    if (removing) ViewerConfirmation("إزالة النسخة المحفوظة؟", "إزالة", ViewerGlyph.Back, state.busy,
        dismiss = { removing = false }, confirm = { removing = false; model.removeDeviceSaved() }) {
        Text("سيُزال ما حفظته من بيانات وصور هذا العمل على الجهاز.")
    }
    if (discarding) ViewerConfirmation("تجاهل تغييرات المشاهدة؟", "تجاهل", ViewerGlyph.Back, state.busy,
        dismiss = { discarding = false }, confirm = { discarding = false; model.discardOfflineWatch() }) {
        Text("ستُزال التغييرات المحلية التي لم تُزامن مع الخادم.")
    }
}
