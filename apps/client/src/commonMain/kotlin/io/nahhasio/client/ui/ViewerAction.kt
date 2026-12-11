package io.nahhasio.client.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

internal enum class ViewerActionStyle { Filled, Tonal, Outlined, Text }

/** Lower-level action for custom labels. Prefer WorkButton for the viewer's icon-and-label actions. */
@Composable
internal fun ViewerAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ViewerActionStyle = ViewerActionStyle.Filled,
    enabled: Boolean = true,
    loading: Boolean = false,
    shape: Shape? = null,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    border: BorderStroke? = null,
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    useThemeShape: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val interactive = enabled && !loading
    val colors = when (style) {
        ViewerActionStyle.Filled -> ButtonDefaults.buttonColors(containerColor, contentColor)
        ViewerActionStyle.Tonal -> ButtonDefaults.filledTonalButtonColors(containerColor, contentColor)
        ViewerActionStyle.Outlined -> ButtonDefaults.outlinedButtonColors(containerColor, contentColor)
        ViewerActionStyle.Text -> ButtonDefaults.textButtonColors(containerColor, contentColor)
    }
    val defaultShape = when (style) {
        ViewerActionStyle.Filled -> ButtonDefaults.shape
        ViewerActionStyle.Tonal -> ButtonDefaults.filledTonalShape
        ViewerActionStyle.Outlined -> ButtonDefaults.outlinedShape
        ViewerActionStyle.Text -> ButtonDefaults.textShape
    }
    val elevation = when (style) {
        ViewerActionStyle.Filled -> ButtonDefaults.buttonElevation()
        ViewerActionStyle.Tonal -> ButtonDefaults.filledTonalButtonElevation()
        else -> null
    }
    Button(
        onClick = onClick,
        modifier = if (loading) modifier.semantics { stateDescription = "جارٍ التنفيذ" } else modifier,
        enabled = interactive,
        shape = if (useThemeShape && Design.current.phantom) Design.current.shape(SurfaceKind.Control) else shape ?: defaultShape,
        colors = colors,
        elevation = elevation,
        border = border ?: if (style == ViewerActionStyle.Outlined) ButtonDefaults.outlinedButtonBorder(interactive) else null,
        contentPadding = contentPadding ?: if (style == ViewerActionStyle.Text) ButtonDefaults.TextButtonContentPadding
            else ButtonDefaults.ContentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}
