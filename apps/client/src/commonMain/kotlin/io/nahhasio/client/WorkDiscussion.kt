package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.CommentMutation
import io.nahhasio.client.api.model.WorkActivityItem
import io.nahhasio.client.api.model.WorkActivityPage
import io.nahhasio.client.ui.*

internal val LocalPlayerDiscussion = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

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
internal fun WorkDiscussion(workId: String, state: ViewerState, model: ViewerViewModel, gutter: Dp = 0.dp) {
    val discussion = state.discussion?.takeIf { it.workId == workId }
    val result = discussion?.result
    val draft = discussion?.draft
    val busy = discussion == null || discussion.loading || discussion.saving
    var replacement by remember(workId) { mutableStateOf<DiscussionDraft?>(null) }
    var discard by remember(workId) { mutableStateOf(false) }
    var deleting by remember(workId) { mutableStateOf<WorkActivityItem?>(null) }
    LaunchedEffect(workId, discussion?.workId, discussion?.saving) {
        if (discussion == null) model.loadDiscussion(workId)
    }

    fun edit(next: DiscussionDraft?) {
        if (draft?.body?.isNotBlank() == true && next != draft) {
            replacement = next
            discard = true
        } else model.setDiscussionDraft(workId, next)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ViewerDivider()
        Text("نقاش العائلة", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WorkButton("اكتب تعليقًا", ViewerGlyph.Note, { edit(DiscussionDraft()) }, enabled = !busy)
            WorkButton(if (result?.ownReview == null) "اكتب مراجعة" else "عدّل مراجعتي", ViewerGlyph.Star, {
                edit(result?.ownReview?.editDraft() ?: DiscussionDraft(review = true))
            }, enabled = !busy && result != null)
            WorkButton("تحديث", ViewerGlyph.Reset, { model.loadDiscussion(workId, result?.page ?: 1) }, enabled = !busy)
        }
        if (draft != null) {
            DesignPanel {
                val label = when {
                    draft.review -> "مراجعتي"
                    draft.parentId != null -> "ردّ على ⁨${draft.targetName.orEmpty()}⁩"
                    draft.commentId != null -> "تعديل التعليق"
                    else -> "تعليق جديد"
                }
                ViewerField(draft.body, { model.setDiscussionDraft(workId, draft.copy(body = it.take(1200))) },
                    Modifier.fillMaxWidth(), label = label, enabled = !busy, singleLine = false, minLines = 2,
                    maxLines = 5, style = ViewerFieldStyle.Comment)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DesignAction("يحتوي على حرق", { model.setDiscussionDraft(workId, draft.copy(spoilers = !draft.spoilers)) },
                        selected = draft.spoilers, enabled = !busy)
                    if (draft.review) for (score in 1..5) {
                        DesignAction("⁦$score / 5⁩", { model.setDiscussionDraft(workId, draft.copy(rating = score)) },
                            selected = draft.rating == score, enabled = !busy)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkButton("حفظ", ViewerGlyph.Check, { model.saveDiscussion(workId, draft.mutation()) },
                        enabled = !busy && draft.body.isNotBlank() && (!draft.review || draft.rating in 1..5))
                    WorkButton("إلغاء", ViewerGlyph.Back, { edit(null) }, enabled = !busy)
                }
            }
        }
        if (busy) Status(if (discussion?.saving == true) "جارٍ الحفظ…" else "جارٍ تحميل النقاش…")
        discussion?.error?.let { Status(it.message, error = true) }
        if (result?.items?.isEmpty() == true) Status("لا توجد تعليقات في هذه الصفحة.")
        val entries = result?.items.orEmpty()
        val ownReview = result?.ownReview
        val visible = if (ownReview != null && entries.none { it.id == ownReview.id && it.kind == ownReview.kind }) {
            listOf(ownReview) + entries
        } else entries
        for (entry in visible) key(entry.kind, entry.id) {
            val parent = entry.parentId?.let { id -> entries.firstOrNull { it.id == id }?.author?.displayName }
            DiscussionEntry(entry, parent, state.viewerAccountId, busy, onEdit = { edit(entry.editDraft()) },
                onDelete = { deleting = entry },
                onReply = { edit(DiscussionDraft(parentId = entry.id, targetName = entry.author.displayName)) })
        }
        if (!busy && result != null && result.total > result.pageSize) {
            val pages = ((result.total.toLong() + result.pageSize - 1) / result.pageSize)
                .coerceAtMost(discoveryPageLimit.toLong()).toInt()
            DesignPagination(result.page, pages) { model.loadDiscussion(workId, it) }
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
    entry: WorkActivityItem, parent: String?, viewerId: String?, busy: Boolean,
    onEdit: () -> Unit, onDelete: () -> Unit, onReply: () -> Unit,
) {
    var revealed by remember(entry.updatedAt) { mutableStateOf(false) }
    var expanded by remember(entry.updatedAt) { mutableStateOf(false) }
    DesignPanel {
        Text("⁨${entry.author.displayName}⁩", style = MaterialTheme.typography.titleMedium)
        if (entry.parentId != null) Text(parent?.let { "ردّ على ⁨$it⁩" } ?: "ردّ على تعليق", color = Design.current.colors.muted)
        entry.rating?.let { DesignBadge("تقييم ⁦$it / 5⁩") }
        if (entry.containsSpoilers && !revealed) {
            WorkButton("عرض النص الذي يحتوي على حرق", ViewerGlyph.Info, { revealed = true })
        } else {
            val body = entry.body
            Text(if (expanded || body.length <= 280) body else "${body.take(280)}…")
            if (body.length > 280) WorkButton(if (expanded) "عرض أقل" else "عرض المزيد", ViewerGlyph.More, { expanded = !expanded })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!entry.isReview) WorkButton("ردّ", ViewerGlyph.Forward, onReply, enabled = !busy)
            if (entry.author.id.equals(viewerId, ignoreCase = true)) {
                WorkButton("تعديل", ViewerGlyph.Note, onEdit, enabled = !busy)
                WorkButton("إزالة", ViewerGlyph.Back, onDelete, enabled = !busy)
            }
        }
    }
}

private val WorkActivityItem.isReview get() = kind == WorkActivityItem.Kind.review

private fun WorkActivityItem.editDraft() = DiscussionDraft(
    commentId = id, body = body, spoilers = containsSpoilers, review = isReview, rating = rating ?: 0,
)
