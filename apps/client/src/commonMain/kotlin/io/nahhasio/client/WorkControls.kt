package io.nahhasio.client

import io.nahhasio.client.ui.ViewerConfirmation
import io.nahhasio.client.ui.ViewerGlyph
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState

internal data class WorkWatchChange(
    val title: String, val watched: Boolean, val installmentId: String? = null, val episodeId: String? = null,
    val scope: WorkWatchScope? = null,
)

internal data class WorkWatchScope(val seasons: Int, val otherInstallments: Int, val episodes: Int, val units: Int)

internal fun WorkWatchChange.withScope(detail: WorkDetail, viewing: WorkViewerState): WorkWatchChange {
    val changed = viewing.units.filter {
        it.isReleased && it.isPlayed != watched && (installmentId == null || it.installmentId == installmentId) &&
            (episodeId == null || it.episodeId == episodeId)
    }
    val parts = changed.map { it.installmentId }.toSet()
    val seasons = detail.installments.count { it.id in parts && it.kind == Installment.Kind.season }
    return copy(scope = WorkWatchScope(seasons, parts.size - seasons, changed.count { it.episodeId != null }, changed.size))
}

@Composable
internal fun WorkWatchConfirmation(change: WorkWatchChange, busy: Boolean, dismiss: () -> Unit, confirm: () -> Unit) {
    val bulk = change.episodeId == null
    val headline = when {
        bulk && change.watched -> "تعيين الكل كمُشاهد؟"
        bulk -> "إلغاء مشاهدة الكل؟"
        change.watched -> "تعيين الحلقة كمُشاهدة؟"
        else -> "إلغاء مشاهدة الحلقة؟"
    }
    val scope = change.scope
    ViewerConfirmation(headline, if (change.watched) "تعيين كمُشاهد" else "إلغاء المشاهدة",
        ViewerGlyph.Check, busy, dismiss, confirm, canConfirm = !bulk || (scope?.units ?: 0) > 0) {
        Text("⁨${change.title}⁩", style = MaterialTheme.typography.bodyMedium)
        if (bulk && scope != null) {
            if (scope.units == 0) Text("لا توجد مشاهدات تحتاج إلى تغيير.")
            else Text(listOfNotNull(
                "المواسم: ⁦${scope.seasons}⁩".takeIf { scope.seasons > 0 },
                "الإصدارات الأخرى: ⁦${scope.otherInstallments}⁩".takeIf { scope.otherInstallments > 0 },
                "الحلقات: ⁦${scope.episodes}⁩".takeIf { scope.episodes > 0 },
            ).joinToString(" · "), style = MaterialTheme.typography.labelLarge)
        }
    }
}
