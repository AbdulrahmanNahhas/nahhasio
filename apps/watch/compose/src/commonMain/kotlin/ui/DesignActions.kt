package io.nahhasio.client.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composeunstyled.UnstyledButton

internal enum class ActionTone { Primary, Secondary, Outline, Ghost, Danger }
internal enum class ActionSize(val height: Int, val inset: Int) { Small(36, 12), Medium(44, 16), Large(52, 22), Calendar(38, 0) }

@Composable
internal fun DesignAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: ActionTone = ActionTone.Primary,
    size: ActionSize = ActionSize.Medium,
    enabled: Boolean = true,
    selected: Boolean? = null,
    loading: Boolean = false,
    icon: ViewerGlyph? = null,
    iconOnly: Boolean = false,
    startAligned: Boolean = false,
    overArtwork: Boolean = false,
) {
    val theme = Design.current
    val p = theme.colors
    val motion = theme.motion
    val source = remember { MutableInteractionSource() }
    val isEnabled = enabled && !loading
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val hasFocus by source.collectIsFocusedAsState()
    val focused = hasFocus && LocalViewerKeyboardNavigation.current
    val highlight = selected == true || (theme.phantom && (hovered || focused) && isEnabled)
    val artworkIcon = overArtwork && iconOnly && tone == ActionTone.Outline
    val artworkFeedback = artworkIcon && isEnabled && (hovered || focused)
    val quietSelection = artworkIcon && selected == true && !artworkFeedback
    val fill by animateColorAsState(
        when {
            artworkIcon && !isEnabled -> p.panel.copy(alpha = .52f)
            !isEnabled -> p.raised
            quietSelection -> p.panel.copy(alpha = .74f)
            highlight || tone == ActionTone.Primary -> p.accent
            tone == ActionTone.Danger -> p.error
            artworkFeedback -> p.ink
            artworkIcon -> p.panel.copy(alpha = .74f)
            overArtwork && tone == ActionTone.Outline -> p.panel.copy(alpha = if (hovered || focused) .95f else .82f)
            tone == ActionTone.Secondary || hovered -> p.raised
            else -> Color.Transparent
        }, tween(motion.feedback, easing = motion.curve),
    )
    val ink = when {
        !isEnabled -> p.muted
        quietSelection -> p.accent
        highlight || tone == ActionTone.Primary -> p.onAccent
        tone == ActionTone.Danger -> if (p.error.luminance() > .179f) Color.Black else Color.White
        artworkFeedback -> p.canvas
        else -> p.ink
    }
    val scale by animateFloatAsState(when {
        !isEnabled -> 1f
        pressed -> motion.pressScale
        hovered -> motion.hoverScale
        else -> 1f
    }, tween(motion.feedback, easing = motion.curve))
    val tilt by animateFloatAsState(
        if (isEnabled && hovered && !pressed) motion.rotation * -.55f else 0f,
        tween(motion.feedback, easing = motion.curve),
    )
    val shape = theme.buttonShape(if (tone == ActionTone.Secondary || (overArtwork && tone == ActionTone.Outline)) 1 else 0)
    Box(
        modifier
            .heightIn(min = size.height.dp)
            .then(if (iconOnly) Modifier.width(size.height.dp) else Modifier)
            .graphicsLayer { scaleX = scale; scaleY = scale; rotationZ = tilt },
        propagateMinConstraints = true,
    ) {
        if (theme.phantom && isEnabled && (highlight || (tone == ActionTone.Primary && !overArtwork))) {
            Box(Modifier.matchParentSize().offset(x = (-3).dp, y = 4.dp).background(Color(0xFFFFF8F3), shape))
        }
        UnstyledButton(
            onClick = onClick, enabled = isEnabled, interactionSource = source,
            contentAlignment = if (startAligned) Alignment.CenterStart else Alignment.Center,
            modifier = Modifier.matchActionWidth(iconOnly).heightIn(min = size.height.dp)
                .clip(shape).background(fill)
                .then(if (focused || tone == ActionTone.Outline) Modifier.border(
                    if (focused) 2.dp else 1.dp,
                    when {
                        artworkIcon && focused -> p.accent
                        focused -> p.ink
                        quietSelection && isEnabled -> p.accent.copy(alpha = .55f)
                        artworkIcon -> p.ink.copy(alpha = .32f)
                        else -> p.line
                    }, shape,
                ) else Modifier)
                .then(if (isEnabled) Modifier.hoverable(source).pointerHoverIcon(PointerIcon.Hand, true) else Modifier)
                .semantics {
                    if (iconOnly) contentDescription = label
                    selected?.let { this.selected = it }
                    if (loading) stateDescription = "جارٍ التنفيذ"
                },
            contentPadding = PaddingValues(horizontal = if (iconOnly) 0.dp else size.inset.dp, vertical = 5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (loading) DesignSpinner(Modifier.size(16.dp), ink)
                else if (icon != null) ViewerIcon(icon, ink, Modifier.size(18.dp))
                if (!iconOnly) Text(label, color = ink, style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun Modifier.matchActionWidth(iconOnly: Boolean) = if (iconOnly) fillMaxWidth() else this

@Composable
internal fun DesignPanel(
    modifier: Modifier = Modifier,
    kind: SurfaceKind = SurfaceKind.Card,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val theme = Design.current
    val shape = theme.shape(kind)
    val p = theme.colors
    Box(modifier) {
        if (theme.phantom && (highlighted || kind == SurfaceKind.Overlay)) {
            Box(Modifier.matchParentSize().offset((-5).dp, 6.dp).background(p.accent, theme.shape(kind, 1)))
        }
        Column(
            Modifier.fillMaxWidth().clip(shape).background(if (highlighted) p.raised else p.panel)
                .border(1.dp, if (theme.phantom && highlighted) p.accent else p.line, shape)
                .padding(if (theme.phantom || kind == SurfaceKind.Overlay) 22.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun DesignBadge(text: String, emphasized: Boolean = false, modifier: Modifier = Modifier) {
    val theme = Design.current
    val colors = theme.colors
    Text(text, modifier.background(
        if (emphasized) colors.accent else colors.raised, theme.buttonShape(1),
    ).padding(horizontal = 10.dp, vertical = 4.dp),
        color = if (emphasized) colors.onAccent else colors.ink, style = MaterialTheme.typography.labelMedium)
}

@Composable
internal fun DesignSpinner(modifier: Modifier = Modifier.size(22.dp), color: Color = Design.current.colors.accent) {
    if (Design.current.settings.reducedMotion) {
        Box(modifier.border(2.dp, color, androidx.compose.foundation.shape.CircleShape)
            .semantics { stateDescription = "جارٍ التحميل" })
    } else CircularProgressIndicator(modifier, color = color, strokeWidth = 2.dp)
}

@Composable
internal fun CardCornerTag(
    modifier: Modifier, color: Color = Color.White, fill: Color = Color(0xF0141115),
    accent: Color = color, content: @Composable RowScope.() -> Unit,
) {
    val design = Design.current
    val shape = design.buttonShape(1)
    Row(modifier.clip(shape).background(fill).border(1.dp, accent.copy(alpha = .38f), shape)
        .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}
