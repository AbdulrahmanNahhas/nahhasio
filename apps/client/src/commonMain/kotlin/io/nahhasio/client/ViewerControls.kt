package io.nahhasio.client

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

@Composable
internal fun ViewerMenu(
    expanded: Boolean, dismiss: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded, onDismissRequest = dismiss, modifier = modifier, shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, viewerLine), tonalElevation = 0.dp, content = content,
    )
}

@Composable
internal fun ViewerPill(
    onClick: () -> Unit, modifier: Modifier = Modifier, glass: HazeState? = null, content: @Composable RowScope.() -> Unit,
) {
    val shape = CircleShape
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val keyboardFocus = focused && LocalViewerKeyboardNavigation.current
    Row(
        modifier.viewerButtonMotion(interaction).heightIn(min = if (glass != null) 44.dp else 38.dp).clip(shape)
            .then(if (glass != null) Modifier.viewerGlass(glass, shape)
                .background(Color.White.copy(alpha = if (hovered || focused) .09f else 0f))
                else Modifier.background(if (hovered || focused) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
                    .border(1.dp, viewerLine, shape))
            .then(if (keyboardFocus) Modifier.border(1.dp, MaterialTheme.colorScheme.onSurface, shape) else Modifier)
            .pointerHoverIcon(PointerIcon.Hand)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun Modifier.viewerButtonMotion(source: MutableInteractionSource, enabled: Boolean = true): Modifier {
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val press by source.collectIsPressedAsState()
    val scale = animateFloatAsState(when {
        !enabled -> 1f
        press -> .965f
        hover || focus -> 1.025f
        else -> 1f
    }, tween(120), label = "Control feedback")
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

@Composable
internal fun BrowseToolbarButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    leading: ViewerGlyph? = null, trailing: ViewerGlyph? = null, expanded: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val bg by animateColorAsState(if (hover || focus) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
    OutlinedButton(onClick = onClick, modifier = modifier.height(38.dp).viewerButtonMotion(source).pointerHoverIcon(PointerIcon.Hand),
        interactionSource = source, shape = CircleShape,
        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = bg),
        border = BorderStroke(1.dp, viewerLine),
        contentPadding = PaddingValues(horizontal = 11.dp)) {
        if (leading != null) {
            ViewerIcon(leading, LocalContentColor.current, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, if (trailing != null) Modifier.weight(1f) else Modifier,
            color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            ViewerIcon(trailing, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(16.dp).rotate(if (expanded) 180f else 0f))
        }
    }
}

@Composable
internal fun <T> ViewerChoice(
    name: String, selected: T, options: List<T>, label: (T) -> String, modifier: Modifier = Modifier,
    leading: ViewerGlyph? = null, choose: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val triggerFocus = remember { FocusRequester() }
    val selectedFocus = remember { FocusRequester() }
    val dismiss = {
        open = false
        triggerFocus.requestFocus()
        Unit
    }
    BoxWithConstraints(modifier) {
        BrowseToolbarButton(label(selected), { open = true },
            Modifier.fillMaxWidth().focusRequester(triggerFocus).semantics {
                contentDescription = "$name، ${label(selected)}"
                stateDescription = if (open) "موسّع" else "مطوي"
            }, leading = leading, trailing = ViewerGlyph.Chevron, expanded = open)
        DropdownMenu(expanded = open, onDismissRequest = dismiss,
            modifier = Modifier.widthIn(min = maxWidth, max = maxOf(maxWidth, 218.dp)).heightIn(max = 350.dp),
            offset = DpOffset(0.dp, 6.dp), shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, viewerLine),
            tonalElevation = 0.dp, shadowElevation = 12.dp) {
            if (open) LaunchedEffect(Unit) {
                withFrameNanos { }
                selectedFocus.requestFocus()
            }
            for (option in options) {
                val checked = option == selected
                val shape = RoundedCornerShape(10.dp)
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val hovered by interaction.collectIsHoveredAsState()
                DropdownMenuItem(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp).heightIn(min = 40.dp).clip(shape)
                        .background(when {
                            focused || hovered -> MaterialTheme.colorScheme.surfaceVariant
                            checked -> MaterialTheme.colorScheme.primary.copy(alpha = .13f)
                            else -> Color.Transparent
                        })
                        .pointerHoverIcon(PointerIcon.Hand)
                        .then(if (checked) Modifier.focusRequester(selectedFocus) else Modifier)
                        .semantics { this.selected = checked },
                    interactionSource = interaction,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                    text = { Text(label(option), style = MaterialTheme.typography.bodyMedium) },
                    trailingIcon = if (checked) {
                        { ViewerIcon(ViewerGlyph.Tick, MaterialTheme.colorScheme.primary, Modifier.size(17.dp)) }
                    } else null,
                    onClick = {
                        dismiss()
                        if (!checked) choose(option)
                    },
                )
            }
        }
    }
}
