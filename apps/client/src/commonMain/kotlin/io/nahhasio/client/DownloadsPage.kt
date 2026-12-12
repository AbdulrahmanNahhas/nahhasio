package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.MediaJob
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.ui.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Composable
internal fun DownloadLinks(state: ViewerState, model: ViewerViewModel) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (model.canDownloadToDevice) {
            WorkButton("تنزيلات هذا الجهاز", ViewerGlyph.Download, { model.navigate(ViewerDestination.DeviceDownloads) })
        }
        if (state.viewerIsAdmin) {
            WorkButton("عمليات خادم المنزل", ViewerGlyph.Server, { model.navigate(ViewerDestination.ServerDownloads) })
        }
    }
}

internal fun downloadStateLabel(status: String?) = when (status) {
    "queued" -> "في قائمة الانتظار"
    "downloading" -> "جارٍ التنزيل"
    "running" -> "قيد التنفيذ"
    "paused" -> "متوقف مؤقتًا"
    "completed", "succeeded" -> "مكتمل"
    "failed" -> "تعذّر الإكمال"
    "cancelled" -> "أُلغي"
    else -> "الحالة غير معروفة"
}

@Composable
internal fun DownloadWorkspace(state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState) {
    val server = state.destination == ViewerDestination.ServerDownloads
    var removing by remember { mutableStateOf<DeviceDownload?>(null) }
    DiscoveryGrid(layout, grid, columns = if (layout.narrow) 1 else 2) {
        fullWidth("downloads-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.canGoBack) WorkBack(model::back)
                ViewerPageHeading(state.destination.label, if (server) "حالة أحدث عمليات الوسائط التي ينفّذها خادم المنزل."
                    else "الملفات المتاحة للمشاهدة على هذا الجهاز.", state.destination.glyph)
                if (server && state.viewerIsAdmin) {
                    WorkButton("تحديث", ViewerGlyph.Reset, model::retryDiscovery, enabled = !state.busy)
                }
                if (!server) {
                    if (state.offlineOnly) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            WorkButton("إعادة الاتصال", ViewerGlyph.Server, model::resumeRemembered, enabled = !state.busy)
                            WorkButton("الأعمال المحفوظة", ViewerGlyph.Bookmark, { model.navigate(ViewerDestination.DeviceSaved) })
                            WorkButton("إغلاق مكتبة الجهاز", ViewerGlyph.Back, model::leaveOffline, enabled = !state.busy)
                        }
                    }
                    WorkButton("تحديث", ViewerGlyph.Reset, model::refreshDeviceDownloads, enabled = !state.busy)
                    state.offlineNotice?.let { Status(it) }
                    state.progressNotice?.let { Status(it.message, error = true) }
                    state.error?.let { Status(it.message, error = true) }
                }
            }
        }
        if (!server) fullWidth("device-downloads-status") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DeviceTransferStatus(state.transfer, model)
                if (state.deviceDownloads.isNullOrEmpty() && !state.busy) Status("لا توجد ملفات منزّلة على هذا الجهاز.")
            }
        }
        if (!server) for (record in state.deviceDownloads.orEmpty()) item(key = record.fileId) {
            DesignPanel {
                Text(record.title, style = MaterialTheme.typography.titleMedium)
                Text("⁦${record.size / (1024 * 1024)}⁩ م.ب", color = Design.current.colors.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WorkButton("مشاهدة الملف", ViewerGlyph.Play, { model.openDeviceDownload(record) }, enabled = !state.busy)
                    WorkButton("إزالة الملف", ViewerGlyph.Back, { removing = record }, enabled = !state.busy)
                }
            }
        }
        if (server) {
            for (job in state.serverMediaJobs.orEmpty()) item(key = job.id) {
                DesignPanel {
                    Text("⁨${job.label ?: "عملية وسائط"}⁩", style = MaterialTheme.typography.titleMedium)
                    val running = job.status.value == "running"
                    DesignBadge(if (running && job.cancelRequested) "طُلب الإلغاء" else downloadStateLabel(job.status.value),
                        emphasized = running)
                    if (running) {
                        val progress = job.progress.coerceIn(0, 100)
                        LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("⁦$progress%⁩", style = MaterialTheme.typography.labelMedium)
                    }
                    Text("⁦${job.createdAt.take(10)}⁩", color = Design.current.colors.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!job.cancelRequested && job.status.value in setOf("queued", "running")) {
                            WorkButton("إلغاء العملية", ViewerGlyph.Close, { model.controlServerJob(job.id, retry = false) },
                                enabled = !state.busy)
                        }
                        if (job.status.value in setOf("failed", "cancelled")) {
                            WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { model.controlServerJob(job.id, retry = true) },
                                enabled = !state.busy)
                        }
                    }
                }
            }
            fullWidth("server-downloads-status") {
                when {
                    !state.viewerIsAdmin -> Status("يتطلّب عرض عمليات الخادم صلاحية المشرف.")
                    state.error != null -> Status(state.error.message, error = true)
                    state.busy -> Status("جارٍ تحميل عمليات الخادم…")
                    state.serverMediaJobs?.isEmpty() == true -> Status("لا توجد عمليات وسائط مسجّلة.")
                }
            }
        }
    }
    removing?.let { record ->
        ViewerConfirmation("إزالة الفيديو من هذا الجهاز؟", "إزالة", ViewerGlyph.Back, state.busy,
            dismiss = { removing = null }, confirm = { removing = null; model.removeDeviceDownload(record) }) {
            Text("سيُحذف الملف المحلي: ⁨${record.title}⁩")
        }
    }
}

@Composable
internal fun DeviceTransferStatus(transfer: DeviceDownloadStatus?, model: ViewerViewModel) {
    if (transfer == null) return
    if (transfer.running) {
        Status("جارٍ التنزيل والتحقّق من الملف…")
        if (transfer.total > 0) {
            val fraction = (transfer.bytes.toDouble() / transfer.total).coerceIn(0.0, 1.0).toFloat()
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
        WorkButton("إلغاء التنزيل", ViewerGlyph.Close, model::cancelDeviceDownload)
    } else {
        Status(transfer.error?.message ?: "أُلغي التنزيل.", error = transfer.error != null)
        WorkButton("إعادة المحاولة", ViewerGlyph.Reset, model::retryDeviceDownload)
    }
}

internal fun List<MediaJob>.previewTitle(preview: ServerDownloadPreview): String? {
    val job = firstOrNull { it.id == preview.jobId && it.type == "media.youtube.preview" && it.status.value == "completed" }
    val result = job?.result as? JsonObject ?: return null
    val entries = result["entries"] as? JsonArray ?: return null
    val entry = entries.filterIsInstance<JsonObject>().singleOrNull() ?: return null
    if (entry["available"] != JsonPrimitive(true) || entry["videoId"] != JsonPrimitive(preview.videoId)) return null
    return (entry["title"] as? JsonPrimitive)?.content?.take(200)?.takeIf(String::isNotBlank)
}

@Composable
internal fun WorkDownloadOptions(detail: WorkDetail, part: Installment?, episode: Episode?, model: ViewerViewModel) {
    val state by model.state.collectAsState()
    val target = part?.let { LinkedTarget.from(detail, it.id, episode?.id) }
    val hasLinkedFile = episode?.hasMediaFile ?: part?.hasMediaFile ?: false
    var videoId by remember(detail.id, part?.id, episode?.id) { mutableStateOf("") }
    if (target == null) {
        Status("اختر فيلمًا أو حلقة محدّدة قبل التنزيل.")
        return
    }
    if (model.canDownloadToDevice && hasLinkedFile) {
        WorkButton("تنزيل إلى هذا الجهاز", ViewerGlyph.Download, { model.downloadToDevice(target.installmentId, target.episodeId) },
            enabled = state.transfer?.running != true && !state.busy)
        DeviceTransferStatus(state.transfer?.takeIf { it.workId == detail.id }, model)
    } else {
        Status("التنزيل إلى الجهاز يتطلّب ملفًا مرتبطًا ودعم التخزين المحلي.")
    }
    if (state.viewerIsAdmin) {
        ViewerDivider()
        Text("تنزيل إلى خادم المنزل", style = MaterialTheme.typography.titleMedium)
        Text("عاين فيديو YouTube واحدًا ثم أكّد مطابقته لهذا الإصدار قبل إضافته إلى الخادم.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        ViewerField(videoId, { videoId = it.take(11) }, Modifier.fillMaxWidth(), label = "معرّف فيديو YouTube")
        WorkButton("معاينة الفيديو", ViewerGlyph.Search,
            { model.previewServerDownload(target.installmentId, target.episodeId, videoId) },
            enabled = !state.busy && youtubeVideoId.matches(videoId))
        val preview = state.serverDownloadPreview?.takeIf {
            it.target.workId == target.workId && it.target.installmentId == target.installmentId &&
                it.target.episodeId == target.episodeId
        }
        if (preview != null) {
            val jobs = state.serverMediaJobs.orEmpty()
            val job = jobs.firstOrNull { it.id == preview.jobId }
            val title = jobs.previewTitle(preview)
            if (title != null) {
                Text("⁨$title⁩ · ⁦${preview.videoId}⁩")
                WorkButton("تأكيد التنزيل إلى الخادم", ViewerGlyph.Check, { model.queueServerDownload(preview) },
                    enabled = !state.busy)
            } else {
                Text(job?.let { downloadStateLabel(it.status.value) } ?: "بانتظار نتيجة المعاينة")
                WorkButton("تحديث المعاينة", ViewerGlyph.Reset, model::refreshServerDownloadPreview, enabled = !state.busy)
            }
        }
    }
    state.offlineNotice?.let { Status(it) }
    state.error?.let { Status(it.message, error = true) }
}
