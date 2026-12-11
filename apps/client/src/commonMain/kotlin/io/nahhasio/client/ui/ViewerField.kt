package io.nahhasio.client.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp

internal enum class ViewerFieldStyle { Standard, Editor, SignIn, Comment }

@Composable
internal fun ViewerField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    style: ViewerFieldStyle = ViewerFieldStyle.Standard,
    direction: TextDirection = TextDirection.Unspecified,
    error: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val design = Design.current
    val p = design.colors
    val shape = if (design.phantom) design.shape(SurfaceKind.Control) else when (style) {
        ViewerFieldStyle.Standard -> design.shape(SurfaceKind.Control)
        ViewerFieldStyle.Editor -> RoundedCornerShape(15.dp)
        ViewerFieldStyle.SignIn -> ViewerSurfaceTokens.card
        ViewerFieldStyle.Comment -> RoundedCornerShape(22.dp)
    }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = p.accent,
        focusedLabelColor = p.ink,
        unfocusedBorderColor = p.line,
        unfocusedLabelColor = p.muted,
        cursorColor = p.accent,
        focusedContainerColor = p.raised,
        unfocusedContainerColor = p.canvas,
        disabledContainerColor = p.panel,
    )
    OutlinedTextField(
        value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled,
        label = label?.let { { Text(it) } }, placeholder = placeholder?.let { { Text(it) } },
        isError = error != null, supportingText = error?.let { { Text(it) } },
        leadingIcon = leadingIcon, trailingIcon = trailingIcon, visualTransformation = visualTransformation,
        singleLine = singleLine, minLines = minLines, maxLines = maxLines,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        shape = shape,
        colors = colors,
        textStyle = MaterialTheme.typography.bodyLarge.let {
            if (direction == TextDirection.Unspecified) it else it.copy(textDirection = direction)
        },
    )
}
