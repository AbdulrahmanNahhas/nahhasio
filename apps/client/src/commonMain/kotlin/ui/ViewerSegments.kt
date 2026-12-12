package io.nahhasio.client.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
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
    SingleChoiceSegmentedButtonRow {
        for ((index, option) in options.withIndex()) {
            val active = option == selected
            if (iconContent != null) {
                SegmentedButton(
                    selected = active, onClick = { onSelection(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size, CircleShape),
                    modifier = Modifier.width(42.dp).pointerHoverIcon(PointerIcon.Hand)
                        .semantics { contentDescription = label(option) },
                    border = BorderStroke(ViewerSurfaceTokens.borderWidth, viewerLine),
                    contentPadding = PaddingValues(0.dp), icon = {}, label = { iconContent(option) },
                )
            } else {
                SegmentedButton(
                    selected = active, onClick = { onSelection(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    icon = { if (showCheck) SegmentedButtonDefaults.Icon(active) },
                    label = { Text(label(option), maxLines = 1) },
                )
            }
        }
    }
}
