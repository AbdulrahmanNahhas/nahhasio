package io.nahhasio.client.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    if (style == ViewerFieldStyle.Editor) {
        var focused by remember { mutableStateOf(false) }
        val textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = if (enabled) p.ink else p.muted,
            textDirection = if (direction == TextDirection.Unspecified) TextDirection.Content else direction,
        )
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            label?.let { ViewerFieldLabel(it) }
            BasicTextField(
                value, onValueChange,
                Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                    .semantics { label?.let { contentDescription = it } },
                enabled = enabled, singleLine = singleLine, minLines = minLines, maxLines = maxLines,
                textStyle = textStyle, cursorBrush = SolidColor(p.accent), visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
                decorationBox = { input ->
                    Row(Modifier.fillMaxWidth().heightIn(min = ViewerSurfaceTokens.touchTarget)
                        .viewerInputSurface(focused, design.shape(SurfaceKind.Control), enabled, error != null)
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        leadingIcon?.invoke()
                        Box(Modifier.weight(1f)) {
                            if (value.isEmpty() && placeholder != null) Text(placeholder, style = textStyle, color = p.muted)
                            input()
                        }
                        trailingIcon?.invoke()
                    }
                },
            )
            error?.let { Text(it, color = p.error, style = MaterialTheme.typography.labelMedium) }
        }
        return
    }
    val shape = if (design.phantom) design.shape(SurfaceKind.Control) else when (style) {
        ViewerFieldStyle.Standard -> design.shape(SurfaceKind.Control)
        ViewerFieldStyle.Editor -> design.shape(SurfaceKind.Control)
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

@Composable
internal fun ViewerFieldLabel(label: String) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = Design.current.colors.muted)
}
