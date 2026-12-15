package io.nahhasio.client

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import io.nahhasio.client.ui.DesignBadge
import io.nahhasio.client.ui.ViewerConfirmation
import io.nahhasio.client.ui.ViewerGlyph

@Composable
internal fun ConfirmDeviceSave(
    title: String, saved: Boolean, busy: Boolean, dismiss: () -> Unit, confirm: () -> Unit,
) {
    ViewerConfirmation(
        if (saved) "إلغاء حفظ العمل؟" else "حفظ العمل دون اتصال؟",
        if (saved) "إلغاء الحفظ" else "حفظ",
        if (saved) ViewerGlyph.FilledBookmark else ViewerGlyph.Bookmark, busy, dismiss = dismiss, confirm = confirm,
    ) {
        Text("⁨$title⁩")
        Text(if (saved) "تُزال بيانات العمل وصورته المحفوظة فقط. تبقى الفيديوهات المنزّلة."
            else "تُحفظ بيانات العمل وصورته لتصفّحه دون اتصال.")
    }
}

@Composable
internal fun DeviceBadges(saved: SavedWorkEntry?, downloaded: DeviceDownload?, showMissingVideo: Boolean = false) {
    if (saved != null) {
        DesignBadge(if (saved.availableOffline) "بيانات العمل محفوظة" else "النسخة المحفوظة تحتاج إلى التحقّق",
            emphasized = saved.availableOffline)
        if ((saved.pendingCount ?: 0) > 0) DesignBadge("تغييرات محلية غير متزامنة")
    }
    when {
        downloaded != null -> DesignBadge(if (downloaded.availableOffline) "فيديو منزّل" else "الفيديو يحتاج إلى التحقّق",
            emphasized = downloaded.availableOffline)
        showMissingVideo -> DesignBadge("لم يُنزّل الفيديو")
    }
}
