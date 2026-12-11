package io.nahhasio.client.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composeunstyled.*

internal enum class OverlayKind { Dialog, Alert, Drawer, Sheet, Command }

@Composable
internal fun DesignOverlay(
    visible: Boolean,
    dismiss: () -> Unit,
    title: String,
    kind: OverlayKind = OverlayKind.Dialog,
    content: @Composable ColumnScope.() -> Unit,
) {
    val theme = Design.current
    val motion = theme.motion
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val alignment = when (kind) {
        OverlayKind.Drawer -> Alignment.CenterEnd
        OverlayKind.Sheet -> Alignment.BottomCenter
        OverlayKind.Command -> Alignment.TopCenter
        else -> Alignment.Center
    }
    val enterOffset = tween<androidx.compose.ui.unit.IntOffset>(motion.enter, easing = motion.curve)
    val exitOffset = tween<androidx.compose.ui.unit.IntOffset>(motion.exit, easing = motion.curve)
    val enter = when {
        motion.enter == 0 -> EnterTransition.None
        kind == OverlayKind.Drawer -> slideInHorizontally(enterOffset) { if (rtl) -it else it }
        kind == OverlayKind.Sheet -> slideInVertically(enterOffset) { it }
        theme.phantom -> slideInHorizontally(enterOffset) { if (rtl) it / 2 else -it / 2 } +
            scaleIn(tween(motion.enter, easing = motion.curve), initialScale = .9f)
        else -> slideInVertically(enterOffset) { motion.travel } +
            scaleIn(tween(motion.enter), initialScale = .975f) + fadeIn(tween(motion.enter / 2))
    }
    val exit = when {
        motion.exit == 0 -> ExitTransition.None
        kind == OverlayKind.Drawer -> slideOutHorizontally(exitOffset) { if (rtl) -it else it }
        kind == OverlayKind.Sheet -> slideOutVertically(exitOffset) { it }
        theme.phantom -> slideOutHorizontally(exitOffset) { if (rtl) -it / 2 else it / 2 } +
            shrinkVertically(tween(motion.exit, easing = motion.curve), shrinkTowards = Alignment.CenterVertically)
        else -> slideOutVertically(exitOffset) { motion.travel / 2 } + fadeOut(tween(motion.exit))
    }
    UnstyledDialog(
        visible = visible, onDismissRequest = dismiss,
        overlay = { Scrim(scrimColor = theme.colors.scrim, enter = fadeIn(tween(motion.enter)), exit = fadeOut(tween(motion.exit))) },
    ) {
        Box(
            Modifier.fillMaxSize().systemBarsPadding().imePadding()
                .padding(horizontal = 16.dp, vertical = if (kind == OverlayKind.Command) 30.dp else 16.dp),
            contentAlignment = alignment,
        ) {
            val width = when (kind) {
                OverlayKind.Drawer -> 360.dp
                OverlayKind.Sheet -> 680.dp
                else -> 504.dp
            }
            DialogPanel(
                modifier = Modifier.widthIn(max = width).fillMaxWidth()
                    .then(if (kind == OverlayKind.Drawer) Modifier.fillMaxHeight() else Modifier),
                paneTitle = title, enter = enter, exit = exit,
            ) {
                DesignPanel(kind = SurfaceKind.Overlay) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f).semantics { heading() }, color = theme.colors.ink,
                            style = MaterialTheme.typography.headlineSmall)
                        DesignAction("إغلاق", dismiss, tone = ActionTone.Ghost, iconOnly = true, icon = ViewerGlyph.Close)
                    }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                }
            }
        }
    }
}

internal data class DesignMenuEntry(
    val label: String,
    val icon: ViewerGlyph? = null,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val children: List<DesignMenuEntry> = emptyList(),
)

@Composable
internal fun DesignDropdown(
    label: String,
    options: List<DesignMenuEntry>,
    onSelection: (DesignMenuEntry) -> Unit,
    modifier: Modifier = Modifier,
    contextual: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    var branch by remember { mutableStateOf<List<DesignMenuEntry>>(emptyList()) }
    val trigger = remember { FocusRequester() }
    fun close() {
        open = false
        branch = emptyList()
        trigger.requestFocus()
    }
    Box(modifier) {
        DesignAnchored(
            open, { if (it) open = true else close() },
            anchor = {
                val contextTrigger = if (contextual) Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) open = true
                        }
                    }
                } else Modifier
                DesignAction(label, { open = !open }, contextTrigger.focusRequester(trigger).openWithArrows { open = true },
                    tone = ActionTone.Outline, selected = open, icon = if (contextual) ViewerGlyph.More else ViewerGlyph.Chevron)
            },
        ) {
            val previous = DesignMenuEntry("القائمة السابقة", ViewerGlyph.Back)
            val entries = if (branch.isEmpty()) options else listOf(previous) + branch.last().children
            key(branch) {
                DesignMenuChoices(entries) { index ->
                    val option = entries[index]
                    when {
                        branch.isNotEmpty() && index == 0 -> branch = branch.dropLast(1)
                        option.children.isNotEmpty() -> branch = branch + option
                        else -> {
                            close()
                            onSelection(option)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesignHoverCard(title: String, description: String, label: String) {
    val theme = Design.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var clicked by remember { mutableStateOf(false) }
    val visible = clicked || hovered
    Column {
        DesignAction(label, { clicked = !clicked }, Modifier.hoverable(interaction),
            tone = ActionTone.Outline, icon = ViewerGlyph.Info, selected = clicked)
        AnimatedVisibility(visible, enter = if (theme.motion.enter == 0) EnterTransition.None
            else expandVertically(tween(theme.motion.enter, easing = theme.motion.curve)),
            exit = if (theme.motion.exit == 0) ExitTransition.None else shrinkVertically(tween(theme.motion.exit))) {
            DesignPanel(Modifier.padding(top = 8.dp), highlighted = true) {
                Text(title, color = theme.colors.ink, style = MaterialTheme.typography.titleMedium)
                Text(description, color = theme.colors.muted)
            }
        }
    }
}

@Composable
internal fun DesignAnchored(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    anchor: @Composable () -> Unit,
    minimumWidth: Dp = 176.dp,
    content: @Composable () -> Unit,
) {
    anchor()
    if (open) ViewerDialog(onDismissRequest = { onOpenChange(false) }) {
        Box(Modifier.padding(20.dp)) {
            ViewerDialogFrame(Modifier.widthIn(min = minimumWidth, max = 360.dp).fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) { content() }
            }
        }
    }
}

private val menuArrows = setOf(Key.DirectionUp, Key.DirectionDown)

internal fun Modifier.openWithArrows(open: () -> Unit) = onPreviewKeyEvent {
    if (it.type == KeyEventType.KeyDown && it.key in menuArrows) {
        open()
        true
    } else false
}

@Composable
internal fun DesignMenuChoices(options: List<DesignMenuEntry>, choose: (Int) -> Unit) {
    val focus = remember(options.size) { List(options.size) { FocusRequester() } }
    val enabled = options.indices.filter { options[it].enabled }
    val initial = enabled.firstOrNull { options[it].selected } ?: enabled.firstOrNull()
    LaunchedEffect(initial, focus) {
        if (initial != null) {
            withFrameNanos { }
            focus[initial].requestFocus()
        }
    }
    options.forEachIndexed { index, option ->
        val bring = remember { BringIntoViewRequester() }
        var focused by remember { mutableStateOf(false) }
        LaunchedEffect(focused) { if (focused) bring.bringIntoView() }
        DesignMenuItem(option, Modifier.bringIntoViewRequester(bring).focusRequester(focus[index])
            .onFocusChanged { focused = it.isFocused }.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key !in menuArrows) return@onPreviewKeyEvent false
                val next = if (event.key == Key.DirectionDown) enabled.firstOrNull { it > index }
                    else enabled.lastOrNull { it < index }
                next?.let { focus[it].requestFocus() }
                true
            }) { choose(index) }
    }
}

@Composable
internal fun DesignMenuItem(
    option: DesignMenuEntry, modifier: Modifier = Modifier, trailing: ViewerGlyph? = null,
    iconColor: Color? = null, action: () -> Unit,
) {
    val theme = Design.current
    val p = theme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val active = option.enabled && (focused || hovered)
    val shape = theme.shape(SurfaceKind.Control, 1)
    val ink = when {
        !option.enabled -> p.muted
        active && theme.phantom -> p.onAccent
        option.selected -> if (theme.phantom) p.accent else p.ink
        else -> p.ink
    }
    Row(
        modifier.fillMaxWidth().heightIn(min = 43.dp).clip(shape).background(when {
            active && theme.phantom -> p.accent
            active || option.selected -> p.raised
            else -> Color.Transparent
        }).then(if (option.enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .hoverable(interaction, enabled = option.enabled)
            .clickable(interactionSource = interaction, indication = null, enabled = option.enabled, role = Role.Button, onClick = action)
            .semantics { selected = option.selected }.padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        option.icon?.let { ViewerIcon(it, if (active || !option.enabled) ink else iconColor ?: ink, Modifier.size(17.dp)) }
        Text(option.label, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.bodyMedium)
        val marker = when {
            option.selected -> ViewerGlyph.Tick
            option.children.isNotEmpty() -> ViewerGlyph.Forward
            else -> trailing
        }
        if (marker != null) ViewerIcon(marker, ink, Modifier.size(16.dp))
    }
}
