package io.nahhasio.client

import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.SurfaceKind

import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.viewerButtonMotion
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.nahhasio.client.api.model.WorkSummary
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
internal fun HomeHero(
    works: List<WorkSummary>, continuing: List<HomeContinuation>, state: ViewerState, layout: ViewerLayout, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, canPlay: Boolean,
) {
    val items = works.take(8)
    if (items.isEmpty()) return
    var index by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val current = index.mod(items.size)
    val work = items[current]
    val continuation = continuing.firstOrNull { it.item.work.id == work.id && it.item.canWatch(state) }
    val loadedLabels = remember(works, state.viewerAccountId, state.deviceDownloads) { mutableStateMapOf<String, String?>() }
    LaunchedEffect(work.id, canPlay, continuation, loadedLabels) {
        if (canPlay && continuation == null && !loadedLabels.containsKey(work.id)) {
            loadedLabels[work.id] = model.featuredWatchLabel(work.id)
        }
    }
    val watchLabel = continuation?.let { it.item.watchLabel(state, next = !it.resume) } ?: loadedLabels[work.id]
    fun step(offset: Int) { index = (current + offset).mod(items.size) }
    val design = Design.current
    val reducedMotion = design.settings.reducedMotion
    LaunchedEffect(current, items, paused, focused, hovered, windowFocused, reducedMotion) {
        if (!reducedMotion && items.size > 1 && !paused && !focused && !hovered && windowFocused) {
            delay(15_000)
            step(1)
        }
    }

    val bg = MaterialTheme.colorScheme.background
    val light = !design.settings.dark
    val inlineControls = layout.width < 850.dp
    val bottomInset = if (layout.narrow || layout.short) 18.dp else 32.dp
    val artHeight = when {
        layout.short -> 350.dp
        layout.narrow -> 500.dp
        layout.wide -> 750.dp
        else -> 600.dp
    }
    Box(Modifier.fillMaxWidth().heightIn(min = artHeight).hoverable(interaction)
        .onPreviewKeyEvent {
            if (items.size < 2 || it.type != KeyEventType.KeyDown) false
            else when (it.key) {
                Key.DirectionLeft -> { step(1); true }
                Key.DirectionRight -> { step(-1); true }
                else -> false
            }
        }.onFocusChanged { focused = it.hasFocus }.focusGroup(),
        contentAlignment = Alignment.BottomStart) {
        Crossfade(work, Modifier.matchParentSize(),
            animationSpec = tween(if (reducedMotion) 0 else 320), label = "Featured artwork") { feature ->
            Box(Modifier.fillMaxSize()) {
                CatalogArtwork(feature.banner ?: feature.poster, if (layout.narrow) 640 else 1280,
                    Modifier.matchParentSize(), model, decodeImage, rounded = false)
                if (!layout.narrow) Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                    0f to Color.Transparent, .43f to bg.copy(alpha = .14f), 1f to bg.copy(alpha = .84f),
                )))
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Transparent, .40f to Color.Transparent,
                    .76f to bg.copy(alpha = if (light) .88f else .60f), 1f to bg,
                )))
            }
        }
        Column(Modifier.widthIn(max = if (layout.narrow) 560.dp else 680.dp).fillMaxWidth()
            .padding(start = layout.gutter, end = layout.gutter, top = if (layout.narrow) 120.dp else 110.dp, bottom = bottomInset),
            verticalArrangement = Arrangement.spacedBy(if (layout.narrow || layout.short) 12.dp else 16.dp)) {
            val title = catalogTitle(work, null, false)
            val logo by rememberCatalogBitmap(work.logo, 640, model, decodeImage)
            logo?.let {
                Image(it, title, Modifier.widthIn(max = if (layout.narrow) 236.dp else 350.dp).fillMaxWidth()
                    .height(if (layout.narrow) 78.dp else if (layout.short) 100.dp else 124.dp).semantics { heading() },
                    alignment = Alignment.CenterStart, contentScale = ContentScale.Fit)
            } ?: Text("⁨$title⁩", Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = if (layout.narrow || layout.short) 37.sp else 56.sp,
                    lineHeight = if (layout.narrow || layout.short) 46.sp else 66.sp,
                    fontWeight = FontWeight.SemiBold,
                ), maxLines = 2, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                work.score.rating?.let { score ->
                    Surface(shape = CircleShape, color = Color(0xB8121216)) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            ViewerIcon(ViewerGlyph.Star, Color.White, Modifier.size(13.dp))
                            Text("⁦${(score * 10).roundToInt() / 10.0}⁩", color = Color.White,
                                style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                val facts = listOfNotNull(
                    work.releaseYear?.let { "⁦$it⁩" },
                    if (work.format.value == "animated") "رسوم متحركة" else "تمثيل حي",
                    work.age.takeIf(String::isNotBlank)?.let { if (it == "all") "للجميع" else "⁦$it⁩" },
                )
                facts.forEach { fact ->
                    Text(fact, color = if (light) design.colors.ink else Color(0xFFDCD9E2),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (work.summary.isNotBlank()) Text(work.summary, style = MaterialTheme.typography.bodyLarge.copy(
                lineHeight = if (layout.narrow || layout.short) 24.sp else 29.sp,
            ), color = if (light) design.colors.ink else Color(0xFFF0EDF3), maxLines = if (layout.narrow || layout.short) 2 else 3,
                overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                if (canPlay && watchLabel != null) {
                    DesignAction(watchLabel, {
                        if (continuation == null) model.watchFeatured(work.id)
                        else model.openViewingItem(continuation.item, continuation.resume, watch = true)
                    }, enabled = !state.busy, icon = ViewerGlyph.FilledPlay, overArtwork = true)
                }
                DesignAction("التفاصيل", { model.openWork(work.id) },
                    tone = ActionTone.Outline, icon = ViewerGlyph.Info, overArtwork = true)
            }
            if (inlineControls && items.size > 1) HomeHeroControls(items, current, paused, { index = it }, { paused = !paused })
        }
        if (!inlineControls && items.size > 1) {
            Box(Modifier.align(Alignment.BottomEnd).padding(horizontal = layout.gutter).padding(bottom = bottomInset)) {
                HomeHeroControls(items, current, paused, { index = it }, { paused = !paused })
            }
        }
    }
}

@Composable
private fun HomeHeroControls(
    items: List<WorkSummary>, current: Int, paused: Boolean, select: (Int) -> Unit, toggle: () -> Unit,
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    val height = 42.dp
    val design = Design.current
    val p = design.colors
    val shape = if (design.phantom) design.shape(SurfaceKind.Control, 1) else CircleShape
    val group = remember { MutableInteractionSource() }
    val hovered by group.collectIsHoveredAsState()
    Surface(Modifier.hoverable(group), shape = shape,
        color = if (hovered) Color(0xC9211920) else Color(0x80120F14)) {
    Row(Modifier.height(height), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, item ->
                val width by animateDpAsState(if (i == current) 20.dp else if (design.phantom) 9.dp else 6.dp,
                    when {
                        design.settings.reducedMotion -> snap()
                        design.phantom -> tween(design.motion.selection, easing = design.motion.curve)
                        else -> spring(dampingRatio = .71f, stiffness = 520f)
                    }, label = "Featured indicator width")
                val opacity by animateFloatAsState(if (i == current) 1f else .42f,
                    animationSpec = tween(design.motion.feedback), label = "Featured indicator opacity")
                val source = remember { MutableInteractionSource() }
                val dotFocused by source.collectIsFocusedAsState()
                val dotHovered by source.collectIsHoveredAsState()
                Box(Modifier.size(23.dp, height).hoverable(source)
                    .clickable(source, indication = null, role = Role.Button, onClick = { select(i) })
                    .pointerHoverIcon(PointerIcon.Hand).semantics {
                        contentDescription = catalogTitle(item, null, false)
                        selected = i == current
                    }, contentAlignment = Alignment.Center) {
                    Box(Modifier.width(width).height(if (design.phantom) 8.dp else 5.dp)
                        .graphicsLayer { alpha = if (dotFocused || dotHovered) 1f else opacity }
                        .background(if (design.phantom && i == current) p.accent else Color.White,
                            if (design.phantom) design.shape(SurfaceKind.Control, i) else CircleShape))
                }
            }
        }
        if (!design.settings.reducedMotion) {
            val source = remember { MutableInteractionSource() }
            val toggleHovered by source.collectIsHoveredAsState()
            val toggleFocused by source.collectIsFocusedAsState()
            val highlight = design.phantom && (toggleHovered || toggleFocused)
            IconButton(onClick = toggle, interactionSource = source, modifier = Modifier.size(40.dp, height)
                .padding(3.dp).background(if (highlight) p.accent else Color.Transparent, shape)
                .hoverable(source).viewerButtonMotion(source).pointerHoverIcon(PointerIcon.Hand).semantics {
                    contentDescription = if (paused) "تشغيل التبديل التلقائي" else "إيقاف التبديل التلقائي"
                }) {
                ViewerIcon(if (paused) ViewerGlyph.Play else ViewerGlyph.Pause, if (highlight) p.onAccent else Color.White, Modifier.size(16.dp))
            }
        }
    }
    }
}
