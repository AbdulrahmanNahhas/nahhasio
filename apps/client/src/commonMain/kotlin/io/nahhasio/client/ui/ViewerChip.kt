package io.nahhasio.client.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

internal enum class ViewerChipStyle { Standard, Editor, Calendar }

@Composable
internal fun ViewerChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: ViewerChipStyle = ViewerChipStyle.Standard,
    shape: Shape = if (style == ViewerChipStyle.Calendar) CircleShape else FilterChipDefaults.shape,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = MaterialTheme.colorScheme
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
        enabled = enabled, shape = if (Design.current.phantom) Design.current.shape(SurfaceKind.Control) else shape,
        colors = colors, leadingIcon = leadingIcon,
        border = if (style == ViewerChipStyle.Calendar) null else FilterChipDefaults.filterChipBorder(enabled, selected),
    )
}
