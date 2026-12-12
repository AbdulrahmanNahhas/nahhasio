package io.nahhasio.client

import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ViewerPlaceholder(state: ViewerState, model: ViewerViewModel, layout: ViewerLayout) {
    val route = state.route
    val page = route.destination
    val detail = route as? ViewerRoute.Detail
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(
        start = layout.gutter, end = layout.gutter, top = 24.dp, bottom = 32.dp + LocalFloatingBarClearance.current,
    ), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (state.canGoBack) WorkBack(model::back, "رجوع")
        ViewerIcon(page.glyph, MaterialTheme.colorScheme.primary, Modifier.size(32.dp))
        if (detail?.title != null) {
            Text(detail.kind.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(detail?.let { it.title ?: it.kind.label } ?: page.label,
            Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        Text("قريبًا في تطبيق نحّاسيو", style = MaterialTheme.typography.titleMedium)
        Text(page.placeholderDescription(), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge)
        if (detail != null) {
            ViewerPageLink(page.label, page.glyph) { model.navigate(page) }
        } else {
            for (child in page.childDestinations()) {
                ViewerPageLink(child.label, child.glyph) { model.navigate(child) }
            }
        }
    }
}

@Composable
private fun ViewerPageLink(label: String, glyph: ViewerGlyph, open: () -> Unit) {
    Surface(onClick = open, modifier = Modifier.widthIn(max = 510.dp).fillMaxWidth().pointerHoverIcon(PointerIcon.Hand),
        shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ViewerIcon(glyph, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(22.dp))
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            ViewerIcon(ViewerGlyph.Forward, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp))
        }
    }
}

private fun ViewerDestination.placeholderDescription() = when (this) {
    ViewerDestination.Trailers -> "هنا ستظهر الشارات والإعلانات التشويقية عند انتقالها إلى التطبيق."
    ViewerDestination.Saved, ViewerDestination.DeviceSaved -> "يمكنك تصفّح الأعمال المحفوظة على هذا الجهاز."
    ViewerDestination.Downloads -> "إدارة تنزيلات الجهاز وتنزيلات خادم المنزل ليست متاحة بعد."
    ViewerDestination.DeviceDownloads -> "ستدير هنا الملفات المنزّلة إلى هذا الجهاز للمشاهدة دون اتصال."
    ViewerDestination.ServerDownloads -> "ستدير هنا التنزيلات التي ينفّذها خادم المنزل."
    ViewerDestination.About -> "ستجد هنا معلومات الإصدار والتحديثات."
    ViewerDestination.Watch -> "التشغيل المباشر من هذه الصفحة غير متاح بعد. ابدأ المشاهدة من صفحة العمل أو الحلقة."
    ViewerDestination.Home, ViewerDestination.Browse, ViewerDestination.Search, ViewerDestination.Directory,
    ViewerDestination.Episodes, ViewerDestination.People, ViewerDestination.Studios, ViewerDestination.Planets,
    ViewerDestination.Calendar, ViewerDestination.History, ViewerDestination.Collections, ViewerDestination.Library,
    ViewerDestination.Settings, ViewerDestination.Profile, ViewerDestination.Awards -> ""
}
