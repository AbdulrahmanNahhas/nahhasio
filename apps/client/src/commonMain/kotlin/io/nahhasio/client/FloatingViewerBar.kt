package io.nahhasio.client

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import kotlin.math.abs
import kotlin.math.roundToInt

private val floatingBarHeight = 54.dp
private val floatingBarInset = 12.dp
internal val floatingBarClearance = floatingBarHeight + floatingBarInset + 8.dp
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
) {
    val homeSlot = 0
    val browseSlot = 1
    val searchSlot = 2
    val accountSlot = 3
    val slotCount = 4
    val selectedSlot = if (accountOpen) accountSlot else when (selected) {
        ViewerDestination.Home -> homeSlot
        ViewerDestination.Browse -> browseSlot
        ViewerDestination.Search -> searchSlot
        else -> -1
    }
    val enabledDestinations = remember { listOf(homeSlot, browseSlot, searchSlot) }
    val onHome by rememberUpdatedState(home)
    val onBrowse by rememberUpdatedState(browse)
    val onSearch by rememberUpdatedState(search)
    val currentSelected by rememberUpdatedState(selectedSlot)
    val currentAccountOpen by rememberUpdatedState(accountOpen)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    val center = dragPosition?.coerceIn(homeSlot.toFloat(), searchSlot.toFloat()) ?: selectedSlot.coerceAtLeast(0).toFloat()
    val position = animateFloatAsState(center,
        if (dragPosition != null) snap() else spring(dampingRatio = .72f, stiffness = 520f),
        label = "Navigation indicator center")
    val stretch = animateFloatAsState(
        dragPosition?.let { 1.06f + (abs(it - center) * .10f).coerceAtMost(.12f) } ?: 1f,
        spring(dampingRatio = .62f, stiffness = 450f), label = "Navigation indicator stretch")
    val opacity = animateFloatAsState(if (selectedSlot >= 0 || dragPosition != null) 1f else 0f,
        label = "Navigation indicator opacity")
    val glassStyle = remember {
        GlassStyle.regular.then {
            shape(CircleShape)
            tint(Color(0x88111118))
            fallbackColor(Color(0xEF1C1C24))
            optics { copy(refractionStrength = .55f) }
            specularIntensity(.24f)
            rimHighlight(.26f, 1.dp, .45f)
        }
    }
    BoxWithConstraints(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = floatingBarInset)
            .widthIn(max = 350.dp).fillMaxWidth().height(floatingBarHeight)
            .shadow(12.dp, CircleShape)
            .clip(CircleShape)
            .then(if (haze != null) Modifier.hazeGlass(HazeInput.Sources(haze), glassStyle)
                else Modifier.background(Color(0xEF1C1C24)))
            .border(1.dp, Color.White.copy(alpha = .21f), CircleShape)
            .padding(4.dp),
    ) {
        val width = maxWidth / slotCount
        val inset = 2.dp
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
                .width((width - inset * 2).coerceAtLeast(0.dp)).fillMaxHeight().graphicsLayer {
                    alpha = opacity.value
                    scaleX = stretch.value
                    scaleY = 1f - (stretch.value - 1f) * .40f
                }
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Color(0x41FFFFFF), Color(0x1FFFFFFF))))
                .border(1.dp, Color.White.copy(alpha = .29f), CircleShape))
            val shownSlot = dragPosition?.let { nearestNavDestination(it, enabledDestinations) } ?: selectedSlot
            Row(Modifier.fillMaxSize()) {
                BarDestination(ViewerDestination.Home.label, ViewerGlyph.Home, selectedSlot == homeSlot, home, Modifier.weight(1f),
                    showFocus = keyboardNavigation, highlighted = shownSlot == homeSlot)
                BarDestination(ViewerDestination.Browse.label, ViewerGlyph.Browse, selectedSlot == browseSlot, browse, Modifier.weight(1f),
                    showFocus = keyboardNavigation, highlighted = shownSlot == browseSlot)
                BarDestination(ViewerDestination.Search.label, ViewerGlyph.Search, selectedSlot == searchSlot, search, Modifier.weight(1f),
                    showFocus = keyboardNavigation, highlighted = shownSlot == searchSlot)
                Box(Modifier.weight(1f)) {
                    BarDestination("الحساب", ViewerGlyph.Account, accountOpen, toggleAccount, Modifier.fillMaxWidth(),
                        showFocus = keyboardNavigation)
                    ViewerAccountMenu(accountOpen, viewer, dismissAccount, openPage, logout)
                }
            }
        }
    }
}

@Composable
private fun BarDestination(
    label: String, glyph: ViewerGlyph, active: Boolean, action: (() -> Unit)?, modifier: Modifier,
    showFocus: Boolean, highlighted: Boolean = active,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) .88f else 1f, spring(dampingRatio = .70f), label = "Navigation press")
    val color = when {
        highlighted -> Color(0xFFF9F7FF)
        action == null -> Color(0xFF82808C)
        else -> Color(0xFFD8D5E4)
    }
    Box(modifier.fillMaxHeight().clip(CircleShape)
        .then(if (focused && showFocus) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
        .then(if (action != null) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .clickable(interactionSource = interaction, indication = null, enabled = action != null,
            role = Role.Tab) { action?.invoke() }
        .semantics { selected = active; contentDescription = label },
        contentAlignment = Alignment.Center) {
        ViewerIcon(glyph, color, Modifier.size(24.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value })
    }
}
