package io.nahhasio.client

import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.CardCornerTag
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.FramedArtwork
import io.nahhasio.client.ui.SurfaceKind

import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerConfirmation
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.viewerLine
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
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.layout.LayoutCoordinates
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

internal fun Modifier.cardPreviewPointer(preview: CardPreviewState, enabled: Boolean) =
    hoverable(preview.anchor, enabled)
        .pointerInput(preview) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    when (event.type) {
                        PointerEventType.Move -> if (event.changes.any { it.type == PointerType.Mouse }) {
                            preview.scrolledAway = false
                        }
                        PointerEventType.Exit -> preview.scrolledAway = false
                        PointerEventType.Scroll -> preview.scrolledAway = true
                    }
                }
            }
        }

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
    val viewer = model.state.collectAsState()
    val saved by remember(work.id) { derivedStateOf { viewer.value.deviceSaved.orEmpty().any { it.id == work.id } } }
    var confirmBookmark by remember(work.id) { mutableStateOf<Boolean?>(null) }
    confirmBookmark?.let { wasSaved ->
        ConfirmDeviceSave(title, wasSaved, !enabled, dismiss = { confirmBookmark = null }) {
            confirmBookmark = null
            if (wasSaved) model.removeDeviceSaved(work.id) else model.saveWorkToDevice(work.id)
        }
    }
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
    val facts = listOfNotNull(entry?.matchedAlias?.takeIf(String::isNotBlank)?.let { "اسم بديل: ⁨$it⁩" },
        cardFacts(work, part).takeIf(String::isNotBlank)).joinToString(" · ")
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
        entry?.watchState?.takeIf { appearance.progress }, work.isPrivate, appearance.borderless && display.artwork == CardArtwork.Logo, work.id.hashCode().mod(3))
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
                    if (entry != null) {
                        val label = if (entry.watchState == "watched") "إلغاء علامة المشاهدة" else "وضع علامة تمت مشاهدته"
                        add(CardLiftAction(label, ViewerGlyph.Check) { confirmWatched = true })
                    }
                    openArtworkStudio?.let { edit ->
                        add(CardLiftAction("استوديو الصور", ViewerGlyph.Artwork) { edit(work.id) })
                    }
                    if (model.canSaveOffline) {
                        val label = if (saved) "إلغاء حفظ العمل" else "حفظ العمل دون اتصال"
                        add(CardLiftAction(label, if (saved) ViewerGlyph.FilledBookmark else ViewerGlyph.Bookmark) {
                            confirmBookmark = saved
                        })
                    }
                },
                restoreFocus = { cardFocus.requestFocus() },
                artwork = { CardArt(face, it) },
            ))
        }
    }
    val scale = rememberWorkCardScale(pressed || liftPending, keyboardFocus, hovered)
    val tilt = animateFloatAsState(
        if (!pressed && !liftPending && (hovered || keyboardFocus)) cardTilt(work.id) else 0f, tween(155),
    )
    WorkCard(
        face, facts, modifier.focusRequester(cardFocus).onPreviewKeyEvent {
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
        showTitle = appearance.title, showMetadata = appearance.metadata, emphasized = hovered || keyboardFocus,
        onArtPositioned = {
            bounds = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
        },
        artModifier = Modifier.graphicsLayer {
            alpha = if (lifted) 0f else 1f
            scaleX = scale.value
            scaleY = scale.value
            rotationZ = tilt.value
        },
    ) {
        if (preview.visible && overlay?.active != true) {
            CardHoverPreview(banner, work.logo.takeIf { part == null }, title, facts, summary, score,
                model, decodeImage, preview.popup, preview.leaving,
                watched = face.watch == "watched", open = { preview.visible = false; open() },
                context = showContext, onScroll = { preview.scrolledAway = true })
        }
    }
}

@Composable
internal fun rememberWorkCardScale(pressed: Boolean, focused: Boolean, hovered: Boolean): State<Float> {
    val motion = Design.current.motion
    val reduced = motion.feedback == 0
    return animateFloatAsState(when {
        reduced -> 1f
        pressed -> cardLiftPressScale
        focused -> .98f
        hovered -> 1.035f
        else -> 1f
    }, when {
        reduced -> tween(0)
        pressed -> tween(80)
        else -> spring(dampingRatio = .86f, stiffness = 450f)
    })
}

@Composable
internal fun WorkPosterCard(
    title: String, metadata: String, poster: ImageBitmap?, modifier: Modifier = Modifier,
    enabled: Boolean = true, onClickLabel: String = "فتح العمل",
    liftActions: List<CardLiftAction> = emptyList(), expandOnHover: Boolean = false, open: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focusVisible = focused && LocalViewerKeyboardNavigation.current && LocalWindowInfo.current.isWindowFocused
    val motion = Design.current.motion
    val face = CardFace(poster, CardArtwork.Poster, title, null, null, null, null, false, false, title.hashCode().mod(3))
    val overlay = LocalCardOverlay.current
    val preview = if (expandOnHover) rememberCardPreview(enabled) else null
    val token = remember { Any() }
    val focus = remember { FocusRequester() }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val canLift = enabled && liftActions.isNotEmpty() && overlay != null
    val (pending, lift) = rememberCardLiftPress {
        if (canLift) {
            preview?.visible = false
            overlay.show(CardLift(
                token, if (motion.feedback == 0) bounds else bounds.pressedCardBounds(), CardArtwork.Poster.ratio,
                270.dp, title, metadata, liftActions, { focus.requestFocus() },
            ) { CardArt(face, it, emphasized = true) })
        }
    }
    val scale = rememberWorkCardScale(pressed || pending, focusVisible, hovered)
    val tilt = animateFloatAsState(
        if (motion.feedback > 0 && !pressed && !pending && (hovered || focusVisible)) cardTilt(title) else 0f, tween(155),
    )
    WorkCard(
        face, metadata, modifier.focusRequester(focus).onPreviewKeyEvent {
            if (canLift && it.type == KeyEventType.KeyDown && (it.key == Key.Menu || (it.isShiftPressed && it.key == Key.F10))) {
                lift()
                true
            } else false
        }.then(if (canLift) Modifier.cardSecondaryClick(lift) else Modifier)
            .then(if (enabled) Modifier.hoverable(interaction).pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .then(if (preview != null) Modifier.cardPreviewPointer(preview, enabled) else Modifier)
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled,
                role = Role.Button, onClickLabel = onClickLabel, onClick = open,
                onLongClick = lift.takeIf { canLift }, onLongClickLabel = "خيارات العمل"),
        emphasized = hovered || focusVisible,
        onArtPositioned = if (canLift) { coordinates ->
            bounds = Rect(coordinates.positionInRoot(), Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
        } else null,
        artModifier = Modifier.graphicsLayer {
            alpha = if (overlay?.isLifted(token) == true) 0f else 1f
            scaleX = scale.value
            scaleY = scale.value
            rotationZ = tilt.value
        },
    ) {
        if (preview?.visible == true && overlay?.active != true) {
            CardPreviewPopup(title, metadata, "", null, null, preview.popup, preview.leaving,
                watched = false, open = { preview.visible = false; open() }, context = lift,
                onScroll = { preview.scrolledAway = true }) {
                if (poster != null) Image(poster, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}

@Composable
private fun WorkCard(
    face: CardFace, metadata: String, modifier: Modifier, showTitle: Boolean = true, showMetadata: Boolean = true,
    emphasized: Boolean = false, artModifier: Modifier = Modifier,
    onArtPositioned: ((LayoutCoordinates) -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(face.kind.ratio)
            .then(if (onArtPositioned != null) Modifier.onGloballyPositioned(onArtPositioned) else Modifier)) {
            CardArt(face, artModifier, emphasized)
            overlay()
        }
        if (face.status != null) Spacer(Modifier.height(6.dp))
        if (showTitle || showMetadata) {
            Column(Modifier.padding(horizontal = 2.dp)) {
                if (showTitle) Text("⁨${face.title}⁩", style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (showMetadata && metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    val score: Int?, val progress: Float?, val watch: String?, val privateWork: Boolean, val borderless: Boolean, val variant: Int,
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
    val design = Design.current
    val shape = design.shape(SurfaceKind.Card, face.variant)
    val topTag = if (design.phantom) Modifier.offset(y = (-2).dp) else Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
    val bottomTag = if (design.phantom) Modifier.offset(y = 4.dp) else Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
    val watchTone = when (face.watch) {
        "watched" -> cardSuccess
        "in-progress" -> cardWarning
        else -> design.colors.accent
    }
    Box(modifier.fillMaxWidth().aspectRatio(face.kind.ratio)) {
        Box(Modifier.matchParentSize().clip(shape).background(
            if (face.borderless && face.kind == CardArtwork.Logo) Color.Transparent else Color(0xFF19191D),
        ).then(when {
            emphasized -> Modifier.border(2.dp, watchTone, shape)
            !face.borderless -> Modifier.border(1.dp, viewerLine, shape)
            else -> Modifier
        })) {
            if (face.bitmap != null && face.kind != CardArtwork.Logo) {
                Image(face.bitmap, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            } else if (face.bitmap != null) FramedArtwork(
                face.bitmap, Modifier.fillMaxSize().padding(12.dp),
            ) else {
                Text("⁨${face.title}⁩", Modifier.align(Alignment.Center).padding(10.dp), style = MaterialTheme.typography.titleMedium,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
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
        face.score?.let { score ->
            WorkScoreBadge(score, 36.dp, Modifier.align(Alignment.TopStart).then(topTag))
        }
        if (face.privateWork) CardCornerTag(Modifier.align(Alignment.TopEnd).then(topTag)) {
            Text("خاص", color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
        face.status?.let { status ->
            val tone = statusTone(status)
            CardCornerTag(Modifier.align(Alignment.BottomStart).then(bottomTag), accent = tone) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(tone))
                Text(status, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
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
    val logoBitmap by rememberCatalogBitmap(logo, 320, model, decodeImage)
    CardPreviewPopup(title, facts, summary, score, logoBitmap, interaction, leaving, watched, open, context, onScroll) {
        CatalogArtwork(artwork, 640, Modifier.matchParentSize(), model, decodeImage,
            rounded = false, scale = ContentScale.Crop)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CardPreviewPopup(
    title: String, facts: String, summary: String, score: Int?, logo: ImageBitmap?,
    interaction: MutableInteractionSource, leaving: Boolean,
    watched: Boolean, open: () -> Unit, context: () -> Unit, onScroll: () -> Unit,
    artwork: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val position = remember(density) {
        with(density) { PosterPreviewPosition(16.dp.roundToPx(), 24.dp.roundToPx()) }
    }
    val window = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val width = (window - 32.dp).coerceIn(200.dp, 420.dp)
    val background = Color(0xFF111112)
    val scroll by rememberUpdatedState(onScroll)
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
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            if (awaitPointerEvent().type == PointerEventType.Scroll) scroll()
                        }
                    }
                }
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
                    artwork()
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to Color.Transparent, .58f to background.copy(alpha = .08f), 1f to background.copy(alpha = .94f),
                    )))
                    if (logo != null) {
                        Image(logo, title, Modifier.padding(start = 18.dp, bottom = 14.dp).width(180.dp).height(52.dp),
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
                        ViewerAction(onClick = open, modifier = Modifier.weight(1f).height(42.dp)
                            .focusProperties { canFocus = false }, shape = CircleShape,
                            containerColor = Color(0xFFF2F3F3), contentColor = Color(0xFF131314)) {
                            Text("فتح العمل", fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                            ViewerIcon(ViewerGlyph.Back, LocalContentColor.current, Modifier.size(16.dp)
                                .graphicsLayer { scaleX = -1f })
                        }
                        DesignAction("خيارات العمل", context,
                            Modifier.focusProperties { canFocus = false }, tone = ActionTone.Secondary,
                            size = ActionSize.Medium, iconOnly = true, icon = ViewerGlyph.More)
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
