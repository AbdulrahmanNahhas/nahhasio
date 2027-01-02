package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.MediaJob
import io.nahhasio.client.ui.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

@Serializable
internal data class ServerFileInventoryPage(
    val items: List<ServerFileRegistration>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
)

@Serializable
internal data class ServerFileRegistration(
    val id: String,
    val workId: String,
    val workTitle: String,
    val installmentId: String,
    val installmentTitle: String,
    val episodeId: String?,
    val episodeTitle: String?,
    val episodeNumber: String?,
    val relativePath: String?,
    val byteSize: Long?,
    val availability: String,
    val isTrashed: Boolean,
    val revision: String? = null,
    val lastVerifiedAt: String? = null,
) {
    fun permits(action: ServerFileAction): Boolean =
        isServerId(id) && !revision.isNullOrBlank() && !relativePath.isNullOrBlank() &&
            (isTrashed == (action == ServerFileAction.Restore))
}

internal enum class ServerFileAction(val value: String, val label: String, val glyph: ViewerGlyph, val queuedMessage: String) {
    Verify("verify", "تحقّق من الملف", ViewerGlyph.Search, "أُضيف طلب التحقّق من الملف إلى قائمة الانتظار."),
    Trash("trash", "نقل إلى المهملات", ViewerGlyph.Close, "أُضيف طلب نقل الملف إلى المهملات إلى قائمة الانتظار."),
    Restore("restore", "استعادة الملف", ViewerGlyph.Reset, "أُضيف طلب استعادة الملف إلى قائمة الانتظار."),
}

internal data class ServerFileActionReceipt(val jobId: String, val action: ServerFileAction)

internal data class ServerFileLookup(val files: Map<String, ServerFileRegistration>, val complete: Boolean)

internal data class ServerJobFile(val id: String?, val name: String?, val status: String?, val error: String?)

internal fun MediaJob.operationLabel() = when (type) {
    "media.import" -> "استيراد فيديو"
    "media.youtube.preview" -> "معاينة YouTube"
    "media.upload" -> "رفع ملف إلى الخادم"
    "media.upload.verify" -> "التحقّق من ملف مرفوع"
    "media.file" -> "إجراء على ملف في الخادم"
    else -> "عملية وسائط"
}

internal fun MediaJob.fileResults(): List<ServerJobFile> {
    val result = result as? JsonObject ?: return emptyList()
    val items = result["items"] as? JsonArray
    return if (items != null) {
        items.filterIsInstance<JsonObject>().map {
            ServerJobFile(it.string("fileId")?.takeIf(::isServerId), it.string("name"), it.string("status"), it.string("error"))
        }
    } else {
        val path = result.string("relativePath")
        val id = result.string("fileId")?.takeIf(::isServerId)
        if (path == null && id == null) emptyList()
        else listOf(ServerJobFile(id, path?.substringAfterLast('/'), null, null))
    }
}

@Composable
internal fun ServerJobDetails(job: MediaJob, state: ViewerState, model: ViewerViewModel, dismiss: () -> Unit) {
    val busy = state.busy
    val results = remember(job) { job.fileResults() }
    var refresh by remember(job.id) { mutableIntStateOf(0) }
    var trash by remember(job.id) { mutableStateOf<ServerFileRegistration?>(null) }
    val lookup by produceState<Result<ServerFileLookup>?>(null, job.id, results, refresh) {
        value = null
        value = try {
            Result.success(model.inspectServerJobFiles(job.id))
        } catch (error: ViewerException) {
            Result.failure(error)
        }
    }
    val fileToTrash = trash
    if (fileToTrash != null) {
        ViewerConfirmation("نقل فيديو الخادم إلى المهملات؟", ServerFileAction.Trash.label, ViewerGlyph.Close, busy,
            dismiss = { trash = null }, confirm = {
                trash = null
                model.manageServerJobFile(job.id, fileToTrash, ServerFileAction.Trash)
            }) {
            Text("⁨${fileToTrash.relativePath?.substringAfterLast('/').orEmpty()}⁩")
            Text("سيصبح هذا الملف غير متاح للتشغيل. يبقى العمل في المكتبة ويمكن استعادة الملف قبل انتهاء مهلة المهملات.")
        }
        return
    }

    ViewerPanelDialog(dismiss, Modifier.widthIn(max = 680.dp).fillMaxWidth(.94f)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("تفاصيل العملية", style = MaterialTheme.typography.titleLarge)
            job.label?.let { Text("⁨$it⁩", style = MaterialTheme.typography.titleMedium) }
            Text("${job.operationLabel()} · ${downloadStateLabel(job.status.value)} · ⁦${job.createdAt.take(10)}⁩",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.error?.let { Status(it.message, error = true) }
            job.error?.takeIf(String::isNotBlank)?.let { Status(it.take(240), error = true) }
            val inventory = lookup?.getOrNull()
            val canLookUpFiles = results.any { it.id != null }
            if (canLookUpFiles) {
                when {
                    lookup == null -> Status("جارٍ البحث عن الملفات في سجل الخادم…")
                    inventory == null -> Status("تعذّر قراءة سجل ملفات الخادم.", error = true)
                }
            }
            if (results.isEmpty()) Text("لا تتضمّن هذه العملية ملف فيديو يمكن تتبّعه من هنا.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (result in results) {
                val file = inventory?.files?.get(result.id)
                ViewerDivider()
                Text("⁨${result.name ?: "ملف فيديو"}⁩", style = MaterialTheme.typography.titleMedium)
                result.status?.let { Text("نتيجة الاستيراد: ${downloadStateLabel(it)}") }
                result.error?.takeIf(String::isNotBlank)?.let { Status(it.take(240), error = true) }
                if (file != null) {
                    ServerJobFileDetails(file, busy, open = {
                        model.openServerJobTarget(file)
                        dismiss()
                    }, manage = { action ->
                        if (action == ServerFileAction.Trash) trash = file
                        else model.manageServerJobFile(job.id, file, action)
                    })
                } else {
                    val message = when {
                        result.id == null -> "لم يحفظ الخادم معرّف الملف لهذه العملية."
                        inventory?.complete == true -> "لم يظهر تسجيل مطابق لهذا الملف في سجل الخادم."
                        inventory != null -> "لم يُعثر على الملف ضمن النطاق الذي تم فحصه."
                        else -> null
                    }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (canLookUpFiles) WorkButton("تحديث حالة الملفات", ViewerGlyph.Reset, { refresh++ },
                    enabled = !busy && lookup != null)
                if (!job.cancelRequested && job.status.value in setOf("queued", "running")) {
                    WorkButton("إلغاء العملية", ViewerGlyph.Close, { model.controlServerJob(job.id, retry = false) }, enabled = !busy)
                }
                if (job.status.value in setOf("failed", "cancelled")) {
                    WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { model.controlServerJob(job.id, retry = true) }, enabled = !busy)
                }
                WorkButton("إغلاق", ViewerGlyph.Close, dismiss)
            }
        }
    }
}

@Composable
private fun ServerJobFileDetails(
    file: ServerFileRegistration, busy: Boolean, open: () -> Unit, manage: (ServerFileAction) -> Unit,
) {
    val status = when {
        file.isTrashed -> "في المهملات"
        file.availability == "present" -> "مسجّل كموجود على الخادم"
        file.availability == "missing" -> "الملف مفقود على الخادم"
        file.availability == "unreadable" -> "الملف غير قابل للقراءة"
        else -> "لم يُتحقّق من الملف"
    }
    DesignBadge(status)
    val episode = file.episodeTitle?.takeIf(String::isNotBlank) ?: file.episodeNumber?.let(::episodeLabel)
    val target = listOfNotNull(file.workTitle, file.installmentTitle, episode).filter(String::isNotBlank).distinct()
    Text(target.joinToString(" · ") { "⁨$it⁩" })
    file.relativePath?.let { Text("⁨$it⁩", style = MaterialTheme.typography.bodySmall) }
    val metadata = listOfNotNull(file.byteSize?.let(::sourceSizeLabel),
        file.lastVerifiedAt?.take(10)?.let { "آخر تحقّق: ⁦$it⁩" })
    if (metadata.isNotEmpty()) Text(metadata.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WorkButton(if (file.episodeId == null) "فتح العمل" else "فتح الحلقة", ViewerGlyph.Forward, open, enabled = !busy)
        for (action in ServerFileAction.entries.filter(file::permits)) {
            WorkButton(action.label, action.glyph, { manage(action) }, enabled = !busy)
        }
    }
}
