package io.nahhasio.client.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

internal enum class InputKind { Text, Area, Password, Search }

@Composable
internal fun DesignField(
    value: String, edit: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    kind: InputKind = InputKind.Text, enabled: Boolean = true, error: String? = null,
) {
    var reveal by remember { mutableStateOf(false) }
    val theme = Design.current
    val p = theme.colors
    val glyph = when (kind) {
        InputKind.Search -> ViewerGlyph.Search
        InputKind.Password -> ViewerGlyph.Lock
        else -> null
    }
    ViewerField(
        value, edit, modifier, enabled = enabled, label = label, error = error, singleLine = kind != InputKind.Area,
        minLines = if (kind == InputKind.Area) 3 else 1,
        maxLines = if (kind == InputKind.Area) 6 else 1,
        visualTransformation = if (kind == InputKind.Password && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
        leadingIcon = glyph?.let { { ViewerIcon(it, p.muted) } },
        trailingIcon = when (kind) {
            InputKind.Password -> ({
                DesignAction(if (reveal) "إخفاء كلمة المرور" else "إظهار كلمة المرور", { reveal = !reveal },
                    tone = ActionTone.Ghost, icon = ViewerGlyph.Eye, iconOnly = true, selected = reveal)
            })
            InputKind.Search -> if (value.isEmpty()) null else ({
                DesignAction("مسح البحث", { edit("") }, tone = ActionTone.Ghost, icon = ViewerGlyph.Close, iconOnly = true)
            })
            else -> null
        },
    )
}

@Composable
internal fun DesignNumber(value: Int, change: (Int) -> Unit, label: String, range: IntRange, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), color = Design.current.colors.ink)
        DesignAction("−", { change(value - 1) }, tone = ActionTone.Outline, enabled = value > range.first,
            modifier = Modifier.semantics { contentDescription = "تقليل $label" })
        Text("⁦$value⁩", color = Design.current.colors.ink)
        DesignAction("+", { change(value + 1) }, tone = ActionTone.Outline, enabled = value < range.last,
            modifier = Modifier.semantics { contentDescription = "زيادة $label" })
    }
}

@Composable
internal fun DesignCheck(label: String, checked: Boolean, change: (Boolean) -> Unit, switch: Boolean = false, enabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (switch) Switch(checked, change, Modifier.semantics { contentDescription = label }, enabled = enabled)
        else Checkbox(checked, change, Modifier.semantics { contentDescription = label }, enabled = enabled)
        Text(label, color = if (enabled) Design.current.colors.ink else Design.current.colors.muted)
    }
}

@Composable
internal fun DesignRadioGroup(options: List<String>, selected: String, change: (String) -> Unit) {
    Column(Modifier.selectableGroup()) {
        for (option in options) {
            Row(Modifier.fillMaxWidth().heightIn(min = 45.dp).selectable(option == selected, role = Role.RadioButton) { change(option) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RadioButton(option == selected, onClick = null, modifier = Modifier.padding(horizontal = 8.dp))
                Text(option, color = Design.current.colors.ink)
            }
        }
    }
}

@Composable
internal fun DesignSlider(label: String, value: Float, change: (Float) -> Unit, modifier: Modifier = Modifier) {
    Slider(value, change, modifier.semantics { contentDescription = label })
}

@Composable
internal fun DesignRange(label: String, value: ClosedFloatingPointRange<Float>, change: (ClosedFloatingPointRange<Float>) -> Unit) {
    RangeSlider(value, change, Modifier.semantics { contentDescription = label })
}

@Composable
internal fun DesignGroupedActions(
    choices: List<String>, selection: Set<String>, onChoice: (String) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (choice in choices) DesignAction(choice, { onChoice(choice) }, tone = ActionTone.Secondary,
            selected = choice in selection, size = ActionSize.Small)
    }
}

@Composable
internal fun DesignDisclosure(title: String, expanded: Boolean, onExpandedChange: (Boolean) -> Unit, content: @Composable () -> Unit) {
    val m = Design.current.motion
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DesignAction(title, { onExpandedChange(!expanded) }, tone = ActionTone.Outline,
            selected = expanded, icon = if (expanded) ViewerGlyph.Layers else ViewerGlyph.Chevron)
        AnimatedVisibility(
            expanded,
            enter = if (m.enter == 0) EnterTransition.None else expandVertically(tween(m.enter, easing = m.curve)),
            exit = if (m.exit == 0) ExitTransition.None else shrinkVertically(tween(m.exit, easing = m.curve)),
            content = { Box(Modifier.padding(8.dp)) { content() } },
        )
    }
}

@Composable
internal fun DesignSwatches(colors: List<Color>, selected: Color, change: (Color) -> Unit) {
    val theme = Design.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (color in colors) {
            val name = color.toString().substringBefore(",")
            Box(Modifier.size(42.dp).clip(theme.shape(SurfaceKind.Control)).background(color)
                .border(if (color == selected) 3.dp else 1.dp, if (color == selected) theme.colors.ink else theme.colors.line,
                    theme.shape(SurfaceKind.Control))
                .selectable(color == selected, role = Role.RadioButton) { change(color) }
                .semantics { contentDescription = name })
        }
    }
}
