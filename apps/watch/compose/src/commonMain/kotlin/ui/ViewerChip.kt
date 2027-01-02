package io.nahhasio.client.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

internal enum class ViewerChipStyle { Standard, Editor, Calendar }

@Composable
internal fun ViewerChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: ViewerChipStyle = ViewerChipStyle.Standard,
    shape: Shape = CircleShape,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = MaterialTheme.colorScheme
    val input = remember { MutableInteractionSource() }
    val focused by input.collectIsFocusedAsState()
    val colors = when (style) {
        ViewerChipStyle.Standard -> FilterChipDefaults.filterChipColors()
        ViewerChipStyle.Editor -> FilterChipDefaults.filterChipColors(
            selectedContainerColor = palette.onSurface.copy(alpha = .14f),
            selectedLabelColor = palette.onSurface,
        )
        ViewerChipStyle.Calendar -> FilterChipDefaults.filterChipColors(
            containerColor = palette.surfaceVariant.copy(alpha = .52f),
            selectedContainerColor = palette.primaryContainer, selectedLabelColor = palette.onPrimaryContainer,
        )
    }
    FilterChip(
        selected = selected, onClick = onClick, label = label, modifier = modifier,
        enabled = enabled, shape = if (Design.current.phantom) Design.current.buttonShape() else shape,
        colors = colors, leadingIcon = leadingIcon, interactionSource = input,
        border = when {
            focused && LocalViewerKeyboardNavigation.current -> BorderStroke(2.dp, palette.primary)
            style == ViewerChipStyle.Calendar -> null
            else -> FilterChipDefaults.filterChipBorder(enabled, selected)
        },
    )
}
