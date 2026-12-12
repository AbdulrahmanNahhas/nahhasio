package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Dialog
import java.awt.FileDialog
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.nio.charset.StandardCharsets

@Composable
internal fun DesktopSubtitleSources(
    context: PlayerSubtitleContext?,
    enabled: Boolean,
    applying: Boolean,
    attach: (ByteArray) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var expanded by remember(context) { mutableStateOf(false) }
    var provider by remember(context) { mutableStateOf(SubtitleProvider.OpenSubtitles) }
    var language by remember(context) { mutableStateOf(SubtitleLanguage.Arabic) }
    var query by remember(context) { mutableStateOf(context?.initialQuery.orEmpty()) }
    var results by remember(context) { mutableStateOf<SubtitleResults?>(null) }
    var busy by remember(context) { mutableStateOf(false) }
    var error by remember(context) { mutableStateOf<ViewerError?>(null) }
    val searching = context?.lookup
    val download = context?.download
    fun runAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = (failure as? ViewerException)?.reason ?: ViewerError.SubtitleInvalid
            } finally {
                busy = false
            }
        }
    }

    fun search(page: Int) {
        val term = query.trim()
        if (term.isEmpty() || searching == null) return
        runAction { results = searching(provider, term, language, page) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WorkButton("فتح ملف ترجمة", ViewerGlyph.Upload, {
                val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                val picker = if (owner is Dialog) FileDialog(owner, "اختر ملف ترجمة", FileDialog.LOAD)
                    else FileDialog(owner as? Frame, "اختر ملف ترجمة", FileDialog.LOAD)
                val file = try { picker.isVisible = true; picker.files.firstOrNull() } finally { picker.dispose() }
                if (file != null) runAction {
                    val bytes = withContext(Dispatchers.IO) {
                        require(file.extension.lowercase() in listOf("srt", "ass", "ssa", "vtt"))
                        file.inputStream().use { normalizeSubtitle(it.readNBytes(subtitleLimit + 1)) }
                    }
                    attach(bytes)
                }
            }, enabled = enabled && !busy && !applying)
            if (searching != null) WorkButton("البحث عن ترجمة", ViewerGlyph.Search, { expanded = !expanded }, enabled = !busy)
        }
        if (expanded && searching != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (choice in SubtitleProvider.entries) {
                    DesignAction(choice.label, { provider = choice; results = null; error = null }, enabled = !busy, selected = provider == choice)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (choice in SubtitleLanguage.entries) {
                    DesignAction(choice.label, { language = choice; results = null }, enabled = !busy, selected = language == choice)
                }
            }
            ViewerField(query, { query = it.take(200); results = null }, Modifier.fillMaxWidth(), label = "اسم العمل أو الإصدار", enabled = !busy)
            WorkButton("بحث", ViewerGlyph.Search, { search(1) }, enabled = !busy && query.isNotBlank())
            results?.let { result ->
                if (result.items.isEmpty()) Text("لا توجد ملفات مطابقة.", color = Design.current.colors.muted)
                for (choice in result.items) {
                    DesignPanel {
                        val label = choice.release.ifBlank { choice.fileName }.take(200)
                        Text("⁨$label⁩", style = MaterialTheme.typography.titleSmall)
                        if (choice.machineTranslated || choice.aiTranslated) DesignBadge("ترجمة آلية")
                        WorkButton("تنزيل وتطبيق", ViewerGlyph.Download, {
                            if (download != null) runAction { attach(normalizeSubtitle(download(provider, choice))) }
                        }, enabled = enabled && !busy && !applying && download != null)
                    }
                }
                if (result.page >= 1 && result.totalPages > 1 && !busy) {
                    DesignPagination(result.page, result.totalPages.coerceAtMost(100), ::search)
                }
            }
        }
        if (busy || applying) Status(if (applying) "جارٍ تطبيق الترجمة…" else "جارٍ تحميل الترجمة…")
        error?.let { Status(it.message, error = true) }
    }
}

private fun normalizeSubtitle(bytes: ByteArray): ByteArray {
    if (bytes.size !in 1..subtitleLimit) throw ViewerException(ViewerError.SubtitleInvalid)
    val utf16 = bytes.size >= 2 && ((bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte()) ||
        (bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte()))
    val text = if (utf16) StandardCharsets.UTF_16.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        else bytes.decodeToString(throwOnInvalidSequence = true)
    val clean = text.removePrefix("\uFEFF").trimStart()
    if ('\u0000' in clean || (!clean.contains("-->") && !clean.startsWith("[Script Info]", ignoreCase = true))) {
        throw ViewerException(ViewerError.SubtitleInvalid)
    }
    return clean.encodeToByteArray().also { if (it.size > subtitleLimit) throw ViewerException(ViewerError.SubtitleInvalid) }
}
