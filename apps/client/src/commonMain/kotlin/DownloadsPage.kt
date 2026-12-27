package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.MediaJob
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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
internal fun DownloadWorkspace(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState,
    decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val server = state.destination == ViewerDestination.ServerDownloads
    var discarding by remember { mutableStateOf<PartialDeviceDownload?>(null) }
    var removing by remember { mutableStateOf<DeviceDownload?>(null) }
    var pathRecord by remember { mutableStateOf<DeviceDownload?>(null) }
    val records = state.deviceDownloads.orEmpty()
    val jobs = state.serverMediaJobs.orEmpty()
    var selectedJobId by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 1080.dp).fillMaxSize()) {
            DiscoveryGrid(layout, grid, columns = 1) {
                fullWidth("downloads-header") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val refresh = if (server) model::retryDiscovery else model::refreshDeviceDownloads
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.weight(1f)) {
                                ViewerPageHeading("التنزيلات",
                                    if (server) "تابع عمليات الوسائط التي ينفّذها الخادم."
                                    else "الفيديوهات الموجودة على هذا الجهاز.", state.destination.glyph)
                            }
                            WorkIconButton("تحديث", ViewerGlyph.Reset, refresh, enabled = !state.busy)
                        }
                        if (state.viewerIsAdmin && !state.offlineOnly) {
                            ViewerTabs(listOf(ViewerDestination.Downloads, ViewerDestination.ServerDownloads), state.destination,
                                { if (it == ViewerDestination.Downloads) "على هذا الجهاز" else "خادم المنزل" },
                                { if (it == ViewerDestination.Downloads) ViewerGlyph.Download else ViewerGlyph.Server },
                                change = model::navigate)
                        }
                        if (state.offlineOnly) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WorkButton("إعادة الاتصال", ViewerGlyph.Server, model::reconnectRemembered, enabled = !state.busy)
                            WorkButton("الأعمال المحفوظة", ViewerGlyph.Bookmark, { model.navigate(ViewerDestination.DeviceSaved) })
                            WorkButton("إغلاق مكتبة الجهاز", ViewerGlyph.Back, model::leaveOffline, enabled = !state.busy)
                        }
                        state.error?.let { Status(it.message, error = true) }
                        state.progressNotice?.let { Status(it.message, error = true) }
                        if (!server) state.offlineNotice?.let { Status(it) }
                        ViewerDivider()
                    }
                }
                if (!server) {
                    state.transfer?.let { transfer ->
                        fullWidth("device-transfer") { DeviceTransferStatus(transfer, model) }
                    }
                    for (partial in state.partialDownloads) {
                        if (state.transfer?.running == true && state.transfer.downloadKey == partial.record.fileId) continue
                        item(key = "partial:${partial.record.fileId}") {
                            DesignPanel {
                                Text("⁨${partial.record.title}⁩", style = MaterialTheme.typography.titleMedium)
                                DesignBadge("محفوظ جزئيًا · ${sourceSizeLabel(partial.bytes)} من ${sourceSizeLabel(partial.record.size)}")
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (state.transfer?.downloadKey != partial.record.fileId) {
                                        WorkButton("استئناف التنزيل", ViewerGlyph.Download, { model.resumeDeviceDownload(partial) },
                                            enabled = model.canRetryDeviceDownload && state.transfer?.running != true, primary = true)
                                    }
                                    WorkButton("إزالة التنزيل الجزئي", ViewerGlyph.Close, { discarding = partial },
                                        enabled = !state.busy && state.transfer?.running != true)
                                }
                            }
                        }
                    }
                    if (records.isEmpty() && state.partialDownloads.isEmpty() && state.transfer == null && !state.busy) fullWidth("empty-downloads") {
                        DesignEmpty("لم تُنزّل فيديوهات بعد", "نزّل فيلمًا أو حلقة من صفحة العمل لمشاهدتهما دون اتصال.", ViewerGlyph.Download)
                    }
                    if (records.isNotEmpty()) fullWidth("installed-downloads") {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("الفيديوهات المنزّلة", Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.titleLarge)
                            DesignBadge("⁦${records.size}⁩ ملفات")
                            DesignBadge(sourceSizeLabel(records.sumOf { it.size }))
                        }
                    }
                    for ((workId, group) in records.groupBy { it.workId }) {
                        val workTitle = group.first().workTitle ?: group.first().title.substringBefore(" · ")
                        if (group.size > 1) fullWidth("work:$workId") {
                            Text("⁨$workTitle⁩", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        }
                        for (record in group) item(key = record.fileId) {
                            DownloadRecord(record, state, model, decodeImage, compact = layout.narrow,
                                showPath = { pathRecord = record }, remove = { removing = record })
                        }
                    }
                } else {
                    val ordered = jobs.sortedBy { when (it.status.value) {
                        "queued", "running" -> 0
                        "failed", "cancelled" -> 1
                        else -> 2
                    } }
                    for (job in ordered) item(key = job.id) {
                        ServerJobRow(job, state.busy) { selectedJobId = job.id }
                    }
                    if (jobs.isEmpty()) fullWidth("server-status") {
                        when {
                            !state.viewerIsAdmin -> Status("يتطلّب عرض عمليات الخادم صلاحية المشرف.")
                            state.busy -> Status("جارٍ تحميل عمليات الخادم…")
                            state.error == null -> DesignEmpty("لا توجد عمليات وسائط مسجّلة",
                                "ستظهر هنا عمليات الخادم عند بدء استيراد فيديو.", ViewerGlyph.Server)
                        }
                    }
                }
            }
        }
    }
    if (server && state.viewerIsAdmin) {
        val receipt = state.serverFileActionReceipt
        if (receipt != null) {
            val dismiss = {
                selectedJobId = null
                model.dismissServerFileActionReceipt()
            }
            ViewerPanelDialog(dismiss, Modifier.widthIn(max = 480.dp).fillMaxWidth(.94f)) {
                Text("تم إرسال الطلب", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                Text(receipt.action.queuedMessage)
                state.error?.let { Status(it.message, error = true) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WorkButton("فتح العملية", ViewerGlyph.Forward,
                        { model.openQueuedServerFileJob { selectedJobId = it } }, enabled = !state.busy, primary = true)
                    WorkButton("إغلاق", ViewerGlyph.Close, dismiss)
                }
            }
        } else jobs.firstOrNull { it.id == selectedJobId }?.let { job ->
            ServerJobDetails(job, state, model) { selectedJobId = null }
        }
    }
    discarding?.let { partial ->
        ViewerConfirmation("إزالة التنزيل الجزئي؟", "إزالة", ViewerGlyph.Close, state.busy,
            dismiss = { discarding = null }, confirm = { discarding = null; model.discardDevicePartial(partial) }) {
            Text("ستُحذف الأجزاء المحفوظة من ⁨${partial.record.title}⁩.")
        }
    }
    removing?.let { record ->
        ViewerConfirmation("إزالة الفيديو من هذا الجهاز؟", "إزالة", ViewerGlyph.Close, state.busy,
            dismiss = { removing = null }, confirm = { removing = null; model.removeDeviceDownload(record) }) {
            Text("⁨${record.title}⁩")
            Text("يُزال الفيديو فقط؛ تبقى بيانات العمل المحفوظة.")
        }
    }
    pathRecord?.let { record ->
        val path = model.downloadStoragePath(record)
        if (path != null) ViewerPanelDialog({ pathRecord = null }, Modifier.widthIn(max = 600.dp).fillMaxWidth(.92f)) {
            Text("مكان حفظ الفيديو", style = MaterialTheme.typography.titleLarge)
            Text("⁨${record.title}⁩")
            SelectionContainer { Text(path, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Left,
                modifier = Modifier.fillMaxWidth()) }
            WorkButton("إغلاق", ViewerGlyph.Close, { pathRecord = null })
        }
    }
}

@Composable
private fun DownloadRecord(
    record: DeviceDownload, state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    compact: Boolean, showPath: () -> Unit, remove: () -> Unit,
) {
    val needsConnection = state.offlineOnly && !record.availableOffline
    val hasPoster = state.deviceSaved.orEmpty().any { it.id == record.workId }
    val poster by produceState<ImageBitmap?>(null, record.workId, hasPoster, state.viewerAccountId) {
        val bytes = if (hasPoster) model.savedPoster(record.workId) else null
        value = withContext(Dispatchers.Default) { bytes?.let { runCatching { decodeImage(it) }.getOrNull() } }
    }
    val details: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val artwork = poster
            if (artwork != null) Image(artwork, null, Modifier.width(46.dp).aspectRatio(2f / 3), contentScale = ContentScale.Crop)
            else ViewerIcon(ViewerGlyph.Download, Design.current.colors.accent, Modifier.size(26.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("⁨${record.title}⁩", style = MaterialTheme.typography.titleMedium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DesignBadge(if (record.availableOffline) "جاهز دون اتصال" else "يحتاج إلى التحقّق",
                        emphasized = record.availableOffline)
                    Text("${sourceSizeLabel(record.size)} · ${if (record.fromTorrent) "تورنت" else "ملف من خادم المنزل"}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            if (needsConnection) WorkButton("إعادة الاتصال", ViewerGlyph.Server, model::reconnectRemembered, enabled = !state.busy)
            else WorkButton("شاهد من الجهاز", ViewerGlyph.Play, { model.openDeviceDownload(record) }, enabled = !state.busy, primary = true)
            if (model.downloadStoragePath(record) != null) ViewerTooltip("مسار الملف") {
                WorkIconButton("مسار الملف", ViewerGlyph.Info, showPath)
            }
            ViewerTooltip("إزالة الفيديو") { WorkIconButton("إزالة الفيديو", ViewerGlyph.Close, remove, enabled = !state.busy) }
        }
    }
    DesignPanel(Modifier.fillMaxWidth()) {
        if (compact) {
            details(Modifier.fillMaxWidth())
            actions()
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            details(Modifier.weight(1f))
            actions()
        }
    }
}

@Composable
private fun ServerJobRow(job: MediaJob, busy: Boolean, openDetails: () -> Unit) {
    val running = job.status.value == "running"
    DesignPanel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("⁨${job.label ?: job.operationLabel()}⁩", style = MaterialTheme.typography.titleMedium)
                val status = if (job.cancelRequested && running) "طُلب الإلغاء" else downloadStateLabel(job.status.value)
                Text("${job.operationLabel()} · $status · ⁦${job.createdAt.take(10)}⁩",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ViewerTooltip("تفاصيل العملية") {
                WorkIconButton("تفاصيل العملية", ViewerGlyph.Info, openDetails, enabled = !busy)
            }
        }
        if (running) LinearProgressIndicator(progress = { job.progress.coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth())
        if (job.status.value == "failed") {
            Status(job.error?.takeIf(String::isNotBlank)?.take(240)
                ?: "تعذّرت عملية التنزيل على خادم المنزل. أعد المحاولة أو راجع إعدادات المصدر.", error = true)
        }
    }
}

@Composable
internal fun DeviceTransferStatus(transfer: DeviceDownloadStatus?, model: ViewerViewModel, showChooseSource: Boolean = true) {
    if (transfer == null) return
    if ((transfer.batchSize ?: 0) > 1) Text("الحلقة ⁦${transfer.batchPosition}⁩ من ⁦${transfer.batchSize}⁩")
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(transfer.title ?: "تنزيل الفيديو", style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val message = when {
                    !transfer.running -> transfer.error?.downloadMessage() ?: "توقّف التنزيل مؤقتًا."
                    transfer.total == 0L -> "جارٍ تجهيز الفيديو…"
                    else -> "جارٍ التنزيل والتحقّق من الملف…"
                }
                Text(message, color = if (transfer.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (transfer.running) WorkButton("إيقاف التنزيل مؤقتًا", ViewerGlyph.Close, model::cancelDeviceDownload, compact = true)
            else if (transfer.error?.canRetryDownload != false) {
                val label = if (transfer.error == null) "استئناف التنزيل" else "إعادة المحاولة"
                WorkButton(label, ViewerGlyph.Reset, model::retryDeviceDownload, enabled = model.canRetryDeviceDownload, compact = true)
            }
        }
        if (transfer.running && transfer.total > 0) {
            val fraction = (transfer.bytes.toDouble() / transfer.total).coerceIn(0.0, 1.0).toFloat()
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("⁦${sourceSizeLabel(transfer.bytes)}⁩ من ⁦${sourceSizeLabel(transfer.total)}⁩", style = MaterialTheme.typography.labelMedium)
                Text("⁦${(fraction * 100).toInt()}٪⁩", style = MaterialTheme.typography.labelLarge)
            }
        } else if (transfer.running) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (!transfer.running && (!transfer.linked || transfer.error?.canRetryDownload == false) && showChooseSource) {
            WorkButton("العودة إلى الحلقة أو الفيلم", ViewerGlyph.Search, { model.reviewDeviceDownloadSource(transfer) },
                enabled = model.canRetryDeviceDownload, compact = true)
        }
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
internal fun ServerImportOptions(detail: WorkDetail, part: Installment?, episode: Episode?, model: ViewerViewModel) {
    val state by model.state.collectAsState()
    val target = part?.let { LinkedTarget.from(detail, it.id, episode?.id) }
    var videoId by remember(detail.id, part?.id, episode?.id) { mutableStateOf("") }
    if (target == null) {
        Status("اختر فيلمًا أو حلقة محدّدة قبل التنزيل.")
        return
    }
    if (state.viewerIsAdmin) {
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
