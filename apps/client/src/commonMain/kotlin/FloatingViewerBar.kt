package io.nahhasio.client

import io.nahhasio.client.ui.Design

import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.viewerGlass
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs
import kotlin.math.roundToInt

internal val viewerDockHeight = 54.dp
private val floatingInset = 12.dp
internal val floatingBarClearance = viewerDockHeight + floatingInset + 8.dp
internal val LocalFloatingBarClearance = compositionLocalOf { 0.dp }

internal fun logicalNavPosition(x: Float, width: Float, count: Int, rtl: Boolean): Float {
    if (width <= 0f || count <= 0) return 0f
    val visual = x / width * count - .5f
    return if (rtl) count - 1 - visual else visual
}

internal fun nearestNavDestination(position: Float, enabled: List<Int>): Int? =
    enabled.minByOrNull { abs(position - it) }

@Composable
internal fun FloatingViewerBar(
    selected: ViewerDestination?, home: () -> Unit, browse: () -> Unit, search: () -> Unit,
    openPage: (ViewerDestination) -> Unit,
    viewer: String, accountOpen: Boolean, toggleAccount: () -> Unit, dismissAccount: () -> Unit, logout: () -> Unit,
    haze: HazeState? = null,
    keyboardNavigation: Boolean = false,
    queuedDownloads: Int = 0,
    isAdmin: Boolean = false, switchAccount: (() -> Unit)? = null,
) {
    val homeSlot = 0
    val browseSlot = 1
    val searchSlot = 2
    val librarySlot = 3
    val downloadsSlot = 4
    val accountSlot = 5
    val slotCount = 6
    val selectedSlot = if (accountOpen) accountSlot else when (selected) {
        ViewerDestination.Home -> homeSlot
        ViewerDestination.Browse -> browseSlot
        ViewerDestination.Search -> searchSlot
        ViewerDestination.Library, ViewerDestination.DeviceSaved,
        ViewerDestination.History, ViewerDestination.Collections -> librarySlot
        ViewerDestination.Downloads, ViewerDestination.DeviceDownloads, ViewerDestination.ServerDownloads -> downloadsSlot
        ViewerDestination.Profile, ViewerDestination.Settings, ViewerDestination.Watch,
        ViewerDestination.Calendar, ViewerDestination.Episodes, ViewerDestination.Trailers -> accountSlot
        else -> -1
    }
    val enabledDestinations = remember { listOf(homeSlot, browseSlot, searchSlot) }
    val onHome by rememberUpdatedState(home)
    val onBrowse by rememberUpdatedState(browse)
    val onSearch by rememberUpdatedState(search)
    val currentSelected by rememberUpdatedState(selectedSlot)
    val currentAccountOpen by rememberUpdatedState(accountOpen)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val design = Design.current
    val p = design.colors
    val indicatorShape = design.buttonShape()
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    val center = dragPosition?.coerceIn(homeSlot.toFloat(), searchSlot.toFloat()) ?: selectedSlot.coerceAtLeast(0).toFloat()
    val position = animateFloatAsState(center,
        when {
            dragPosition != null || design.motion.selection == 0 -> snap()
            design.phantom -> androidx.compose.animation.core.tween(design.motion.selection, easing = design.motion.curve)
            else -> spring(dampingRatio = .72f, stiffness = 520f)
        },
        label = "Navigation indicator center")
    val stretch = animateFloatAsState(
        dragPosition?.let { 1.06f + (abs(it - center) * .10f).coerceAtMost(.12f) } ?: 1f,
        spring(dampingRatio = .62f, stiffness = 450f), label = "Navigation indicator stretch")
    val opacity = animateFloatAsState(if (selectedSlot >= 0 || dragPosition != null) 1f else 0f,
        label = "Navigation indicator opacity")
    val bar = if (design.phantom) Modifier.fillMaxWidth().height(viewerDockHeight).background(p.panel).padding(4.dp)
    else Modifier.padding(start = 16.dp, end = 16.dp, bottom = floatingInset)
        .widthIn(max = 350.dp).fillMaxWidth().height(viewerDockHeight).viewerGlass(haze, CircleShape).padding(4.dp)
    BoxWithConstraints(bar) {
        val width = maxWidth / slotCount
        val indicatorWidth = if (design.phantom) (width - 10.dp).coerceIn(0.dp, 52.dp) else (width - 4.dp).coerceAtLeast(0.dp)
        val inset = (width - indicatorWidth) / 2
        Box(Modifier.fillMaxSize().pointerInput(rtl) {
            var tracking = false
            detectHorizontalDragGestures(
                onDragStart = { point ->
                    val start = logicalNavPosition(point.x, size.width.toFloat(), slotCount, rtl)
                    tracking = !currentAccountOpen && start.roundToInt() in enabledDestinations
                    if (tracking) dragPosition = start
                },
                onHorizontalDrag = { change, _ ->
                    if (tracking) dragPosition = logicalNavPosition(change.position.x, size.width.toFloat(), slotCount, rtl)
                },
                onDragCancel = { tracking = false; dragPosition = null },
                onDragEnd = {
                    val destination = dragPosition?.let { nearestNavDestination(it, enabledDestinations) }
                    dragPosition = null
                    tracking = false
                    if (destination != currentSelected) when (destination) {
                        homeSlot -> onHome()
                        browseSlot -> onBrowse()
                        searchSlot -> onSearch()
                        else -> Unit
                    }
                },
            )
        }) {
            Box(Modifier.offset { IntOffset((width * position.value + inset).roundToPx(), 0) }
                .width(indicatorWidth).fillMaxHeight().padding(vertical = if (design.phantom) 3.dp else 0.dp).graphicsLayer {
                    alpha = opacity.value
                    scaleX = stretch.value
                    scaleY = 1f - (stretch.value - 1f) * .40f
                }
                .clip(indicatorShape)
                .then(if (design.phantom) Modifier.background(p.accent) else Modifier.background(
                    Brush.verticalGradient(listOf(Color(0x41FFFFFF), Color(0x1FFFFFFF))),
                ).border(1.dp, Color.White.copy(alpha = .29f), indicatorShape)))
            val shownSlot = dragPosition?.let { nearestNavDestination(it, enabledDestinations) } ?: selectedSlot
            Row(Modifier.fillMaxSize()) {
                BarDestination("الرئيسية", ViewerGlyph.Home, selectedSlot == homeSlot, home, Modifier.weight(1f),
                    showFocus = keyboardNavigation, highlighted = shownSlot == homeSlot)
                BarDestination("تصفّح", ViewerGlyph.Browse, selectedSlot == browseSlot, browse, Modifier.weight(1f),
                    showFocus = keyboardNavigation, highlighted = shownSlot == browseSlot)
                BarDestination("بحث", ViewerGlyph.Search, selectedSlot == searchSlot, search, Modifier.weight(1f),
                    showFocus = keyboardNavigation, highlighted = shownSlot == searchSlot)
                BarDestination(ViewerDestination.Library.label, ViewerGlyph.Layers, selectedSlot == librarySlot,
                    { openPage(ViewerDestination.Library) }, Modifier.weight(1f), showFocus = keyboardNavigation)
                BarDestination(ViewerDestination.Downloads.label, ViewerGlyph.Download, selectedSlot == downloadsSlot,
                    { openPage(ViewerDestination.Downloads) }, Modifier.weight(1f), showFocus = keyboardNavigation, badge = queuedDownloads)
                Box(Modifier.weight(1f)) {
                    BarDestination("الحساب", ViewerGlyph.Account, selectedSlot == accountSlot, toggleAccount, Modifier.fillMaxWidth(),
                        showFocus = keyboardNavigation)
                    ViewerAccountMenu(accountOpen, viewer, dismissAccount, openPage, logout, compact = true,
                        isAdmin = isAdmin, switchAccount = switchAccount)
                }
            }
        }
    }
}

@Composable
private fun BarDestination(
    label: String, glyph: ViewerGlyph, active: Boolean, action: (() -> Unit)?, modifier: Modifier,
    showFocus: Boolean, highlighted: Boolean = active, badge: Int = 0,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val design = Design.current
    val scale = animateFloatAsState(if (pressed) design.motion.pressScale else 1f,
        if (design.motion.feedback == 0) snap() else spring(dampingRatio = .70f), label = "Navigation press")
    val p = design.colors
    val color = when {
        !design.phantom -> if (highlighted) Color(0xFFF9F7FF) else Color(0xFFD8D5E4)
        highlighted -> p.onAccent
        else -> p.muted
    }
    val shape = design.buttonShape()
    Box(modifier.fillMaxHeight().padding(horizontal = 2.dp).clip(shape)
        .then(if (focused && showFocus) Modifier.border(1.dp, if (design.phantom) p.ink else Color.White, shape) else Modifier)
        .then(if (action != null) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .clickable(interactionSource = interaction, indication = null, enabled = action != null,
            role = Role.Tab) { action?.invoke() }
        .semantics { selected = active; contentDescription = navDestinationDescription(label, badge) },
        contentAlignment = Alignment.Center) {
        val avatar = LocalNavigationAvatar.current
        if (glyph == ViewerGlyph.Account && avatar != null) avatar(Modifier.size(30.dp))
        else ViewerIcon(glyph, color, Modifier.size(24.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value })
        if (badge > 0) NavigationCountBadge(badge, Modifier.align(Alignment.Center).offset(x = (-12).dp, y = (-12).dp))
    }
}
