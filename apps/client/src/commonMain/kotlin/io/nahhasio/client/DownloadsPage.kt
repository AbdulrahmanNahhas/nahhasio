package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*

@Composable
internal fun DownloadLinks(state: ViewerState, model: ViewerViewModel) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WorkButton("تنزيلات هذا الجهاز", ViewerGlyph.Download, { model.navigate(ViewerDestination.DeviceDownloads) })
        if (state.viewerIsAdmin) {
            WorkButton("عمليات خادم المنزل", ViewerGlyph.Server, { model.navigate(ViewerDestination.ServerDownloads) })
        }
    }
}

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
internal fun DownloadWorkspace(state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState) {
    val server = state.destination == ViewerDestination.ServerDownloads
    DiscoveryGrid(layout, grid, columns = if (layout.narrow) 1 else 2) {
        fullWidth("downloads-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.canGoBack) WorkBack(model::back)
                ViewerPageHeading(state.destination.label, if (server) "حالة أحدث عمليات الوسائط التي ينفّذها خادم المنزل."
                    else "الملفات المتاحة للمشاهدة على هذا الجهاز.", state.destination.glyph)
                if (server && state.viewerIsAdmin) {
                    WorkButton("تحديث", ViewerGlyph.Reset, model::retryDiscovery, enabled = !state.busy)
                }
            }
        }
        if (!server) fullWidth("device-downloads-status") {
            DesignPanel {
                Text("التنزيل المحلي غير متاح في هذا الإصدار.", style = MaterialTheme.typography.titleMedium)
                Text("سجلّ الحساب يبيّن ما سُجّل من أجهزتك، ولا يثبت توفّر الملفات على هذا الجهاز.", color = Design.current.colors.muted)
                WorkButton("عرض سجلّ التنزيلات", ViewerGlyph.Download, { model.navigate(ViewerDestination.Downloads) })
            }
        }
        if (server) {
            for (job in state.serverMediaJobs.orEmpty()) item(key = job.id) {
                DesignPanel {
                    Text("⁨${job.label ?: "عملية وسائط"}⁩", style = MaterialTheme.typography.titleMedium)
                    val running = job.status.value == "running"
                    DesignBadge(if (running && job.cancelRequested) "طُلب الإلغاء" else downloadStateLabel(job.status.value),
                        emphasized = running)
                    if (running) {
                        val progress = job.progress.coerceIn(0, 100)
                        LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("⁦$progress%⁩", style = MaterialTheme.typography.labelMedium)
                    }
                    Text("⁦${job.createdAt.take(10)}⁩", color = Design.current.colors.muted)
                }
            }
            fullWidth("server-downloads-status") {
                when {
                    !state.viewerIsAdmin -> Status("يتطلّب عرض عمليات الخادم صلاحية المشرف.")
                    state.error != null -> Status(state.error.message, error = true)
                    state.busy -> Status("جارٍ تحميل عمليات الخادم…")
                    state.serverMediaJobs?.isEmpty() == true -> Status("لا توجد عمليات وسائط مسجّلة.")
                }
            }
        }
    }
}
