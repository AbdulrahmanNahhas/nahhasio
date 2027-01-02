package io.nahhasio.client.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun <T> ViewerSegments(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelection: (T) -> Unit,
    showCheck: Boolean = true,
    iconContent: (@Composable (T) -> Unit)? = null,
) {
    val palette = Design.current.colors
    val colors = SegmentedButtonDefaults.colors(
        activeContainerColor = palette.raised, activeContentColor = palette.accent, activeBorderColor = palette.line,
        inactiveContainerColor = palette.panel, inactiveContentColor = palette.ink, inactiveBorderColor = palette.line,
    )
    SingleChoiceSegmentedButtonRow {
        for ((index, option) in options.withIndex()) {
            val active = option == selected
            if (iconContent != null) {
                SegmentedButton(
                    selected = active, onClick = { onSelection(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size, CircleShape),
                    modifier = Modifier.width(42.dp).pointerHoverIcon(PointerIcon.Hand)
                        .semantics { contentDescription = label(option) },
                    colors = colors, border = BorderStroke(ViewerSurfaceTokens.borderWidth, palette.line),
                    contentPadding = PaddingValues(0.dp), icon = {}, label = { iconContent(option) },
                )
            } else {
                SegmentedButton(
                    selected = active, onClick = { onSelection(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    colors = colors, border = BorderStroke(ViewerSurfaceTokens.borderWidth, palette.line),
                    icon = { if (showCheck) SegmentedButtonDefaults.Icon(active) },
                    label = { Text(label(option), maxLines = 1) },
                )
            }
        }
    }
}

@Composable
internal fun <T> ViewerTabs(
    options: List<T>, active: T, label: (T) -> String, glyph: ((T) -> ViewerGlyph)? = null,
    compact: Boolean = false, iconOnly: Boolean = false, enabled: Boolean = true, change: (T) -> Unit,
) {
    val design = Design.current
    val tabShape = if (design.phantom) design.shape(SurfaceKind.Control, 1) else CircleShape
    Row(Modifier.then(if (compact) Modifier.fillMaxWidth() else Modifier).selectableGroup()
        .then(if (design.phantom) Modifier else Modifier.background(design.colors.panel, CircleShape).padding(4.dp)),
        horizontalArrangement = Arrangement.spacedBy(if (design.phantom) 5.dp else 3.dp)) {
        for (option in options) {
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            val hasFocus by source.collectIsFocusedAsState()
            val focused = hasFocus && LocalViewerKeyboardNavigation.current
            val selected = option == active
            val colors = MaterialTheme.colorScheme
            val color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
            val tint by animateColorAsState(when {
                selected -> colors.primaryContainer
                enabled && (hovered || focused) -> MaterialTheme.colorScheme.onSurface.copy(alpha = .09f)
                design.phantom -> colors.surface
                else -> Color.Transparent
            })
            Row(Modifier.then(if (compact) Modifier.weight(1f) else Modifier).height(36.dp)
                .then(if (iconOnly) Modifier.width(40.dp) else Modifier)
                .viewerButtonMotion(source, enabled).clip(tabShape).background(tint)
                .then(if (focused) Modifier.border(1.dp, color, tabShape) else Modifier)
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand).hoverable(source) else Modifier)
                .selectable(selected, enabled = enabled, interactionSource = source, indication = null, role = Role.Tab) { change(option) }
                .semantics { if (iconOnly) contentDescription = label(option) }
                .padding(horizontal = if (compact || iconOnly) 2.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                if (!compact || iconOnly) glyph?.let { ViewerIcon(it(option), color, Modifier.size(15.dp)) }
                if (!iconOnly) Text(label(option), color = color, maxLines = 1, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
