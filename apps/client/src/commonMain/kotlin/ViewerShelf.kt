package io.nahhasio.client

import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.viewerButtonMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun ViewerShelf(
    title: String, layout: ViewerLayout, open: (() -> Unit)? = null,
    inset: androidx.compose.ui.unit.Dp = layout.gutter,
    gap: androidx.compose.ui.unit.Dp = layout.posterGap,
    controls: @Composable RowScope.() -> Unit = {},
    edgeClearance: androidx.compose.ui.unit.Dp = 0.dp,
    content: LazyListScope.() -> Unit,
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val distance = with(LocalDensity.current) { (if (layout.narrow) 218.dp else 390.dp).toPx() }
    val wheelStep = with(LocalDensity.current) { 48.dp.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val overlay = LocalCardOverlay.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = inset),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f)) { ViewerShelfTitle(title, open, Modifier) }
            controls()
            if (!layout.narrow && (list.canScrollBackward || list.canScrollForward)) {
                ViewerShelfArrow(false, list.canScrollBackward) { scope.launch { list.animateScrollBy(-distance) } }
                ViewerShelfArrow(true, list.canScrollForward) { scope.launch { list.animateScrollBy(distance) } }
            }
        }
        LazyRow(
            state = list,
            contentPadding = PaddingValues(start = maxOf(inset, edgeClearance), end = maxOf(inset, edgeClearance),
                top = 19.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxWidth().pointerInput(list, rtl, wheelStep) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.firstOrNull() ?: continue
                        val delta = horizontalShelfDelta(
                            change.scrollDelta.x, change.scrollDelta.y, event.keyboardModifiers.isShiftPressed, rtl,
                        )
                        if (delta != 0f && list.dispatchRawDelta(delta * wheelStep) != 0f) {
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            }.shelfMouseDrag(list).platformShelfWheel { step ->
                overlay?.active != true &&
                    list.dispatchRawDelta(horizontalShelfDelta(step, 0f, shift = false, rtl = rtl) * wheelStep) != 0f
            }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                val fade = (if (layout.narrow) 19.dp else 34.dp).toPx().coerceAtMost(size.width / 2)
                if (fade > 0f) {
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    val left = if (rtl) list.canScrollForward else list.canScrollBackward
                    val right = if (rtl) list.canScrollBackward else list.canScrollForward
                    if (left) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), endX = fade),
                        size = Size(fade, size.height), blendMode = BlendMode.DstIn)
                    if (right) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent),
                        startX = size.width - fade, endX = size.width), Offset(size.width - fade, 0f), Size(fade, size.height), blendMode = BlendMode.DstIn)
                }
            }, content = content,
        )
    }
}

@Composable
internal fun Modifier.shelfMouseDrag(list: androidx.compose.foundation.lazy.LazyListState): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val overlay = LocalCardOverlay.current
    return pointerInput(list, rtl, overlay) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed || overlay?.active == true ||
                (!list.canScrollBackward && !list.canScrollForward)
            ) return@awaitEachGesture

            var dragging = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed || !event.buttons.isPrimaryPressed) {
                    if (dragging) change.consume()
                    break
                }
                if (change.isConsumed || overlay?.active == true) break
                val delta = if (dragging) change.position - change.previousPosition else change.position - down.position
                if (!dragging) {
                    if (abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) >= abs(delta.x)) break
                    if (abs(delta.x) <= viewConfiguration.touchSlop) continue
                    dragging = true
                }
                val scroll = if (rtl) delta.x else -delta.x
                list.dispatchRawDelta(scroll)
                change.consume()
            }
        }
    }
}

internal fun horizontalShelfDelta(x: Float, y: Float, shift: Boolean, rtl: Boolean): Float {
    // Shift-wheel represents logical next/previous, not a physical horizontal swipe.
    if (shift) return if (y != 0f) y else x
    if (x == 0f || abs(x) <= abs(y)) return 0f
    return if (rtl) -x else x
}

@Composable
internal fun ViewerShelfTitle(title: String, open: (() -> Unit)?, modifier: Modifier) {
    if (open == null) {
        Text(title, modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        return
    }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val tint = MaterialTheme.colorScheme
    Row(modifier.clip(RoundedCornerShape(8.dp)).pointerHoverIcon(PointerIcon.Hand)
        .hoverable(source).clickable(interactionSource = source, indication = null, role = Role.Button, onClick = open)
        .semantics { heading() }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall,
            color = if (hovered || focused) tint.primary else tint.onSurface)
        ViewerIcon(ViewerGlyph.Forward, if (hovered || focused) tint.primary else tint.onSurfaceVariant)
    }
}
@Composable
private fun ViewerShelfArrow(forward: Boolean, enabled: Boolean, step: () -> Unit) {
    DesignAction(if (forward) "المزيد في الرف" else "العودة في الرف", step,
        tone = ActionTone.Secondary, size = ActionSize.Small, enabled = enabled,
        icon = if (forward) ViewerGlyph.Forward else ViewerGlyph.Back, iconOnly = true)
}
