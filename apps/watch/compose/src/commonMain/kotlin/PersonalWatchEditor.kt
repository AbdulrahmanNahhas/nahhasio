package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.ProfileEntry
import io.nahhasio.client.api.model.ViewerUnitState
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState
import io.nahhasio.client.ui.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun PersonalWorkCard(
    entry: ProfileEntry, section: PersonalSection, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?,
    enabled: Boolean, modifier: Modifier = Modifier, manage: (() -> Unit)? = null,
    allowRemoveFavorite: Boolean = true,
) {
    val workId = entry.workId ?: return
    val poster by rememberCatalogBitmapId(entry.artworkId?.takeIf(::isServerId), 320, model, decode)
    val open = { model.openWork(workId) }
    val remove = if (section == PersonalSection.Favorites && allowRemoveFavorite) ({ model.removePersonalFavorite(workId) }) else null
    val caption = entry.detail ?: when (section) {
        PersonalSection.Watching -> "قيد المشاهدة"
        PersonalSection.Favorites -> ""
        else -> entry.createdAt?.take(10)?.let { "⁦$it⁩" }.orEmpty()
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        WorkPosterCard(entry.name, caption, poster, enabled = enabled, liftActions = buildList {
            add(CardLiftAction("فتح العمل", ViewerGlyph.Browse, open))
            manage?.let { add(CardLiftAction("إدارة المشاهدة", ViewerGlyph.Settings, it)) }
            remove?.let { add(CardLiftAction("إزالة من المفضلة", ViewerGlyph.Heart, watched = false, destructive = true, invoke = it)) }
        }, open = open)
        if (section == PersonalSection.Watched && entry.detail != null) {
            entry.createdAt?.take(10)?.let {
                Text("⁦$it⁩", Modifier.padding(horizontal = 2.dp), color = Design.current.colors.muted,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
        if (manage != null) DesignAction("إدارة المشاهدة", manage, tone = ActionTone.Ghost, size = ActionSize.Small,
            enabled = enabled, icon = ViewerGlyph.Settings)
    }
}

@Composable
internal fun PersonalWatchEditor(entry: ProfileEntry, state: ViewerState, model: ViewerViewModel, dismiss: () -> Unit) {
    val workId = entry.workId ?: return
    var reload by remember(workId) { mutableIntStateOf(0) }
    var data by remember(workId) { mutableStateOf<Pair<WorkDetail, WorkViewerState>?>(null) }
    var error by remember(workId) { mutableStateOf<ViewerError?>(null) }
    var selectedKey by remember(entry.id) { mutableStateOf<Pair<String, String?>?>(null) }
    var selectedPart by remember(workId) { mutableStateOf<String?>(null) }
    var clearUnit by remember(workId) { mutableStateOf<ViewerUnitState?>(null) }
    val p = Design.current.colors
    LaunchedEffect(workId, reload) {
        error = null
        data = null
        try {
            val loaded = model.personalWatchDetails(workId)
            val units = loaded.second.units.filter(ViewerUnitState::isReleased)
            val initial = units.firstOrNull { it.targetKey == selectedKey }
                ?: units.firstOrNull { it.stateId == entry.id }
                ?: units.firstOrNull { it.positionSeconds > 0 && !it.isPlayed }
                ?: units.firstOrNull { it.isPlayed }
                ?: units.firstOrNull()
            selectedKey = initial?.targetKey
            selectedPart = initial?.installmentId
            data = loaded
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ViewerException) {
            error = failure.reason
        }
    }

    val loaded = data
    var editError by remember(workId) { mutableStateOf(false) }
    var attempted by remember(workId) { mutableStateOf(false) }
    LaunchedEffect(state.mutating, state.error) {
        if (attempted && !state.mutating && state.error != null) editError = true
    }
    val canEdit = !state.busy && !editError
    fun save(work: WorkDetail, unit: ViewerUnitState, clear: Boolean) {
        attempted = true
        model.editPersonalWatch(work, unit, clear) { updated ->
            attempted = false
            data = work to updated
            editError = false
        }
    }
    ViewerPanelDialog({ if (!state.mutating) dismiss() }, Modifier.widthIn(max = 610.dp).fillMaxWidth(.94f)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("إدارة المشاهدة", color = p.ink, style = MaterialTheme.typography.headlineSmall)
                Text("⁨${entry.name}⁩", color = p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            DesignAction("إغلاق", dismiss, tone = ActionTone.Ghost, size = ActionSize.Small, enabled = !state.mutating,
                icon = ViewerGlyph.Close, iconOnly = true)
        }

        if (loaded == null) {
            Status(error?.message ?: "جارٍ تحميل الحلقات والإصدارات…", error = error != null)
            if (error != null) WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { reload++ })
            return@ViewerPanelDialog
        }
        val (work, viewing) = loaded
        val released = remember(viewing) { viewing.units.filter(ViewerUnitState::isReleased) }
        val parts = remember(work, released) { work.installments.filter { part -> released.any { it.installmentId == part.id } } }
        val part = parts.firstOrNull { it.id == selectedPart }
        if (part == null) {
            Status("لا توجد حلقات أو إصدارات متاحة لتعديلها.")
            return@ViewerPanelDialog
        }
        if (parts.size > 1) ViewerChoice("الإصدار", part, parts, { it.displayTitle() }, Modifier.fillMaxWidth()) { choice ->
            selectedPart = choice.id
            selectedKey = released.firstOrNull { it.installmentId == choice.id }?.targetKey
        }
        val units = remember(released, part.id) { released.filter { it.installmentId == part.id } }
        val unit = units.firstOrNull { it.targetKey == selectedKey } ?: units.first()
        if (units.size > 1) {
            LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 285.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(units, key = { it.episodeId ?: it.installmentId }) { candidate ->
                    DesignMenuItem(DesignMenuEntry(
                        work.watchUnitTitle(candidate), if (candidate.isPlayed) ViewerGlyph.Check else ViewerGlyph.Episodes,
                        enabled = !state.mutating, selected = unit.targetKey == candidate.targetKey,
                    )) { selectedKey = candidate.targetKey }
                }
            }
        }
        ViewerPagePanel(Modifier.fillMaxWidth()) {
            Text("⁨${work.watchUnitTitle(unit)}⁩", style = MaterialTheme.typography.titleMedium)
            val position = unit.positionSeconds
            val duration = unit.durationSeconds
            if (unit.isPlayed) Text("تمّت المشاهدة", color = p.accent)
            else if (position == 0) Text("لم تبدأ المشاهدة", color = p.muted)
            if (position > 0) {
                if (duration != null && duration > 0) {
                    LinearProgressIndicator(progress = { position.toFloat().div(duration).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth())
                }
                Text("موضع الاستئناف: ⁦${videoTime(position.toDouble())}⁩", color = p.muted)
            }
        }
        if (editError) {
            state.error?.let { Status(it.message, error = true) }
            WorkButton("تحميل الحالة الحالية", ViewerGlyph.Reset, { attempted = false; editError = false; reload++ }, enabled = !state.busy)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WorkButton(if (unit.episodeId == null) "فتح الإصدار" else "فتح الحلقة", ViewerGlyph.Forward, {
                dismiss()
                model.openPersonalWatchUnit(work, unit)
            }, enabled = !state.busy)
            WorkButton(if (unit.isPlayed) "إلغاء علامة المشاهدة" else "تعيين كمُشاهد", ViewerGlyph.Check,
                { save(work, unit, clear = false) }, enabled = canEdit)
            if (unit.isPlayed || unit.positionSeconds > 0) {
                WorkButton("مسح التقدّم", ViewerGlyph.Reset, { clearUnit = unit }, enabled = canEdit)
            }
        }
    }
    if (loaded != null) clearUnit?.let { unit ->
        ViewerConfirmation("مسح تقدّم المشاهدة؟", "مسح التقدّم", ViewerGlyph.Reset, state.busy,
            dismiss = { clearUnit = null }, confirm = {
                clearUnit = null
                save(loaded.first, unit, clear = true)
            }) {
            Text("⁨${loaded.first.watchUnitTitle(unit)}⁩")
            Text("يُزال موضع الاستئناف وعلامة المشاهدة لهذه الحلقة أو هذا الإصدار فقط.")
        }
    }
}

private val ViewerUnitState.targetKey get() = installmentId to episodeId

private fun WorkDetail.watchUnitTitle(unit: ViewerUnitState): String {
    val part = installments.firstOrNull { it.id == unit.installmentId } ?: return displayTitle()
    return part.episodes.firstOrNull { it.id == unit.episodeId }?.displayTitle() ?: part.displayTitle()
}
