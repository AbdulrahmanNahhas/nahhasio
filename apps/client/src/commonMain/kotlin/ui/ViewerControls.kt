package io.nahhasio.client.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.composeunstyled.UnstyledButton
import dev.chrisbanes.haze.HazeState

@Composable
internal fun ViewerDialog(
    onDismissRequest: () -> Unit,
    usePlatformDefaultWidth: Boolean = false,
    content: @Composable () -> Unit,
) {
    var keyboard by remember { mutableStateOf(false) }
    Dialog(onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = usePlatformDefaultWidth)) {
        CompositionLocalProvider(LocalViewerKeyboardNavigation provides keyboard) {
            Box(Modifier.trackViewerInput { keyboard = it }, propagateMinConstraints = true) { content() }
        }
    }
}

@Composable
internal fun ViewerPanelDialog(
    dismiss: () -> Unit, modifier: Modifier, radius: Dp = ViewerSurfaceTokens.panelRadius,
    content: @Composable ColumnScope.() -> Unit,
) {
    ViewerDialog(onDismissRequest = dismiss) {
        ViewerDialogFrame(modifier) {
            Column(Modifier.padding(ViewerSurfaceTokens.panelPadding),
                verticalArrangement = Arrangement.spacedBy(ViewerSurfaceTokens.controlGap),
                content = content)
        }
    }
}

@Composable
internal fun ViewerDialogFrame(
    modifier: Modifier = Modifier, fullScreen: Boolean = false, content: @Composable () -> Unit,
) {
    val design = Design.current
    val p = design.colors
    if (fullScreen) {
        Surface(modifier, color = p.panel, contentColor = p.ink, content = content)
        return
    }
    val shape = design.shape(SurfaceKind.Overlay)
    Box(modifier, propagateMinConstraints = true) {
        if (design.phantom) {
            Box(Modifier.matchParentSize().offset((-5).dp, 5.dp).background(p.accent, design.shape(SurfaceKind.Overlay, 1)))
        }
        Surface(shape = shape, color = p.panel, contentColor = p.ink,
            border = BorderStroke(1.dp, if (design.phantom) p.accent.copy(alpha = .46f) else p.line),
            content = content)
    }
}

@Composable
internal fun ViewerPill(
    onClick: () -> Unit, modifier: Modifier = Modifier, glass: HazeState? = null, content: @Composable RowScope.() -> Unit,
) {
    val shape = Design.current.buttonShape()
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val keyboardFocus = focused && LocalViewerKeyboardNavigation.current
    UnstyledButton(
        onClick = onClick,
        interactionSource = interaction,
        contentAlignment = Alignment.CenterStart,
        modifier = modifier.viewerButtonMotion(interaction)
            .heightIn(min = if (glass != null) ViewerSurfaceTokens.touchTarget else ViewerSurfaceTokens.pillHeight)
            .clip(shape)
            .then(if (glass != null) Modifier.designGlass(glass)
                .background(Color.White.copy(alpha = if (hovered || focused) .09f else 0f))
                else Modifier.background(if (hovered || focused) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
                    .border(1.dp, viewerLine, shape))
            .then(if (keyboardFocus) Modifier.border(1.dp, MaterialTheme.colorScheme.onSurface, shape) else Modifier)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand, overrideDescendants = true),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
internal fun Modifier.viewerButtonMotion(source: MutableInteractionSource, enabled: Boolean = true): Modifier {
    val motion = Design.current.motion
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val press by source.collectIsPressedAsState()
    val scale = animateFloatAsState(when {
        !enabled -> 1f
        press -> motion.pressScale
        hover || focus -> motion.hoverScale
        else -> 1f
    }, tween(motion.feedback, easing = motion.curve), label = "Control feedback")
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

@Composable
internal fun BrowseToolbarButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    leading: ViewerGlyph? = null, trailing: ViewerGlyph? = null, expanded: Boolean = false, enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val hasFocus by source.collectIsFocusedAsState()
    val focus = hasFocus && LocalViewerKeyboardNavigation.current
    val design = Design.current
    val p = design.colors
    val bg by animateColorAsState(if (enabled && (hover || focus || expanded)) p.raised else p.panel)
    val shape = design.buttonShape(if (trailing != null) 0 else 1)
    Row(modifier.heightIn(min = ViewerSurfaceTokens.touchTarget).clip(shape).background(bg)
        .then(if (focus || expanded) Modifier.border(1.dp, p.accent.copy(alpha = .7f), shape) else Modifier)
        .then(if (enabled) Modifier.hoverable(source).pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            ViewerIcon(leading, LocalContentColor.current, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, if (trailing != null) Modifier.weight(1f) else Modifier,
            color = if (enabled) p.ink else p.muted, style = MaterialTheme.typography.labelLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            ViewerIcon(trailing, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(16.dp).rotate(if (expanded) 180f else 0f))
        }
    }
}

@Composable
internal fun <T> ViewerChoice(
    name: String, selected: T, options: List<T>, label: (T) -> String, modifier: Modifier = Modifier,
    leading: ViewerGlyph? = null, selectedLabel: String? = null, enabled: Boolean = true, choose: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val trigger = remember { FocusRequester() }
    fun close() {
        open = false
        trigger.requestFocus()
    }
    BoxWithConstraints(modifier) {
        DesignAnchored(open, { if (it) open = true else close() }, minimumWidth = maxWidth.coerceAtMost(270.dp), anchor = {
            BrowseToolbarButton(selectedLabel ?: label(selected), { open = true },
                Modifier.fillMaxWidth().focusRequester(trigger).openWithArrows { if (enabled) open = true }.semantics {
                    contentDescription = "$name، ${selectedLabel ?: label(selected)}"
                    stateDescription = if (open) "موسّع" else "مطوي"
                }, leading = leading, trailing = ViewerGlyph.Chevron, expanded = open, enabled = enabled)
        }) {
            DesignMenuChoices(options.map { DesignMenuEntry(label(it), selected = selectedLabel == null && it == selected) }) { index ->
                close()
                val option = options[index]
                if (selectedLabel != null || option != selected) choose(option)
            }
        }
    }
}

@Composable
internal fun <T> ViewerLabeledChoice(
    name: String, selected: T, options: List<T>, label: (T) -> String, modifier: Modifier = Modifier,
    enabled: Boolean = true, choose: (T) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ViewerFieldLabel(name)
        ViewerChoice(name, selected, options, label, Modifier.fillMaxWidth(), enabled = enabled, choose = choose)
    }
}

internal fun Modifier.trackViewerInput(onKeyboard: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press || (event.type == PointerEventType.Move &&
                    event.changes.any { it.type == PointerType.Mouse })) onKeyboard(false)
        }
    }
}.onPreviewKeyEvent {
    if (it.type == KeyEventType.KeyDown && when (it.key) {
            Key.Tab, Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.Menu, Key.F10 -> true
            else -> false
        }) onKeyboard(true)
    false
}
