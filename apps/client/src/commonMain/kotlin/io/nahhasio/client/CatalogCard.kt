package io.nahhasio.client

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.roundToInt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.Artwork
import io.nahhasio.client.api.model.WorkSummary
import kotlinx.coroutines.delay

internal fun watchFraction(watched: Int, released: Int): Float? =
    if (released <= 0) null else watched.coerceIn(0, released).toFloat() / released

internal fun statusLabel(status: String?) = when (status) {
    "announced" -> "معلن"
    "airing" -> "يُعرض الآن"
    "ongoing" -> "مستمر"
    "completed" -> "مكتمل"
    "released" -> "صدر"
    "cancelled" -> "ملغى"
    else -> null
}
internal fun catalogTitle(work: WorkSummary, entry: CatalogEntry?, original: Boolean): String =
    catalogCardTitle(work, entry?.installment, original)

private fun catalogCardTitle(work: WorkSummary, part: io.nahhasio.client.api.model.UpcomingInstallment?, original: Boolean): String {
    val parent = if (original) work.canonicalTitle else work.titleAr?.takeIf(String::isNotBlank) ?: work.canonicalTitle
    if (part == null) return parent
    return if (part.kind.value == "season") parent else part.title.ifBlank { parent }
}

internal fun catalogYear(work: WorkSummary, entry: CatalogEntry?) =
    entry?.installment?.releaseDate?.take(4) ?: work.releaseYear?.toString()

private fun cardFacts(work: WorkSummary, installment: io.nahhasio.client.api.model.UpcomingInstallment?) = listOfNotNull(
    (installment?.releaseDate?.take(4) ?: work.releaseYear?.toString())?.let { "⁦$it⁩" },
    installment?.let { part ->
        if (part.kind.value == "season") part.title.takeIf(String::isNotBlank)?.let { "⁨$it⁩" } else when (part.kind.value) {
            "movie" -> "فيلم"
            else -> "إصدار خاص"
        }
    },
    (installment?.episodeCount ?: work.episodeCount).takeIf { it > 0 }?.let { "⁦$it⁩ حلقة" }
        ?: installment?.runtimeMinutes?.let { "⁦$it⁩ دقيقة" }
        ?: if (installment == null) {
            if (work.format.value == "animated") "رسوم متحركة" else "تمثيل حي"
        } else null,
).joinToString(" · ")

internal val LocalViewerKeyboardNavigation = compositionLocalOf { false }

internal fun cardTilt(key: String) = (0.65f + (key.hashCode().ushr(1) % 4) * .2f) *
    if (key.hashCode() and 1 == 0) 1f else -1f

private const val hoverDwellMillis = 1_100L
private const val hoverExitMillis = 140
private const val hoverEnterMillis = 200

internal class CardPreviewState {
    val anchor = MutableInteractionSource()
    val popup = MutableInteractionSource()
    var visible by mutableStateOf(false)
    var leaving by mutableStateOf(false)
    var scrolledAway by mutableStateOf(false)
    var hovered by mutableStateOf(false)
}

@Composable
internal fun rememberCardPreview(enabled: Boolean): CardPreviewState {
    val preview = remember { CardPreviewState() }
    val anchorHovered by preview.anchor.collectIsHoveredAsState()
    val popupHovered by preview.popup.collectIsHoveredAsState()
    val keyboard = LocalViewerKeyboardNavigation.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val allowed = enabled && LocalCardOverlay.current?.active != true && !keyboard && windowFocused
    val hovered = anchorHovered && allowed && !preview.scrolledAway
    SideEffect { preview.hovered = hovered }
    LaunchedEffect(hovered, popupHovered, allowed, preview.scrolledAway) {
        when {
            !allowed || preview.scrolledAway -> {
                preview.visible = false
                preview.leaving = false
            }
            hovered || (preview.visible && popupHovered) -> {
                preview.leaving = false
                if (!preview.visible) {
                    delay(hoverDwellMillis)
                    preview.visible = true
                }
            }
            preview.visible -> {
                delay(100)
                preview.leaving = true
                delay(hoverExitMillis.toLong())
                preview.visible = false
            }
        }
    }
    return preview
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.cardPreviewPointer(preview: CardPreviewState, enabled: Boolean) =
    hoverable(preview.anchor, enabled)
        .onPointerEvent(PointerEventType.Move) { event ->
            if (event.changes.any { it.type == PointerType.Mouse }) preview.scrolledAway = false
        }
        .onPointerEvent(PointerEventType.Exit) { preview.scrolledAway = false }
        .onPointerEvent(PointerEventType.Scroll) { preview.scrolledAway = true }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CatalogCard(
    work: WorkSummary,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    display: BrowseDisplay,
    modifier: Modifier = Modifier,
    entry: CatalogEntry? = null,
    enabled: Boolean = true,
    openReleases: (() -> Unit)? = null,
    installment: io.nahhasio.client.api.model.UpcomingInstallment? = entry?.installment,
    open: () -> Unit,
) {
    val appearance = display.card
    val openArtworkStudio = LocalOpenArtworkStudio.current
    val part = installment
    val title = catalogCardTitle(work, part, appearance.originalTitle)
    var confirmWatched by remember(work.id, part?.id) { mutableStateOf(false) }
    if (confirmWatched && entry != null) {
        var summary by remember { mutableStateOf<WorkWatchChange?>(null) }
        var failure by remember { mutableStateOf(false) }
        LaunchedEffect(entry.work.id, entry.installment?.id) {
            try {
                summary = model.browseWatchChange(entry, title)
                failure = summary == null
            } catch (_: ViewerException) {
                failure = true
            }
        }
        val change = summary
        if (change != null) WorkWatchConfirmation(change, !enabled, dismiss = { confirmWatched = false }) {
            confirmWatched = false
            model.setBrowseWatched(entry)
        } else ViewerConfirmation("تحديث حالة المشاهدة", "تأكيد", ViewerGlyph.Check, false,
            dismiss = { confirmWatched = false }, confirm = {}, canConfirm = false) {
            Text(if (failure) "تعذّر تحميل نطاق التغيير." else "جارٍ حساب الحلقات والإصدارات…")
        }
    }
    val facts = cardFacts(work, part)
    val poster = part?.poster ?: work.poster
    val banner = part?.banner ?: work.banner
    val summary = part?.summary?.takeIf(String::isNotBlank) ?: work.summary
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val keyboardNavigation = LocalViewerKeyboardNavigation.current
    val focusManager = LocalFocusManager.current
    val pressed by interaction.collectIsPressedAsState()
    val overlay = LocalCardOverlay.current
    val token = remember { Any() }
    val lifted = overlay?.isLifted(token) == true
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val preview = rememberCardPreview(enabled)
    val hovered = preview.hovered
    val keyboardFocus = focused && keyboardNavigation && LocalWindowInfo.current.isWindowFocused
    val image = when (display.artwork) {
        CardArtwork.Poster -> poster
        CardArtwork.Banner -> banner ?: poster
        CardArtwork.Logo -> work.logo
    }
    val stateBadge = if (appearance.status) statusLabel(entry?.status) else null
    val score = (part?.score ?: work.score).rating?.takeIf { appearance.score }?.let { (it * 10).roundToInt() }
    val progress = entry?.watchProgress?.let { watchFraction(it.watchedReleasedUnits, it.releasedUnits) }
        ?.takeIf { it > 0f && appearance.progress }
    val bitmap by rememberCatalogBitmap(image, if (display.artwork == CardArtwork.Poster) 320 else 640, model, decodeImage)
    val face = CardFace(bitmap, display.artwork, title, stateBadge, score, progress,
        entry?.watchState?.takeIf { appearance.progress }, work.isPrivate, appearance.borderless && display.artwork == CardArtwork.Logo)
    val cardFocus = remember { FocusRequester() }
    val (liftPending, showContext) = rememberCardLiftPress {
        if (enabled && bounds.width > 0 && overlay?.active != true) {
            preview.visible = false
            overlay?.show(CardLift(
                token, bounds.pressedCardBounds(), display.artwork.ratio,
                if (display.artwork == CardArtwork.Poster) 270.dp else 420.dp,
                title, facts,
                actions = buildList {
                    add(CardLiftAction("فتح العمل", ViewerGlyph.Browse, open))
                    openReleases?.let { add(CardLiftAction("الحلقات والإصدارات", ViewerGlyph.Layers, it)) }
                    if (openArtworkStudio == null) add(CardLiftAction("حفظ في مكتبة الجهاز", ViewerGlyph.Plus, null))
                    if (entry != null) {
                        val label = if (entry.watchState == "watched") "إلغاء علامة المشاهدة" else "وضع علامة تمت مشاهدته"
                        add(CardLiftAction(label, ViewerGlyph.Check) { confirmWatched = true })
                    }
                    openArtworkStudio?.let { edit ->
                        add(CardLiftAction("استوديو الصور", ViewerGlyph.Artwork) { edit(work.id) })
                        add(CardLiftAction("حفظ في مكتبة الجهاز", ViewerGlyph.Bookmark, null))
                    }
                },
                restoreFocus = { cardFocus.requestFocus() },
                artwork = { CardArt(face, it) },
            ))
        }
    }
    val scale = animateFloatAsState(
        when {
            pressed || liftPending -> cardLiftPressScale
            keyboardFocus -> .98f
            hovered -> 1.035f
            else -> 1f
        },
        if (pressed || liftPending) tween(80) else spring(dampingRatio = .86f, stiffness = 450f),
    )
    val tilt = animateFloatAsState(
        if (!pressed && !liftPending && (hovered || keyboardFocus)) cardTilt(work.id) else 0f, tween(155),
    )
    Column(
        modifier.focusRequester(cardFocus).onPreviewKeyEvent {
            if (!enabled || it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if ((it.isShiftPressed && it.key == Key.F10) || it.key == Key.Menu) {
                showContext()
                true
            } else if (it.isShiftPressed || it.isCtrlPressed || it.isAltPressed || it.isMetaPressed) {
                false
            } else {
                val direction = when (it.key) {
                    Key.DirectionUp -> FocusDirection.Up
                    Key.DirectionDown -> FocusDirection.Down
                    Key.DirectionLeft -> FocusDirection.Left
                    Key.DirectionRight -> FocusDirection.Right
                    else -> null
                }
                direction != null && focusManager.moveFocus(direction)
            }
        }.cardSecondaryClick(showContext)
            .cardPreviewPointer(preview, enabled)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .combinedClickable(
                interactionSource = interaction, indication = null, enabled = enabled,
                role = Role.Button, onClickLabel = "فتح العمل", onLongClickLabel = "خيارات العمل",
                onLongClick = showContext, onClick = open,
            ).semantics { contentDescription = title },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(display.artwork.ratio)
            .onGloballyPositioned { bounds = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())) }) {
            CardArt(face, Modifier.graphicsLayer {
                alpha = if (lifted) 0f else 1f
                scaleX = scale.value
                scaleY = scale.value
                rotationZ = tilt.value
            }, emphasized = hovered || keyboardFocus)
            if (preview.visible && overlay?.active != true) {
                CardHoverPreview(banner, work.logo.takeIf { part == null }, title, facts, summary, score,
                    model, decodeImage, preview.popup, preview.leaving,
                    watched = face.watch == "watched", open = { preview.visible = false; open() },
                    context = showContext, onScroll = { preview.scrolledAway = true })
            }
        }
        if (stateBadge != null) Spacer(Modifier.height(6.dp))

        if (appearance.title || appearance.metadata) {
            Column(Modifier.padding(horizontal = 2.dp)) {
                if (appearance.title) Text("⁨$title⁩", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (appearance.metadata) Text(facts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

internal fun Modifier.cardSecondaryClick(action: () -> Unit) = pointerInput(action) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed &&
                event.changes.any { !it.isConsumed }) {
                event.changes.forEach { it.consume() }
                action()
            }
        }
    }
}

private data class CardFace(
    val bitmap: ImageBitmap?, val kind: CardArtwork, val title: String, val status: String?,
    val score: Int?, val progress: Float?, val watch: String?, val privateWork: Boolean, val borderless: Boolean,
)

private val cardSuccess = Color(0xFF6DD4A0)
private val cardWarning = Color(0xFFE7C369)
private fun statusTone(status: String) = when (status) {
    "مكتمل", "صدر" -> cardSuccess
    "مستمر", "يُعرض الآن" -> Color(0xFFA8A1FF)
    "معلن" -> cardWarning
    else -> Color(0xFFAAAAAA)
}

@Composable
private fun CardArt(face: CardFace, modifier: Modifier = Modifier, emphasized: Boolean = false) {
    val shape = RoundedCornerShape(17.dp)
    val watchTone = when (face.watch) {
        "watched" -> cardSuccess
        "in-progress" -> cardWarning
        else -> Color(0xFFA8A1FF)
    }
    Box(modifier.fillMaxWidth().aspectRatio(face.kind.ratio)) {
        Box(Modifier.matchParentSize().clip(shape).background(
            if (face.borderless && face.kind == CardArtwork.Logo) Color.Transparent else Color(0xFF19191D),
        ).then(when {
            emphasized -> Modifier.border(2.dp, watchTone, shape)
            !face.borderless -> Modifier.border(1.dp, viewerLine, shape)
            else -> Modifier
        })) {
            if (face.bitmap != null) Image(
                face.bitmap, null, Modifier.fillMaxSize().then(
                    if (face.kind == CardArtwork.Logo) Modifier.padding(12.dp) else Modifier,
                ), contentScale = if (face.kind == CardArtwork.Logo) ContentScale.Fit else ContentScale.Crop,
            ) else {
                Text("⁨${face.title}⁩", Modifier.align(Alignment.Center).padding(10.dp), style = MaterialTheme.typography.titleMedium,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
            if (face.score != null) {
                Box(Modifier.align(Alignment.TopStart).padding(8.dp).size(34.dp)
                    .clip(CircleShape).background(catalogScoreTone(face.score)).semantics { contentDescription = "التقييم ${face.score} من 100" },
                    contentAlignment = Alignment.Center) {
                    Text("${face.score}", color = Color(0xFF140E06), fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
            if (face.privateWork) Text("خاص", Modifier.align(Alignment.TopEnd)
                .padding(8.dp).clip(CircleShape).background(Color(0xED17171A))
                .padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall)
            if (face.watch != null || face.progress != null) {
                val fraction = if (face.watch == "watched") 1f else face.progress ?: 0f
                val label = when (face.watch) {
                    "watched" -> "تمّت مشاهدته"
                    "in-progress" -> "قيد المشاهدة"
                    else -> "لم يُشاهَد"
                }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color(0xB7000000))
                    .semantics {
                        contentDescription = label
                        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    }) {
                    if (fraction > 0f) {
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(watchTone))
                    } else if (face.watch == "in-progress") {
                        // A marker indicates activity without inventing a completion percentage.
                        Box(Modifier.width(10.dp).fillMaxHeight().background(watchTone))
                    }
                }
            }
        }
        face.status?.let { status ->
            Row(Modifier.align(Alignment.BottomCenter).offset(y = 9.dp).clip(CircleShape)
                .background(Color(0xFF252529)).border(1.dp, viewerLine, CircleShape)
                .padding(horizontal = 9.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(statusTone(status)))
                Text(status, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CardHoverPreview(
    artwork: Artwork?, logo: Artwork?, title: String, facts: String, summary: String, score: Int?,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?, interaction: MutableInteractionSource, leaving: Boolean,
    watched: Boolean, open: () -> Unit, context: () -> Unit, onScroll: () -> Unit,
) {
    val density = LocalDensity.current
    val position = remember(density) {
        with(density) { PosterPreviewPosition(16.dp.roundToPx(), 24.dp.roundToPx()) }
    }
    val window = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val width = (window - 32.dp).coerceIn(200.dp, 420.dp)
    val background = Color(0xFF111112)
    Popup(position, properties = PopupProperties(focusable = false)) {
        var mounted by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { mounted = true }
        val transition = updateTransition(mounted && !leaving)
        val opacity = transition.animateFloat(
            transitionSpec = { if (targetState) tween(hoverEnterMillis, easing = LinearOutSlowInEasing) else tween(hoverExitMillis) },
        ) { if (it) 1f else 0f }
        val scale = transition.animateFloat(
            transitionSpec = { if (targetState) tween(hoverEnterMillis, easing = FastOutSlowInEasing) else tween(hoverExitMillis) },
        ) { if (it) 1f else if (mounted) .97f else .90f }
        val slide = transition.animateFloat(
            transitionSpec = { if (targetState) tween(hoverEnterMillis, easing = LinearOutSlowInEasing) else tween(hoverExitMillis) },
        ) { if (it) 0f else if (mounted) 1f / 32f else 1f / 18f }
        Surface(
            Modifier.width(width).hoverable(interaction)
                .onPointerEvent(PointerEventType.Scroll) { onScroll() }
                .graphicsLayer {
                    alpha = opacity.value
                    scaleX = scale.value
                    scaleY = scale.value
                    translationY = size.height * slide.value
                }
                .pointerHoverIcon(PointerIcon.Hand).focusProperties { canFocus = false }.cardSecondaryClick(context)
                .clickable(interactionSource = null, indication = null, onClick = open),
            shape = RoundedCornerShape(20.dp), color = background,
            border = BorderStroke(1.dp, viewerLine), shadowElevation = 22.dp,
        ) {
            Column {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9), contentAlignment = Alignment.BottomStart) {
                    CatalogArtwork(artwork, 640, Modifier.matchParentSize(), model, decodeImage,
                        rounded = false, scale = ContentScale.Crop)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to Color.Transparent, .58f to background.copy(alpha = .08f), 1f to background.copy(alpha = .94f),
                    )))
                    val bitmap by rememberCatalogBitmap(logo, 320, model, decodeImage)
                    if (bitmap != null) {
                        Image(checkNotNull(bitmap), title, Modifier.padding(start = 18.dp, bottom = 14.dp).width(180.dp).height(52.dp),
                            alignment = Alignment.CenterStart, contentScale = ContentScale.Fit)
                    } else {
                        Text("⁨$title⁩", Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (watched) {
                        Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(28.dp).clip(CircleShape)
                            .background(background.copy(alpha = .92f)).semantics { contentDescription = "تمت مشاهدته" },
                            contentAlignment = Alignment.Center) {
                            ViewerIcon(ViewerGlyph.Check, cardSuccess, Modifier.size(18.dp))
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(listOfNotNull(facts, score?.let { "⁦$it / 100⁩" }).joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (summary.isNotBlank()) {
                        Text(summary, style = MaterialTheme.typography.bodyMedium, maxLines = 3,
                            overflow = TextOverflow.Ellipsis)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = open, modifier = Modifier.weight(1f).height(42.dp)
                            .focusProperties { canFocus = false }, shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFF2F3F3), contentColor = Color(0xFF131314),
                            )) {
                            Text("فتح العمل", fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                            ViewerIcon(ViewerGlyph.Back, LocalContentColor.current, Modifier.size(16.dp)
                                .graphicsLayer { scaleX = -1f })
                        }
                        FilledIconButton(onClick = context, modifier = Modifier.size(42.dp)
                            .focusProperties { canFocus = false }.semantics { contentDescription = "خيارات العمل" },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color(0xFF252526), contentColor = Color(0xFFF2F3F3),
                            )) { ViewerIcon(ViewerGlyph.More, LocalContentColor.current, Modifier.size(20.dp)) }
                    }
                }
            }
        }
    }
}

internal class PosterPreviewPosition(private val inset: Int, private val overlap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset = IntOffset(
        (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2)
            .coerceIn(inset, (windowSize.width - popupContentSize.width - inset).coerceAtLeast(inset)),
        (anchorBounds.top - overlap)
            .coerceIn(inset, (windowSize.height - popupContentSize.height - inset).coerceAtLeast(inset)),
    )
}
