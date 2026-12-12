package io.nahhasio.client.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal data class DesignDestination(val label: String, val glyph: ViewerGlyph)
internal enum class DesignNavigationStyle { Sidebar, Rail, Bottom, Tabs }

@Composable
internal fun DesignNavigation(
    items: List<DesignDestination>, active: DesignDestination, select: (DesignDestination) -> Unit,
    style: DesignNavigationStyle, modifier: Modifier = Modifier,
) {
    val label: @Composable (DesignDestination) -> Unit = {
        val chrome = style == DesignNavigationStyle.Sidebar || style == DesignNavigationStyle.Rail
        DesignAction(it.label, { select(it) },
            modifier = if (style == DesignNavigationStyle.Sidebar) Modifier.fillMaxWidth() else Modifier,
            tone = if (chrome) ActionTone.Ghost else ActionTone.Secondary,
            selected = active == it, size = ActionSize.Medium,
            icon = if (style == DesignNavigationStyle.Tabs) null else it.glyph,
            iconOnly = style == DesignNavigationStyle.Rail,
        )
    }
    when (style) {
        DesignNavigationStyle.Sidebar, DesignNavigationStyle.Rail ->
            Column(modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (item in items) label(item)
            }
        else -> FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (item in items) label(item)
        }
    }
}

@Composable
internal fun DesignBreadcrumbs(segments: List<String>, navigate: (Int) -> Unit) {
    FlowRow(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        for ((index, segment) in segments.withIndex()) {
            if (index > 0) Text("/", Modifier.align(Alignment.CenterVertically).padding(horizontal = 3.dp),
                color = Design.current.colors.muted)
            if (index == segments.lastIndex) Text(segment, Modifier.align(Alignment.CenterVertically).padding(6.dp),
                color = Design.current.colors.ink)
            else DesignAction(segment, { navigate(index) }, size = ActionSize.Small, tone = ActionTone.Ghost)
        }
    }
}

@Composable
internal fun DesignPagination(page: Int, pages: Int, change: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        DesignAction("السابق", { change(page - 1) }, tone = ActionTone.Outline, icon = ViewerGlyph.Back, enabled = page > 1)
        Text("⁦$page / $pages⁩", color = Design.current.colors.ink)
        DesignAction("التالي", { change(page + 1) }, tone = ActionTone.Outline, icon = ViewerGlyph.Forward, enabled = page < pages)
    }
}

@Composable
internal fun DesignCarousel(count: Int, index: Int, change: (Int) -> Unit, content: @Composable (Int) -> Unit) {
    val t = Design.current
    if (count < 1) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AnimatedContent(index, transitionSpec = {
            if (t.motion.selection == 0) EnterTransition.None togetherWith ExitTransition.None else {
                val direction = if (targetState > initialState) 1 else -1
                slideInHorizontally(tween(t.motion.selection, easing = t.motion.curve)) { it * direction / 3 }
                    .togetherWith(slideOutHorizontally(tween(t.motion.exit)) { -it * direction / 3 } + fadeOut(tween(t.motion.exit)))
            }
        }, label = "Carousel selection") { content(it) }
        DesignPagination(index + 1, count) { change(it - 1) }
    }
}

@Composable
internal fun DesignResizable(
    fraction: Float, change: (Float) -> Unit, first: @Composable () -> Unit, second: @Composable () -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val current by rememberUpdatedState(fraction)
    val update by rememberUpdatedState(change)
    val p = Design.current.colors
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1)
        if (maxWidth < 360.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { first(); second() }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(fraction)) { first() }
                Box(Modifier.width(28.dp).height(76.dp).pointerInput(rtl, widthPx) {
                    var position = current
                    detectHorizontalDragGestures(
                        onDragStart = { position = current },
                    ) { event, delta ->
                        event.consume()
                        position = (position + delta / widthPx * if (rtl) -1 else 1).coerceIn(.25f, .75f)
                        update(position)
                    }
                }.semantics {
                    contentDescription = "حجم اللوحة"
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, .25f.. .75f)
                    setProgress { update(it.coerceIn(.25f, .75f)); true }
                }, contentAlignment = Alignment.Center) {
                    Box(Modifier.width(3.dp).height(32.dp).background(p.muted, Design.current.shape(SurfaceKind.Control)))
                }
                Box(Modifier.weight(1f - fraction)) { second() }
            }
        }
    }
}

@Composable
internal fun DesignTable(headers: List<String>, rows: List<List<String>>) {
    val t = Design.current
    Column(Modifier.fillMaxWidth()) {
        for ((index, row) in (listOf(headers) + rows).withIndex()) {
            Row(Modifier.fillMaxWidth().background(if (index % 2 == 0) t.colors.raised else Color.Transparent)
                .padding(horizontal = 10.dp, vertical = 7.dp)) {
                for (cell in row) Text(cell, Modifier.weight(1f), color = t.colors.ink,
                    style = if (index == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun DesignSkeleton(modifier: Modifier = Modifier) {
    val t = Design.current
    Box(modifier.background(t.colors.raised, t.shape(SurfaceKind.Control)).semantics { stateDescription = "جارٍ التحميل" })
}
