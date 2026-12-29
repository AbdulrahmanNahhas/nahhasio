package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.CommentMutation
import io.nahhasio.client.api.model.WorkActivityItem
import io.nahhasio.client.api.model.WorkActivityPage
import io.nahhasio.client.ui.*

internal val LocalPlayerDiscussion = staticCompositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

internal data class DiscussionState(
    val workId: String,
    val result: WorkActivityPage? = null,
    val draft: DiscussionDraft? = null,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val error: ViewerError? = null,
)

internal data class DiscussionDraft(
    val commentId: String? = null,
    val parentId: String? = null,
    val targetName: String? = null,
    val body: String = "",
    val spoilers: Boolean = false,
    val review: Boolean = false,
    val rating: Int = 0,
) {
    fun mutation() = CommentMutation(
        action = if (commentId == null) CommentMutation.Action.create else CommentMutation.Action.update,
        kind = if (review) CommentMutation.Kind.review else CommentMutation.Kind.comment,
        rating = rating.takeIf { review && it in 1..5 },
        commentId = commentId,
        parentId = parentId,
        body = body.trim(),
        containsSpoilers = spoilers,
    )
}

@Composable
internal fun WorkDiscussionSheet(
    workId: String, title: String, state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    dismiss: () -> Unit,
) {
    val p = Design.current.colors
    ViewerDialog(dismiss) {
        ViewerDialogFrame(Modifier.padding(12.dp).sizeIn(maxWidth = 540.dp, maxHeight = 660.dp).fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("نقاش العائلة", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        Text("⁨$title⁩", color = p.muted, style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(dismiss, Modifier.semantics { contentDescription = "إغلاق النقاش" }) {
                        ViewerIcon(ViewerGlyph.Close, p.muted)
                    }
                }
                ViewerDivider(color = p.line.copy(alpha = .55f))
                WorkDiscussion(workId, state, model, decodeImage, Modifier.weight(1f), showHeading = false)
            }
        }
    }
}

@Composable
internal fun WorkDiscussion(
    workId: String, state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    modifier: Modifier = Modifier.height(460.dp), showHeading: Boolean = true,
) {
    val discussion = state.discussion?.takeIf { it.workId == workId }
    val result = discussion?.result
    val currentDraft = discussion?.draft
    val draft = currentDraft ?: DiscussionDraft()
    val busy = discussion == null || discussion.loading || discussion.saving
    var replacement by remember(workId) { mutableStateOf<DiscussionDraft?>(null) }
    var discard by remember(workId) { mutableStateOf(false) }
    var deleting by remember(workId) { mutableStateOf<WorkActivityItem?>(null) }
    val composerFocus = remember { FocusRequester() }
    val list = key(workId) { rememberLazyListState() }
    val entries = result?.items.orEmpty()
    val comments = entries.filterNot { it.isReview }.associateBy { it.id }
    val ownReview = result?.ownReview
    val messages = if (ownReview != null && entries.none { it.id == ownReview.id && it.kind == ownReview.kind }) {
        (entries + ownReview).sortedByDescending { it.createdAt }
    } else entries
    val replyTarget = draft.parentId?.let(comments::get)
    LaunchedEffect(workId, discussion?.workId, discussion?.saving) {
        if (discussion == null) model.loadDiscussion(workId)
    }
    LaunchedEffect(result?.page, messages.firstOrNull()?.id) {
        if (messages.isNotEmpty()) list.scrollToItem(0)
    }
    LaunchedEffect(draft.commentId, draft.parentId, draft.review) {
        if (draft.commentId != null || draft.parentId != null || draft.review) composerFocus.requestFocus()
    }

    fun edit(next: DiscussionDraft?) {
        if (currentDraft?.body?.isNotBlank() == true && next != currentDraft) {
            replacement = next
            discard = true
        } else model.setDiscussionDraft(workId, next)
    }

    val design = Design.current
    val p = design.colors
    Column(modifier.fillMaxWidth()) {
        if (showHeading) {
            ViewerDivider()
            Text("نقاش العائلة", Modifier.padding(12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (discussion?.error != null) item("error") { Status(discussion.error.message, error = true) }
            if (messages.isEmpty()) item("empty") {
                if (busy) Status("جارٍ تحميل النقاش…")
                else if (result != null) Status("لا توجد تعليقات أو مراجعات بعد.")
            }
            items(messages, key = { "${it.kind}:${it.id}" }) { entry ->
                DiscussionEntry(entry, entry.parentId?.let(comments::get),
                    entry.author.id.equals(state.viewerAccountId, ignoreCase = true),
                    busy, model, decodeImage, onEdit = { edit(entry.editDraft()) },
                    onDelete = { deleting = entry },
                    onReply = { edit(DiscussionDraft(parentId = entry.id, targetName = entry.author.displayName)) })
            }
            if (!busy && result != null && result.total > result.pageSize) item("pages") {
                val pages = ((result.total.toLong() + result.pageSize - 1) / result.pageSize)
                    .coerceAtMost(discoveryPageLimit.toLong()).toInt()
                DesignPagination(result.page, pages) { model.loadDiscussion(workId, it) }
            }
        }
        ViewerDivider(color = p.line.copy(alpha = .55f))
        Column(Modifier.fillMaxWidth().background(p.panel).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val alternateMode = draft.review || draft.parentId != null || draft.commentId != null
            if (alternateMode && !draft.review) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        if (draft.parentId != null) DiscussionQuote(replyTarget, fallbackAuthor = draft.targetName)
                        else if (!draft.review) Text("تعديل التعليق",
                            color = p.muted, style = MaterialTheme.typography.labelLarge)
                    }
                    IconButton({ edit(null) }, Modifier.size(40.dp).semantics { contentDescription = "إلغاء" }, enabled = !busy) {
                        ViewerIcon(ViewerGlyph.Close, p.muted, Modifier.size(17.dp))
                    }
                }
            }
            if (draft.review) {
                val fill = when {
                    design.phantom -> p.accent
                    design.settings.dark -> Color(0xFFFFC765)
                    else -> Color(0xFF946100)
                }
                Row(Modifier.fillMaxWidth()) {
                    for (score in 1..5) {
                        val filled = score <= draft.rating
                        IconButton({ model.setDiscussionDraft(workId, draft.copy(rating = score)) },
                            Modifier.weight(1f).semantics {
                                contentDescription = "تقييم ⁦$score / 5⁩"
                                selected = score == draft.rating
                            }, enabled = !busy) {
                            ViewerIcon(if (filled) ViewerGlyph.FilledStar else ViewerGlyph.Star,
                                if (filled) fill else p.muted, Modifier.size(24.dp))
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val placeholder = when {
                    draft.review -> "اكتب مراجعة…"
                    draft.parentId != null -> "اكتب ردّك…"
                    else -> "اكتب رسالة…"
                }
                ViewerField(draft.body, { model.setDiscussionDraft(workId, draft.copy(body = it.take(1200))) },
                    Modifier.weight(1f).focusRequester(composerFocus).semantics { contentDescription = placeholder },
                    placeholder = placeholder, enabled = !busy, singleLine = false, maxLines = 3, style = ViewerFieldStyle.Comment)
                val submit = when {
                    draft.commentId != null -> "حفظ التعديل"
                    draft.review -> "نشر المراجعة"
                    draft.parentId != null -> "إرسال الردّ"
                    else -> "إرسال الرسالة"
                }
                val canSend = !busy && draft.body.isNotBlank() && (!draft.review || draft.rating in 1..5)
                ViewerTooltip(submit, enabled = canSend) {
                    DesignAction(submit, { model.saveDiscussion(workId, draft.mutation()) },
                        enabled = canSend, loading = discussion?.saving == true, iconOnly = true,
                        icon = if (draft.commentId != null) ViewerGlyph.Check else ViewerGlyph.Forward)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val source = remember { MutableInteractionSource() }
                val hovered by source.collectIsHoveredAsState()
                val shape = design.shape(SurfaceKind.Control)
                Row(Modifier.heightIn(min = 40.dp).clip(shape).background(if (hovered) p.raised else p.panel)
                    .hoverable(source, enabled = !busy)
                    .toggleable(draft.spoilers, enabled = !busy, role = Role.Checkbox,
                        onValueChange = { model.setDiscussionDraft(workId, draft.copy(spoilers = it)) })
                    .padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Checkbox(draft.spoilers, onCheckedChange = null, enabled = !busy,
                        colors = CheckboxDefaults.colors(checkedColor = p.accent, checkmarkColor = p.onAccent))
                    Text("حرق أحداث", color = p.muted, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.weight(1f))
                if (!alternateMode || draft.review) {
                    val label = when {
                        draft.review -> "إلغاء المراجعة"
                        ownReview == null -> "اكتب مراجعة"
                        else -> "عدّل مراجعتي"
                    }
                    ViewerTooltip(label) {
                        IconButton({ edit(if (draft.review) null else ownReview?.editDraft() ?: DiscussionDraft(review = true)) },
                            Modifier.size(40.dp).semantics { contentDescription = label }, enabled = !busy && (draft.review || result != null)) {
                            ViewerIcon(if (draft.review) ViewerGlyph.Close else ViewerGlyph.Star, p.muted, Modifier.size(18.dp))
                        }
                    }
                }
                ViewerTooltip("تحديث النقاش") {
                    IconButton({ model.loadDiscussion(workId, result?.page ?: 1) },
                        Modifier.size(40.dp).semantics { contentDescription = "تحديث النقاش" }, enabled = !busy) {
                        ViewerIcon(ViewerGlyph.Reset, p.muted, Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    if (discard) ViewerConfirmation("تجاهل المسودة؟", "تجاهل", ViewerGlyph.Back, busy,
        dismiss = { discard = false }, confirm = { discard = false; model.setDiscussionDraft(workId, replacement) }) {
        Text("سيُحذف النص الذي لم تحفظه.")
    }
    deleting?.let { entry ->
        ViewerConfirmation("إزالة المشاركة؟", "إزالة", ViewerGlyph.Back, busy,
            dismiss = { deleting = null }, confirm = {
                deleting = null
                val kind = if (entry.isReview) CommentMutation.Kind.review else CommentMutation.Kind.comment
                model.saveDiscussion(workId, CommentMutation(action = CommentMutation.Action.delete, kind = kind, commentId = entry.id))
            }) { Text("ستُزال مشاركتك من نقاش هذا العمل.") }
    }
}

@Composable
private fun DiscussionEntry(
    entry: WorkActivityItem, parent: WorkActivityItem?, own: Boolean, busy: Boolean,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    onEdit: () -> Unit, onDelete: () -> Unit, onReply: () -> Unit,
) {
    var revealed by remember(entry.updatedAt) { mutableStateOf(false) }
    var expanded by remember(entry.updatedAt) { mutableStateOf(false) }
    val design = Design.current
    val shape = design.shape(SurfaceKind.Card, if (own) 1 else 0)
    val avatar: @Composable () -> Unit = {
        AccountAvatar(entry.author.avatarKey, model, decodeImage, Modifier.size(36.dp))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (own) Arrangement.Start else Arrangement.End) {
        if (own) {
            avatar()
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f, fill = false).widthIn(max = 480.dp),
            horizontalAlignment = if (own) Alignment.Start else Alignment.End) {
            Surface(shape = shape, color = if (own) design.colors.raised else design.colors.canvas,
                border = BorderStroke(1.dp, design.colors.line.copy(alpha = .58f))) {
                Column(Modifier.widthIn(min = 138.dp).padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("⁨${entry.author.displayName}⁩", color = design.colors.ink,
                        style = MaterialTheme.typography.labelLarge)
                    if (entry.parentId != null) DiscussionQuote(parent)
                    entry.rating?.let { Text("مراجعة · ⁦$it / 5⁩", color = design.colors.muted,
                        style = MaterialTheme.typography.labelMedium) }
                    if (entry.containsSpoilers && !revealed) {
                        DesignAction("إظهار الحرق", { revealed = true }, tone = ActionTone.Outline,
                            size = ActionSize.Small, icon = ViewerGlyph.Warning)
                    } else {
                        val body = entry.body
                        Text(if (expanded || body.length <= 280) body else "${body.take(280)}…")
                        if (body.length > 280) DesignAction(if (expanded) "عرض أقل" else "عرض المزيد",
                            { expanded = !expanded }, tone = ActionTone.Ghost, size = ActionSize.Small)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!entry.isReview) DesignAction("ردّ", onReply, tone = ActionTone.Ghost, size = ActionSize.Small, enabled = !busy)
                if (own) {
                    DesignAction("تعديل", onEdit, tone = ActionTone.Ghost, size = ActionSize.Small, enabled = !busy)
                    DesignAction("حذف", onDelete, tone = ActionTone.Ghost, size = ActionSize.Small, enabled = !busy)
                }
            }
        }
        if (!own) {
            Spacer(Modifier.width(8.dp))
            avatar()
        }
    }
}

@Composable
private fun DiscussionQuote(parent: WorkActivityItem?, fallbackAuthor: String? = null) {
    val design = Design.current
    val author = parent?.author?.displayName ?: fallbackAuthor
    val excerpt = when {
        parent == null -> null
        parent.containsSpoilers -> "تعليق يحتوي على حرق"
        else -> parent.body.lineSequence().firstOrNull { it.isNotBlank() }?.take(160)
    }
    Row(Modifier.background(design.colors.line.copy(alpha = .18f), design.shape(SurfaceKind.Control))
        .padding(horizontal = 9.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ViewerIcon(ViewerGlyph.Back, design.colors.muted, Modifier.size(14.dp))
        Column {
            Text(author?.let { "ردّ على ⁨$it⁩" } ?: "ردّ على تعليق", color = design.colors.muted,
                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (excerpt != null) Text("⁨$excerpt⁩", color = design.colors.ink, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val WorkActivityItem.isReview get() = kind == WorkActivityItem.Kind.review

private fun WorkActivityItem.editDraft() = DiscussionDraft(
    commentId = id, body = body, spoilers = containsSpoilers, review = isReview, rating = rating ?: 0,
)
