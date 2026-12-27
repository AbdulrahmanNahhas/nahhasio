package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.uuid.Uuid

@Serializable
internal data class IncomingVideo(val relativePath: String, val byteSize: Long, val modifiedSeconds: Long) {
    val name get() = relativePath.substringAfterLast('/')
}
@Serializable
internal data class IncomingVideoPage(val files: List<IncomingVideo>, val folders: List<String>, val truncated: Boolean)
@Serializable
internal data class VideoUploadProgress(val id: String, val offset: Long, val complete: Boolean)
@Serializable
internal data class VideoUploadCompletion(val complete: Boolean, val relativePath: String? = null)
internal data class MediaImportItem(
    val installmentId: String, val episodeId: String?, val source: IncomingVideo, val youtubeId: String? = null,
)
internal data class DesktopVideoSource(
    val name: String, val size: Long, val sha256: suspend () -> String, val read: suspend (Long, Int) -> ByteArray,
)
internal typealias VideoFilePicker = ((DesktopVideoSource?) -> Unit) -> Unit
internal val LocalPickVideoForUpload = compositionLocalOf<VideoFilePicker?> { null }
private enum class VideoImportMode(val label: String) {
    Server("مجلد الخادم"), Device("من الجهاز"), YouTube("YouTube"),
}

internal data class YouTubeImportEntry(val id: String, val title: String, val available: Boolean)

private val videoEpisodeNumber = Regex(
    """(?:^|[\s\[\]()._-])(?:الحلقة|حلقة|episode|ep|e)[\s._:-]*([0-9٠-٩۰-۹]+(?:[.,][0-9٠-٩۰-۹]+)?)(?![\p{L}\d.,])""",
    RegexOption.IGNORE_CASE,
)

internal fun suggestYouTubeEpisodeLinks(entries: List<YouTubeImportEntry>, episodes: List<Episode>): Map<String, String> {
    fun latinDigits(value: String) = value.map { char ->
        when (char) {
            in '٠'..'٩' -> '0' + (char - '٠')
            in '۰'..'۹' -> '0' + (char - '۰')
            ',' -> '.'
            else -> char
        }
    }.joinToString("")
    val guesses = entries.filter(YouTubeImportEntry::available).mapNotNull { entry ->
        val numbers = videoEpisodeNumber.findAll(entry.title).mapNotNull {
            latinDigits(it.groupValues[1]).toDoubleOrNull()
        }.distinct().toList()
        val number = numbers.singleOrNull() ?: return@mapNotNull null
        val episode = episodes.singleOrNull { it.number.toDoubleOrNull() == number } ?: return@mapNotNull null
        entry.id to episode.id
    }
    val collisions = guesses.groupingBy { it.second }.eachCount()
    return guesses.filter { collisions[it.second] == 1 }.toMap()
}

@OptIn(ExperimentalLayoutApi::class, kotlin.uuid.ExperimentalUuidApi::class)
@Composable
internal fun WorkVideoImport(
    api: ViewerApi, work: WorkDetail, slot: StudioSlot, close: () -> Unit, queued: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pickFile = LocalPickVideoForUpload.current
    val parts = work.installments.filter { it.kind.value != "season" || it.episodes.isNotEmpty() }
    var release by remember { mutableStateOf(parts.firstOrNull { it.id == slot.part } ?: parts.firstOrNull()) }
    var episode by remember { mutableStateOf(release?.episodes?.firstOrNull { it.id == slot.episode }) }
    var mode by remember { mutableStateOf(if (pickFile != null) VideoImportMode.Device else VideoImportMode.Server) }
    var folder by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(1) }
    var incoming by remember(folder, page) { mutableStateOf<IncomingVideoPage?>(null) }
    var browseError by remember(folder, page) { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<IncomingVideo?>(null) }
    var local by remember { mutableStateOf<DesktopVideoSource?>(null) }
    var uploaded by remember(local) { mutableStateOf<IncomingVideo?>(null) }
    var url by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<YouTubeImportEntry>>(emptyList()) }
    var requestedPreview by remember { mutableStateOf<String?>(null) }
    val playlistMapping = remember { mutableStateMapOf<String, String>() }
    var singleVideo by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var activity by remember { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf(false) }
    var requestId by remember { mutableStateOf(Uuid.random().toString()) }
    var uploadId by remember { mutableStateOf(Uuid.random().toString()) }
    val part = release
    val busy = activity != null
    val playlist = mode == VideoImportMode.YouTube && part?.kind?.value == "season" && episode == null
    val readyTarget = part != null && (part.kind.value != "season" || episode != null || playlist)
    val mapping = if (playlist) entries.filter { it.id in playlistMapping }.mapNotNull { video ->
        part.episodes.firstOrNull { it.id == playlistMapping[video.id] }?.let { video to it }
    } else emptyList()

    LaunchedEffect(mode, folder, page) {
        if (mode == VideoImportMode.Server && incoming == null) {
            browseError = null
            runStudio({ browseError = it }) { incoming = api.serverIncoming(folder, page) }
        }
    }

    fun task(label: String, block: suspend () -> Unit) {
        if (busy) return
        activity = label
        error = null
        scope.launch { try { runStudio({ error = it }, block) } finally { activity = null } }
    }
    fun resetMapping() {
        playlistMapping.clear()
        if (episode == null) release?.let { playlistMapping.putAll(suggestYouTubeEpisodeLinks(entries, it.episodes)) }
    }

    ViewerPanelDialog({ if (!busy) close() }, Modifier.widthIn(max = 780.dp).fillMaxWidth(.96f).fillMaxHeight(.9f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("إضافة فيديو إلى ⁨${work.displayTitle()}⁩", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            WorkIconButton("إغلاق", ViewerGlyph.Close, close, enabled = !busy)
        }
        error?.let { SourceNotice(it, error = true) }
        activity?.let { SourceNotice(it, busy = true) }
        if (part == null) {
            SourceNotice("أضف فيلمًا أو حلقات إلى العمل أولًا.")
            return@ViewerPanelDialog
        }
        if (review) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text("راجع مصدر الفيديو والوجهة", style = MaterialTheme.typography.titleMedium)
                    Text(listOfNotNull(part.title, episode?.displayTitle()).joinToString(" · "))
                    Text("سيُضاف الفيديو كملف آخر. يمكنك استبدال النسخة القديمة بعد التحقّق من الجديدة.",
                        color = Design.current.colors.muted)
                }
                if (playlist) items(mapping, key = { it.first.id }) { (video, destination) ->
                    Text("${destination.displayTitle()} · ${video.title}")
                }
                else item {
                    val source = when (mode) {
                        VideoImportMode.Device -> local?.name
                        VideoImportMode.Server -> selected?.relativePath
                        VideoImportMode.YouTube -> entries.firstOrNull { it.id == singleVideo }?.title
                    }
                    Text("⁨${source.orEmpty()}⁩", style = MaterialTheme.typography.titleSmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkButton("العودة", ViewerGlyph.Back, { review = false }, enabled = !busy, filled = true)
                WorkButton("أرسل إلى التنزيلات", ViewerGlyph.Check, {
                    task("جارٍ تجهيز الاستيراد…") {
                        val items = when (mode) {
                            VideoImportMode.Device -> {
                                val file = local ?: error("اختر ملفًا.")
                                val incomingFile = uploaded ?: uploadVideo(api, file, uploadId) { activity = it }.also { uploaded = it }
                                listOf(MediaImportItem(part.id, episode?.id, incomingFile))
                            }
                            VideoImportMode.Server -> listOf(MediaImportItem(part.id, episode?.id, selected ?: error("اختر ملفًا.")))
                            VideoImportMode.YouTube -> {
                                val links = if (playlist) mapping.map { (video, destination) -> video.id to destination.id }
                                    else listOf((singleVideo ?: error("اختر فيديو.")) to episode?.id)
                                links.map { (id, destination) -> MediaImportItem(part.id, destination,
                                    IncomingVideo("youtube/$id.mkv", 0, 0), id) }
                            }
                        }
                        api.queueVideoImport(work.id, items, requestId)
                        queued()
                    }
                }, primary = true, compact = true, enabled = !busy)
            }
        } else {
            val modes = VideoImportMode.entries.filter { it != VideoImportMode.Device || pickFile != null }
            ViewerTabs(modes, mode, VideoImportMode::label, enabled = !busy) {
                mode = it
                requestId = Uuid.random().toString()
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ViewerLabeledChoice("الإصدار", part, parts, { it.title }, Modifier.width(190.dp), enabled = !busy) {
                    release = it
                    episode = null
                    resetMapping()
                    requestId = Uuid.random().toString()
                }
                if (part.kind.value == "season") ViewerLabeledChoice("الحلقة", episode,
                    part.episodes.sortedBy { it.position }.let { if (mode == VideoImportMode.YouTube) listOf(null) + it else it },
                    { it?.displayTitle() ?: if (mode == VideoImportMode.YouTube) "مطابقة حلقات الإصدار" else "اختر حلقة" },
                    Modifier.width(220.dp), enabled = !busy) {
                    episode = it
                    resetMapping()
                    requestId = Uuid.random().toString()
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                when (mode) {
                    VideoImportMode.Device -> item {
                        Text("اختر ملف فيديو من جهازك. يرفع التطبيق أجزاء الملف ويتحقّق الخادم منه قبل ربطه.")
                        local?.let { Text("⁨${it.name}⁩ · ${it.size / (1024 * 1024)} MiB") }
                        WorkButton("اختر ملفًا", ViewerGlyph.Upload, {
                            pickFile?.invoke { chosen -> if (chosen != null) {
                                local = chosen
                                uploadId = Uuid.random().toString()
                                requestId = Uuid.random().toString()
                            } }
                        }, filled = true, enabled = !busy)
                    }
                    VideoImportMode.Server -> {
                        item {
                            if (folder.isNotEmpty()) WorkButton("المجلد الأعلى", ViewerGlyph.Back, {
                                folder = folder.substringBeforeLast('/', "")
                                page = 1
                            }, enabled = !busy, filled = true)
                            Text(folder.ifBlank { "المجلد الوارد على الخادم" }, style = MaterialTheme.typography.titleSmall)
                            if (browseError != null) SourceNotice(browseError.orEmpty(), error = true)
                            else if (incoming == null) SourceNotice("جارٍ تحميل الملفات…", busy = true)
                            else if (incoming?.folders.orEmpty().isEmpty() && incoming?.files.orEmpty().isEmpty()) SourceNotice("هذا المجلد فارغ.")
                        }
                        items(incoming?.folders.orEmpty(), key = { "folder/$it" }) { path ->
                            WorkSectionLink(path.substringAfterLast('/'), ViewerGlyph.Forward, !busy) { folder = path; page = 1 }
                        }
                        items(incoming?.files.orEmpty(), key = { it.relativePath }) { file ->
                            ViewerChip(selected == file, { selected = file; requestId = Uuid.random().toString() },
                                { Text("⁨${file.name}⁩") }, enabled = !busy)
                        }
                        if (page > 1 || incoming?.truncated == true) item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                WorkIconButton("السابق", ViewerGlyph.Back, { page-- }, enabled = !busy && page > 1)
                                WorkIconButton("التالي", ViewerGlyph.Forward, { page++ }, enabled = !busy && incoming?.truncated == true)
                            }
                        }
                    }
                    VideoImportMode.YouTube -> {
                        item {
                            ViewerField(url, { url = it.take(500); requestedPreview = null; entries = emptyList(); resetMapping() },
                                Modifier.fillMaxWidth(), label = "رابط فيديو أو قائمة YouTube", enabled = !busy, style = ViewerFieldStyle.Editor)
                            WorkButton(if (requestedPreview == null) "اعرض المقاطع" else "تحقّق من المعاينة", ViewerGlyph.Search, {
                                task("جارٍ معاينة المقاطع…") {
                                    val id = requestedPreview ?: api.previewYouTubeImport(url.trim()).also { requestedPreview = it }
                                    val result = withTimeoutOrNull(45_000) {
                                        var preview: JsonObject? = null
                                        while (preview == null) {
                                            val job = api.findServerMediaJob(id)
                                            when (job?.status?.value) {
                                                "completed" -> preview = job.result as? JsonObject ?: throw ViewerException(ViewerError.InvalidResponse)
                                                "failed", "cancelled" -> {
                                                    requestedPreview = null
                                                    error("تعذّرت معاينة الرابط. راجع تفاصيل العملية في التنزيلات.")
                                                }
                                                else -> delay(2500)
                                            }
                                        }
                                        preview
                                    } ?: error("المعاينة لا تزال قيد الانتظار. تحقّق منها بعد قليل.")
                                    entries = result.children("entries").mapNotNull { row ->
                                        row.string("videoId")?.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }?.let {
                                            YouTubeImportEntry(it, row.string("title").orEmpty(), row["available"] == JsonPrimitive(true))
                                        }
                                    }.distinctBy { it.id }
                                    singleVideo = entries.filter(YouTubeImportEntry::available).singleOrNull()?.id
                                    resetMapping()
                                    requestId = Uuid.random().toString()
                                    if (entries.none(YouTubeImportEntry::available)) error("لا توجد مقاطع متاحة في المعاينة.")
                                }
                            }, enabled = !busy && url.startsWith("https://"), filled = true)
                            if (playlist && entries.isNotEmpty()) Text("اقتراحات المطابقة مبنية على رقم الحلقة في عنوان المقطع. اختر أو غيّر المطابقة قبل الإرسال.")
                        }
                        items(entries, key = { it.id }) { entry ->
                            if (!entry.available) Text("${entry.title} · غير متاح", color = Design.current.colors.muted)
                            else if (!playlist) ViewerChip(singleVideo == entry.id, {
                                singleVideo = entry.id
                                requestId = Uuid.random().toString()
                            }, { Text(entry.title, maxLines = 2) }, enabled = !busy)
                            else {
                                val current = part.episodes.firstOrNull { it.id == playlistMapping[entry.id] }
                                val options: List<Episode?> = listOf(null) + part.episodes.filter { it == current || it.id !in playlistMapping.values }
                                ViewerLabeledChoice(entry.title, current, options, { it?.displayTitle() ?: "تخطّ هذا المقطع" },
                                    Modifier.fillMaxWidth(), enabled = !busy) { choice ->
                                    if (choice == null) playlistMapping.remove(entry.id) else playlistMapping[entry.id] = choice.id
                                    requestId = Uuid.random().toString()
                                }
                            }
                        }
                    }
                }
            }
            val readySource = when (mode) {
                VideoImportMode.Device -> local != null
                VideoImportMode.Server -> selected != null
                VideoImportMode.YouTube -> if (playlist) mapping.isNotEmpty() else singleVideo != null
            }
            WorkButton("راجع الربط${if (playlist) " · ${mapping.size}" else ""}", ViewerGlyph.Check, { review = true },
                enabled = !busy && readyTarget && readySource, primary = true, compact = true)
        }
    }
}

private suspend fun uploadVideo(api: ViewerApi, file: DesktopVideoSource, key: String, progress: (String) -> Unit): IncomingVideo {
    progress("جارٍ فحص الملف المختار…")
    val initial = api.startVideoUpload(file.name, file.size, file.sha256(), key)
    if (!isServerId(initial.id) || initial.offset !in 0..file.size) throw ViewerException(ViewerError.InvalidResponse)
    var offset = initial.offset
    while (offset < file.size) {
        progress("جارٍ رفع الفيديو · ${offset * 100 / file.size}%")
        val bytes = file.read(offset, minOf(4 * 1024 * 1024L, file.size - offset).toInt())
        val next = api.sendVideoChunk(initial.id, offset, bytes)
        if (next != offset + bytes.size) throw ViewerException(ViewerError.InvalidResponse)
        offset = next
    }
    progress("يتحقّق الخادم من الملف المرفوع…")
    val path = withTimeoutOrNull(180_000) {
        var ready: String? = null
        while (ready == null) {
            val receipt = api.completeVideoUpload(initial.id)
            if (receipt.complete) ready = receipt.relativePath ?: throw ViewerException(ViewerError.InvalidResponse)
            else delay(3000)
        }
        ready
    } ?: error("لا يزال التحقّق جاريًا. أعد الإرسال لاستكمال الربط دون إعادة الرفع.")
    for (page in 1..50) {
        val listing = api.serverIncoming("uploads", page)
        listing.files.firstOrNull { it.relativePath == path && it.byteSize == file.size }?.let { return it }
        if (!listing.truncated) break
    }
    error("تم رفع الملف، لكن لم يظهر في المجلد الوارد. تحقّق من التنزيلات.")
}
