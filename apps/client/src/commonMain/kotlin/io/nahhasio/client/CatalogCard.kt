package io.nahhasio.client

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.WorkSummary
import kotlinx.coroutines.delay

internal enum class CardArtwork(val label: String, val ratio: Float) {
    Poster("ملصقات", 2f / 3), Banner("صور عريضة", 16f / 9), Logo("شعارات", 16f / 9),
}
internal enum class CardDensity(val label: String, val offset: Int) {
    Compact("مضغوط", -12), Normal("عادي", 0), Comfortable("واسع", 32),
}
internal data class BrowseDisplay(
    val artwork: CardArtwork = CardArtwork.Poster,
    val density: CardDensity = CardDensity.Normal,
    val title: Boolean = true,
    val metadata: Boolean = true,
    val score: Boolean = true,
    val status: Boolean = true,
    val progress: Boolean = true,
    val originalTitle: Boolean = false,
    val borderless: Boolean = false,
) {
    fun minimumWidth(layout: ViewerLayout) = layout.posterMinWidth +
        density.offset.dp + if (artwork != CardArtwork.Poster) 44.dp else 0.dp
}

internal fun watchFraction(watched: Int, released: Int): Float? =
    if (released <= 0) null else watched.coerceIn(0, released).toFloat() / released

private fun statusLabel(status: String?) = when (status) {
    "announced" -> "معلن"
    "airing" -> "يُعرض الآن"
    "ongoing" -> "مستمر"
    "completed" -> "مكتمل"
    "released" -> "صدر"
    "cancelled" -> "ملغى"
    else -> null
}

private fun cardFacts(work: WorkSummary) = listOfNotNull(
    work.releaseYear?.let { "⁦$it⁩" },
    if (work.episodeCount > 0) "⁦${work.episodeCount}⁩ حلقة"
    else if (work.format.value == "animated") "رسوم متحركة" else "تمثيل حي",
).joinToString(" · ")

@Composable
internal fun CatalogCard(
    work: WorkSummary,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    display: BrowseDisplay,
    modifier: Modifier = Modifier,
    entry: CatalogEntry? = null,
    enabled: Boolean = true,
    open: () -> Unit,
) {
    val title = if (display.originalTitle) work.canonicalTitle else work.titleAr?.takeIf(String::isNotBlank) ?: work.canonicalTitle
    val facts = cardFacts(work)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    var context by remember(work.id) { mutableStateOf(false) }
    var preview by remember(work.id) { mutableStateOf(false) }
    val showContext by rememberUpdatedState { if (enabled) context = true }
    LaunchedEffect(hovered, enabled, context) {
        preview = false
        if (hovered && enabled && !context) {
            delay(180)
            preview = true
        }
    }
    val scale by animateFloatAsState(if (pressed) .98f else if (hovered) 1.055f else 1f, tween(170))
    val reveal by animateFloatAsState(if (preview || (focused && !display.title)) 1f else 0f, tween(180))
    val shape = RoundedCornerShape(17.dp)
    val image = when (display.artwork) {
        CardArtwork.Poster -> work.poster
        CardArtwork.Banner -> work.banner ?: work.poster
        CardArtwork.Logo -> work.logo
    }
    val shade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .94f)))
    val stateBadge = if (display.status) statusLabel(entry?.status) else null
    val score = work.score.rating?.takeIf { display.score }?.let { (kotlin.math.round(it * 10) / 10).toString() }
    val progress = entry?.watchProgress?.let { watchFraction(it.watchedReleasedUnits, it.releasedUnits) }
        ?.takeIf { it > 0f && display.progress }
    Column(
        modifier.onPreviewKeyEvent {
            if (enabled && it.type == KeyEventType.KeyDown && it.isShiftPressed && it.key == Key.F10) {
                showContext()
                true
            } else false
        }.pointerInput(work.id) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed &&
                        event.changes.any { !it.isConsumed }) {
                        event.changes.forEach { it.consume() }
                        showContext()
                    }
                }
            }
        }.hoverable(interaction, enabled)
            .combinedClickable(
                interactionSource = interaction, indication = null, enabled = enabled,
                role = Role.Button, onClickLabel = "فتح العمل", onLongClickLabel = "خيارات العمل",
                onLongClick = showContext, onClick = open,
            ).semantics { contentDescription = title },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().aspectRatio(display.artwork.ratio),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = when {
                focused -> BorderStroke(2.dp, Color(0xFFA8A1FF))
                hovered -> BorderStroke(1.dp, Color.White.copy(alpha = .38f))
                !display.borderless -> BorderStroke(1.dp, viewerLine)
                else -> null
            },
        ) {
            Box(Modifier.fillMaxSize()) {
                CatalogArtwork(
                    image, if (display.artwork == CardArtwork.Poster) 320 else 640, Modifier.matchParentSize(),
                    model, decodeImage, rounded = false,
                    scale = if (display.artwork == CardArtwork.Logo) ContentScale.Fit else ContentScale.Crop,
                    imageModifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
                )
                if (image == null) {
                    Text("⁨$title⁩", Modifier.align(Alignment.Center).padding(10.dp), style = MaterialTheme.typography.titleMedium,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    if (stateBadge != null) CardBadge(stateBadge) else Spacer(Modifier.width(0.dp))
                    if (score != null) CardBadge("⁦★ $score⁩")
                }
                if (reveal > 0f && image != null) {
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer { alpha = reveal }
                        .background(shade).padding(start = 11.dp, end = 11.dp, top = 32.dp, bottom = 12.dp)
                        .clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!display.title) Text("⁨$title⁩", color = Color.White, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (preview && work.summary.isNotBlank()) Text(work.summary, color = Color(0xFFE0DEE5),
                            style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("عرض العمل", color = Color(0xFFD8D3FF), style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (progress != null) {
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color(0xA0000000))
                        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }) {
                        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color(0xFFA8A1FF)))
                    }
                }
            }
        }
        if (display.title || display.metadata) {
            Column(Modifier.padding(horizontal = 2.dp)) {
                if (display.title) Text("⁨$title⁩", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (display.metadata) Text(facts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (context) {
        AlertDialog(
            onDismissRequest = { context = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 0.dp,
            title = { Text("⁨$title⁩") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CatalogArtwork(work.banner ?: work.poster, 640,
                        Modifier.fillMaxWidth().height(176.dp),
                        model, decodeImage)
                    Text(listOfNotNull(facts, statusLabel(entry?.status), score?.let { "⁦★ $it⁩" }).joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (work.summary.isNotBlank()) Text(work.summary, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            },
            confirmButton = { Button(onClick = { context = false; open() }) { Text("فتح العمل") } },
            dismissButton = { TextButton(onClick = { context = false }) {
                Text("إغلاق", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } },
        )
    }
}

@Composable
private fun CardBadge(label: String) {
    Text(label, Modifier.clip(CircleShape).background(Color(0xD51A1920)).padding(horizontal = 7.dp, vertical = 3.dp),
        color = Color(0xFFF4F1FF), style = MaterialTheme.typography.labelSmall, maxLines = 1)
}

@Composable
internal fun BrowseDisplaySettings(display: BrowseDisplay, change: (BrowseDisplay) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ViewerPill({ open = true }) {
            Text("العرض", style = MaterialTheme.typography.labelLarge)
            ViewerIcon(ViewerGlyph.Chevron, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp))
        }
        ViewerMenu(open, { open = false }) {
            Text("مظهر البطاقات", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            ViewerChoice(display.artwork, CardArtwork.entries, CardArtwork::label, Modifier.width(220.dp).padding(horizontal = 8.dp)) {
                change(display.copy(artwork = it))
            }
            Spacer(Modifier.height(6.dp))
            ViewerChoice(display.density, CardDensity.entries, CardDensity::label, Modifier.width(220.dp).padding(horizontal = 8.dp)) {
                change(display.copy(density = it))
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = viewerLine)
            DisplayToggle("العنوان", display.title) { change(display.copy(title = it)) }
            DisplayToggle("العنوان الأصلي", display.originalTitle) { change(display.copy(originalTitle = it)) }
            DisplayToggle("السنة ومعلومات العمل", display.metadata) { change(display.copy(metadata = it)) }
            DisplayToggle("التقييم", display.score) { change(display.copy(score = it)) }
            DisplayToggle("حالة الإصدار", display.status) { change(display.copy(status = it)) }
            DisplayToggle("تقدّم المشاهدة", display.progress) { change(display.copy(progress = it)) }
            DisplayToggle("بدون إطار", display.borderless) { change(display.copy(borderless = it)) }
        }
    }
}

@Composable
private fun DisplayToggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        trailingIcon = { Checkbox(value, onCheckedChange = null) },
        onClick = { change(!value) },
        modifier = Modifier.semantics { stateDescription = if (value) "مفعّل" else "غير مفعّل" },
    )
}
