package io.nahhasio.client

import io.nahhasio.client.ui.ViewerDivider

import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.SurfaceKind
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class CardLiftAction(
    val label: String, val glyph: ViewerGlyph, val watched: Boolean,
    val destructive: Boolean = false, val invoke: (() -> Unit)?,
) {
    constructor(label: String, glyph: ViewerGlyph, invoke: (() -> Unit)?) : this(label, glyph, false, invoke = invoke)
}

internal data class CardLift(
    val token: Any,
    val origin: Rect,
    val aspectRatio: Float,
    val maxWidth: Dp,
    val title: String,
    val details: String,
    val actions: List<CardLiftAction>,
    val restoreFocus: () -> Unit,
    val reframeFrom: (@Composable (Modifier) -> Unit)? = null,
    val artwork: @Composable (Modifier) -> Unit,
)

internal class CardOverlay {
    var lift by mutableStateOf<CardLift?>(null)
        private set
    val active: Boolean get() = lift != null
    fun isLifted(token: Any) = lift?.token === token
    fun show(request: CardLift) {
        if (!active && !request.origin.isEmpty) lift = request
    }
    fun clear() { lift = null }
}

internal val LocalCardOverlay = compositionLocalOf<CardOverlay?> { null }

internal const val cardLiftPressScale = .94f

internal fun Rect.pressedCardBounds(): Rect {
    val pressed = Size(width * cardLiftPressScale, height * cardLiftPressScale)
    return Rect(center - androidx.compose.ui.geometry.Offset(pressed.width / 2, pressed.height / 2), pressed)
}

@Composable
internal fun rememberCardLiftPress(show: () -> Unit): Pair<Boolean, () -> Unit> {
    var pending by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(show)
    val scope = rememberCoroutineScope()
    val request: () -> Unit = remember {
        {
            if (!pending) {
                pending = true
                scope.launch {
                    delay(95)
                    latest()
                    pending = false
                }
            }
        }
    }
    return pending to request
}

@Composable
internal fun CardOverlayHost(content: @Composable () -> Unit) {
    val controller = remember { CardOverlay() }
    CompositionLocalProvider(LocalCardOverlay provides controller) {
        Box(Modifier.fillMaxSize()) {
            content()
            controller.lift?.let { lift ->
                CardFocusView(lift) { action ->
                    controller.clear()
                    if (action == null) lift.restoreFocus() else action()
                }
            }
        }
    }
}

@Composable
private fun CardFocusView(lift: CardLift, finish: ((() -> Unit)?) -> Unit) {
    val design = Design.current
    val p = design.colors
    val motion = design.motion
    val travel = remember { Animatable(0f) }
    val details = remember { Animatable(0f) }
    var target by remember { mutableStateOf(Rect.Zero) }
    var closing by remember { mutableStateOf(false) }
    var nextAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun close(action: (() -> Unit)? = null) {
        if (closing) return
        nextAction = action
        closing = true
    }
    val available = remember(lift.actions) { lift.actions.filter { it.invoke != null } }
    val singleAction = available.size == 1
    val options = if (singleAction) available else lift.actions
    val focusOrder = remember(options) {
        options.map { action -> if (action.invoke == null) null else FocusRequester() }
    }
    val enabledFocus = remember(focusOrder) { focusOrder.indices.filter { focusOrder[it] != null } }
    var focusedIndex by remember { mutableStateOf(0) }
    LaunchedEffect(target.width > 0, closing) {
        if (target.width <= 0) return@LaunchedEffect
        if (!closing) {
            enabledFocus.firstOrNull()?.let { focusOrder[it]?.requestFocus() }
            launch {
                if (motion.enter > 0) delay(if (design.phantom) 45 else 100)
                details.animateTo(1f, tween(motion.enter / 2))
            }
            travel.animateTo(1f, when {
                motion.enter == 0 -> tween(0)
                design.phantom -> tween(motion.enter, easing = motion.curve)
                else -> spring(dampingRatio = .88f, stiffness = 380f)
            })
        } else {
            launch { details.animateTo(0f, tween(motion.exit / 2)) }
            travel.animateTo(0f, tween(motion.exit, easing = motion.curve))
            finish(nextAction)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().zIndex(2f).onPreviewKeyEvent {
        when {
            it.type != KeyEventType.KeyDown -> false
            it.key == Key.Escape || it.key == Key.Back -> { close(); true }
            it.key == Key.Tab || it.key == Key.DirectionUp || it.key == Key.DirectionDown ||
                it.key == Key.DirectionLeft || it.key == Key.DirectionRight || it.key == Key.MoveHome || it.key == Key.MoveEnd -> {
                val offset = if (it.key in setOf(Key.DirectionUp, Key.DirectionRight) || (it.key == Key.Tab && it.isShiftPressed)) -1 else 1
                if (enabledFocus.isNotEmpty()) {
                    val current = enabledFocus.indexOf(focusedIndex).coerceAtLeast(0)
                    val next = when (it.key) {
                        Key.MoveHome -> 0
                        Key.MoveEnd -> enabledFocus.lastIndex
                        else -> (current + offset + enabledFocus.size) % enabledFocus.size
                    }
                    focusOrder[enabledFocus[next]]?.requestFocus()
                }
                true
            }
            else -> false
        }
    }, contentAlignment = Alignment.Center) {
        val rowHeight = if (maxHeight < 540.dp) 44.dp else 48.dp
        val actionHeight = ((rowHeight + 1.dp) * options.size).coerceAtMost(maxHeight * .52f)
        val cardWidth = ((maxHeight - actionHeight - 132.dp).coerceAtLeast(36.dp) * lift.aspectRatio)
            .coerceAtMost(lift.maxWidth)
            .coerceAtMost((maxWidth - 36.dp).coerceAtLeast(70.dp))
        Box(Modifier.matchParentSize().graphicsLayer { alpha = travel.value.coerceIn(0f, 1f) }
            .background(Brush.radialGradient(listOf(p.canvas.copy(alpha = .92f), p.scrim)))
            .clickable(interactionSource = null, indication = null, onClickLabel = "إغلاق", onClick = { close() }))
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.width(cardWidth).aspectRatio(lift.aspectRatio).onGloballyPositioned {
                target = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
            }) {
                if (design.phantom) {
                    Box(Modifier.matchParentSize().graphicsLayer {
                        val reveal = details.value
                        alpha = reveal
                        translationX = (-7).dp.toPx() * reveal
                        translationY = 6.dp.toPx() * reveal
                        rotationZ = -2f * reveal
                    }.background(p.accent, design.shape(SurfaceKind.Media, 2)))
                }
                val originArtwork = lift.reframeFrom
                if (originArtwork != null) {
                    val density = LocalDensity.current
                    Box(Modifier.align(Alignment.Center).graphicsLayer {
                        val progress = travel.value.coerceIn(0f, 1f)
                        alpha = if (target.width == 0f) 0f else (1f - progress / .55f).coerceIn(0f, 1f)
                        translationX = (lift.origin.center.x - target.center.x) * (1f - progress)
                        translationY = (lift.origin.center.y - target.center.y) * (1f - progress)
                        scaleX = 1f - progress * .08f
                        scaleY = scaleX
                    }.requiredSize(with(density) { lift.origin.width.toDp() }, with(density) { lift.origin.height.toDp() })) {
                        originArtwork(Modifier.matchParentSize())
                    }
                }
                lift.artwork(Modifier.graphicsLayer {
                    if (target.width > 0) {
                        val remaining = 1f - travel.value
                        transformOrigin = TransformOrigin.Center
                        translationX = (lift.origin.center.x - target.center.x) * remaining
                        translationY = (lift.origin.center.y - target.center.y) * remaining
                        if (originArtwork == null) {
                            scaleX = 1f + (lift.origin.width / target.width - 1f) * remaining
                            scaleY = 1f + (lift.origin.height / target.height - 1f) * remaining
                        } else {
                            val progress = travel.value.coerceIn(0f, 1f)
                            alpha = ((progress - .15f) / .62f).coerceIn(0f, 1f)
                            scaleX = .88f + .12f * progress
                            scaleY = scaleX
                        }
                    } else alpha = 0f
                })
            }
            Column(Modifier.graphicsLayer { alpha = details.value },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("⁨${lift.title}⁩", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (lift.details.isNotBlank()) Text(lift.details, style = MaterialTheme.typography.bodyMedium,
                    color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val shape = if (design.phantom) design.shape(SurfaceKind.Overlay) else RoundedCornerShape(24.dp)
                Column(Modifier.widthIn(max = 340.dp).fillMaxWidth().graphicsLayer {
                    val reveal = details.value
                    scaleX = .96f + .04f * reveal
                    scaleY = scaleX
                    translationY = 6.dp.toPx() * (1f - reveal)
                }.clip(shape).background(p.panel).heightIn(max = actionHeight).verticalScroll(rememberScrollState())) {
                    options.forEachIndexed { index, item ->
                        if (index > 0) ViewerDivider(color = p.line.copy(alpha = .38f))
                        val action = item.invoke
                        val focusModifier = focusOrder[index]?.let {
                            Modifier.focusRequester(it).onFocusChanged { state ->
                                if (state.isFocused) focusedIndex = index
                            }
                        } ?: Modifier
                        CardActionRow(item, rowHeight, focusModifier) { close(action) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardActionRow(item: CardLiftAction, height: Dp, modifier: Modifier, open: () -> Unit) {
    val design = Design.current
    val p = design.colors
    val enabled = item.invoke != null
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val highlighted = enabled && (focused || hovered)
    val color = when {
        !enabled -> p.muted.copy(alpha = .64f)
        item.destructive -> p.error
        else -> p.ink
    }
    val fill by animateColorAsState(if (!highlighted) Color.Transparent
        else if (design.phantom) p.accent.copy(alpha = .16f) else p.raised)
    Row(modifier.fillMaxWidth().heightIn(min = height).background(fill)
        .hoverable(interaction, enabled = enabled)
        .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, enabled = enabled, onClick = open)
        .padding(horizontal = 18.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(item.label, Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyLarge,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        ViewerIcon(if (item.watched) ViewerGlyph.Tick else item.glyph, color, Modifier.size(21.dp))
    }
}
