package io.nahhasio.client

import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.ViewerActionStyle
import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerSurfaceTokens
import io.nahhasio.client.ui.viewerLine
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.SurfaceKind
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.nahhasio.client.api.model.TorrentSourceChoice
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal data class PlayerStatus(
    val position: Double = 0.0,
    val duration: Double = 0.0,
    val paused: Boolean = false,
    val buffered: Double = 0.0,
    val buffering: Boolean = false,
    val waitingForPeers: Boolean = false,
    val ended: Boolean = false,
)

internal data class PlayerTrack(
    val subtitle: Boolean, val id: Int, val language: String, val active: Boolean, val codec: String = "", val external: Boolean = false,
)

internal enum class CaptionColor(val label: String, val rgb: Int) {
    White("أبيض", 0xFFFFFF), Yellow("أصفر", 0xFFFF80), Cyan("سماوي", 0x66EFFF),
    Green("أخضر", 0x8EFFA0), Pink("وردي", 0xFFA8CC), Black("أسود", 0x000000),
}

internal data class PlayerCaptionStyle(
    val size: Int = 48,
    val delayMs: Int = 0,
    val color: CaptionColor = CaptionColor.White,
    val bold: Boolean = false,
    val textOpacity: Int = 100,
    val background: CaptionColor = CaptionColor.Black,
    val backgroundOpacity: Int = 0,
    val position: Int = 100,
    val outline: Int = 3,
)

internal val playerInk = Color(0xFFF9F8FF)
private val playerQuiet = Color(0xFFC9C6D0)
private val playerAccent = Color(0xFFF9F8FF)
private val playerPanelColor = Color(0xFF17171A)
private val playerChromeSurface = Color(0xAA18181D)

internal data class PlayerSources(
    val label: String,
    val choices: List<TorrentSourceChoice>,
    val selectedId: String?,
    val busy: Boolean,
    val error: String?,
    val partial: Boolean = false,
    val load: (refresh: Boolean) -> Unit,
    val play: (String) -> Unit,
    val playLinked: (() -> Unit)? = null,
    val retry: (() -> Unit)? = null,
)

private enum class PlayerPanel(val label: String) {
    Episodes("الحلقات"), Sources("المصادر"), Audio("الصوت"), Captions("الترجمة"), Info("عن الفيديو"),
    Speed("سرعة التشغيل"), Discussion("نقاش العائلة"),
}

@Composable
internal fun PlayerChrome(
    title: String,
    detail: String?,
    sourceLabel: String,
    status: PlayerStatus,
    tracks: List<PlayerTrack>,
    ready: Boolean,
    reconnecting: Boolean,
    fullscreen: Boolean,
    error: ViewerError?,
    back: () -> Unit,
    fullscreenToggle: () -> Unit,
    pause: () -> Unit,
    skip: (forward: Boolean) -> Unit,
    seek: (Double) -> Unit,
    selectTrack: (subtitle: Boolean, id: Int) -> Unit,
    sources: PlayerSources?,
    nextEpisode: (() -> Unit)?,
    nextEpisodeLabel: String = "الحلقة التالية",
    controlsVisible: (Boolean) -> Unit,
    episodes: PlayerEpisodes? = null,
    progressNotice: String? = null,
    workLogo: ImageBitmap? = null,
    episodeContext: String? = null,
    summary: String? = null,
    openingArtwork: (@Composable (Modifier) -> Unit)? = null,
    volume: Float = 1f,
    changeVolume: ((Float) -> Unit)? = null,
    speed: Double = 1.0,
    changeSpeed: ((Double) -> Unit)? = null,
    captionStyle: PlayerCaptionStyle = PlayerCaptionStyle(),
    changeCaptionStyle: ((PlayerCaptionStyle) -> Unit)? = null,
    videoInfo: String? = null,
    nativeVideoBehindChrome: Boolean = false,
    subtitleSources: (@Composable () -> Unit)? = null,
    video: @Composable () -> Unit,
) {
    val discussion = LocalPlayerDiscussion.current
    var visible by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    var keyboardNavigation by remember { mutableStateOf(false) }
    var chromeFocused by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<PlayerPanel?>(null) }
    val episodeBrowser = panel == PlayerPanel.Episodes
    var filmstripDock by remember { mutableStateOf<Rect?>(null) }
    var lastFilmstripDock by remember { mutableStateOf<Rect?>(null) }
    var filmstripViewport by remember { mutableStateOf<Rect?>(null) }
    var sourceFilters by remember(title, detail) { mutableStateOf(TorrentFilters()) }
    var showTechnical by remember { mutableStateOf(false) }
    var captionAppearance by remember { mutableStateOf(false) }
    var captionLanguage by remember(panel) { mutableStateOf<String?>(null) }
    var beforeMute by remember { mutableStateOf(1f) }
    var lastPanel by remember { mutableStateOf(PlayerPanel.Sources) }
    LaunchedEffect(panel) { panel?.takeUnless { it == PlayerPanel.Episodes }?.let { lastPanel = it } }
    var drag by remember { mutableStateOf<Float?>(null) }
    val playerFocus = remember { FocusRequester() }
    val unlockFocus = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val toolFocus = remember { PlayerPanel.entries.associateWith { FocusRequester() } }
    var restoreTool by remember { mutableStateOf<PlayerPanel?>(null) }
    val show: () -> Unit = { visible = true; activity++ }
    LaunchedEffect(progressNotice) { if (progressNotice != null) show() }
    val dismiss: () -> Unit = {
        if (keyboardNavigation) restoreTool = panel else playerFocus.requestFocus()
        panel = null
        show()
    }
    val openSources: () -> Unit = {
        sources?.load?.invoke(false)
        panel = PlayerPanel.Sources
    }
    val pinned = !ready || reconnecting || status.buffering || error != null ||
        panel != null || drag != null || (chromeFocused && keyboardNavigation)
    var seekFeedback by remember { mutableStateOf<String?>(null) }
    var seeks by remember { mutableIntStateOf(0) }
    LaunchedEffect(seeks) {
        if (seeks > 0) {
            delay(650)
            seekFeedback = null
        }
    }
    val surfaceTap by rememberUpdatedState<() -> Unit>({
        if (!locked) {
            if (pinned || !visible) show() else visible = false
        }
    })
    val surfaceSeek by rememberUpdatedState<(Boolean) -> Unit>({ forward ->
        if (ready && !reconnecting && error == null) {
            skip(forward)
            if (!locked) {
                seekFeedback = if (forward) "⁦+10 s⁩" else "⁦−10 s⁩"
                seeks++
            }
        }
    })
    val showChrome = !locked && (visible || pinned) && panel == null
    val toggleLock: () -> Unit = {
        locked = !locked
        seekFeedback = null
        playerFocus.requestFocus()
        if (!locked) show()
    }
    LaunchedEffect(showChrome, ready) { if (ready) controlsVisible(showChrome) }
    LaunchedEffect(showChrome, restoreTool) {
        val restore = restoreTool ?: return@LaunchedEffect
        if (!showChrome) return@LaunchedEffect
        withFrameNanos { }
        val restored = runCatching { toolFocus.getValue(restore).requestFocus() }.getOrDefault(false)
        if (!restored) playerFocus.requestFocus()
        restoreTool = null
    }
    LaunchedEffect(playerFocus) { playerFocus.requestFocus() }
    LaunchedEffect(showChrome, panel, locked) {
        if (!showChrome && panel == null && !locked) playerFocus.requestFocus()
    }
    LaunchedEffect(activity, pinned, status.paused, locked) {
        if (locked) return@LaunchedEffect
        visible = true
        if (!pinned) {
            delay(if (status.paused) 3_800 else 3_200)
            visible = false
        }
    }

    CompositionLocalProvider(LocalViewerKeyboardNavigation provides keyboardNavigation) {
        BoxWithConstraints(
            Modifier.fillMaxSize().then(if (nativeVideoBehindChrome) Modifier else Modifier.background(Color.Black))
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            if (event.type == PointerEventType.Move || event.type == PointerEventType.Press) {
                                keyboardNavigation = false
                            }
                            if (!locked && event.type == PointerEventType.Move && event.changes.none { it.pressed }) show()
                        }
                    }
                }
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Spacebar && panel == null) {
                        if (event.type == KeyEventType.KeyUp && ready && error == null && !reconnecting) pause()
                        true
                    } else if (event.type != KeyEventType.KeyDown) false
                    else {
                        when (event.key) {
                            Key.Escape -> when {
                                locked -> { toggleLock(); true }
                                panel != null -> { dismiss(); true }
                                else -> false
                            }
                            Key.F11 -> { fullscreenToggle(); true }
                            Key.DirectionLeft, Key.DirectionRight -> {
                                if (panel == null) {
                                    surfaceSeek(event.key == Key.DirectionRight)
                                    true
                                } else {
                                    keyboardNavigation = true
                                    false
                                }
                            }
                            Key.DirectionUp, Key.DirectionDown -> {
                                val adjust = changeVolume
                                if (panel == null && ready && adjust != null) {
                                    val level = ((volume * 100).roundToInt() + if (event.key == Key.DirectionUp) 5 else -5)
                                        .coerceIn(0, 100)
                                    adjust(level / 100f)
                                    if (!locked) {
                                        seekFeedback = "الصوت · ⁦$level%⁩"
                                        seeks++
                                    }
                                    true
                                } else {
                                    keyboardNavigation = true
                                    false
                                }
                            }
                            Key.Tab -> {
                                keyboardNavigation = true
                                if (locked) unlockFocus.requestFocus() else show()
                                false
                            }
                            else -> false
                        }
                    }
                }
                .focusRequester(playerFocus).focusable(),
        ) {
            val compact = maxWidth < 590.dp || maxHeight < 410.dp
            val wideControls = maxWidth >= 940.dp
            val inset = if (compact) 14.dp else if (fullscreen) 36.dp else 26.dp
            val panelWidth = if (maxWidth < 590.dp) maxWidth
            else maxWidth.coerceAtMost(if ((panel ?: lastPanel) in listOf(PlayerPanel.Sources, PlayerPanel.Captions)) 510.dp else 390.dp)
            val narrowSheet = maxWidth < 590.dp
            val compactPanel = (panel ?: lastPanel) in listOf(PlayerPanel.Audio, PlayerPanel.Speed, PlayerPanel.Info)
            EpisodeDockVideo(
                browsing = episodeBrowser, dock = filmstripDock, lastDock = lastFilmstripDock,
                viewport = filmstripViewport, video = video,
            )
            AnimatedVisibility(!ready && openingArtwork != null, enter = fadeIn(tween(420)), exit = fadeOut(tween(320))) {
                Box(Modifier.fillMaxSize()) {
                    openingArtwork?.invoke(Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xB0050710), Color(0xE5050710)))))
                }
            }
            val pauseContext = !locked && !showChrome && ready && status.paused && !status.buffering &&
                !reconnecting && error == null && panel == null
            AnimatedVisibility(pauseContext, enter = fadeIn(tween(370)), exit = fadeOut(tween(180))) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                        0f to Color.Transparent, .61f to Color(0x3805070A), 1f to Color(0xD005070A),
                    ))) {
                        Column(Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomRight).padding(start = inset, end = inset,
                            bottom = if (compact) 28.dp else 80.dp).widthIn(max = if (compact) 300.dp else 420.dp),
                            horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)) {
                            Text("أنت تشاهد", color = playerQuiet, style = MaterialTheme.typography.titleMedium)
                            if (workLogo != null) {
                                Image(workLogo, title, Modifier.fillMaxWidth().height(if (compact) 65.dp else 116.dp),
                                    alignment = Alignment.CenterStart, contentScale = ContentScale.Fit)
                            } else {
                                Text(title, color = playerInk, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Right)
                            }
                            episodeContext?.let { Text(it, color = playerQuiet, style = MaterialTheme.typography.bodyMedium) }
                            detail?.let { Text(it, color = playerInk, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Right) }
                            summary?.takeIf(String::isNotBlank)?.let {
                                Text(it, color = playerQuiet, style = MaterialTheme.typography.bodyMedium,
                                    maxLines = if (compact) 2 else 4, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Right)
                            }
                        }
                    }
                }
            }
            if (!locked && !episodeBrowser) Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { surfaceTap() },
                        onDoubleTap = { surfaceSeek(it.x >= size.width / 2f) },
                    )
                }.semantics {
                    contentDescription = "سطح الفيديو"
                    onClick(label = "تبديل عناصر التحكم") { surfaceTap(); true }
                },
            )
            if (locked) {
                PlayerAction("إلغاء قفل عناصر التحكم", PlayerGlyph.Lock, toggleLock,
                    Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopRight).padding(inset).focusRequester(unlockFocus), onScrim = true)
            }
            AnimatedVisibility(
                visible = showChrome, modifier = Modifier.fillMaxSize(),
                enter = fadeIn(tween(110)), exit = fadeOut(tween(if (locked) 0 else 230)),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(Modifier.fillMaxSize().onFocusChanged { chromeFocused = it.hasFocus }.focusGroup()) {
                        val canTransport = ready && error == null && !reconnecting
                        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(if (compact) 90.dp else 150.dp)
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .73f), Color.Transparent))))
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Row(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopRight).padding(horizontal = inset, vertical = if (compact) 8.dp else 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PlayerAction("إغلاق المشغّل", PlayerGlyph.Back, back, onScrim = true)
                                if (discussion != null) PlayerAction("نقاش العائلة", PlayerGlyph.Chat, { panel = PlayerPanel.Discussion },
                                    Modifier.focusRequester(toolFocus.getValue(PlayerPanel.Discussion)), onScrim = true)
                                PlayerAction("عن الفيديو", PlayerGlyph.Info, { panel = PlayerPanel.Info },
                                    Modifier.focusRequester(toolFocus.getValue(PlayerPanel.Info)), onScrim = true)
                                PlayerAction(if (fullscreen) "خروج من ملء الشاشة" else "ملء الشاشة",
                                    if (fullscreen) PlayerGlyph.Minimize else PlayerGlyph.Fullscreen, fullscreenToggle, onScrim = true)
                                PlayerAction("قفل عناصر التحكم", PlayerGlyph.Lock, toggleLock, onScrim = true, enabled = canTransport)
                            }
                        }
                        Column(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .background(Brush.verticalGradient(0f to Color.Transparent, .70f to Color(0x8B000000), 1f to Color(0xDC000000)))
                                .padding(start = inset, end = inset, top = if (compact) 18.dp else 35.dp,
                                    bottom = if (compact) 8.dp else 20.dp),
                        ) {
                            val current = drag?.let { it * status.duration } ?: status.position
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("⁨$title⁩", color = playerInk, style = if (compact) MaterialTheme.typography.titleMedium
                                        else MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    listOfNotNull(episodeContext, detail, sourceLabel.takeIf { !compact }).joinToString(" · ")
                                        .takeIf(String::isNotBlank)?.let {
                                        Text("⁨$it⁩", color = playerQuiet, style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            if (status.duration > 0) {
                                PlayerTimeline(status, drag, { drag = it }, {
                                    drag?.let { seek(it.toDouble() * status.duration) }
                                    drag = null
                                    show()
                                })
                            } else ViewerDivider(Modifier.padding(vertical = 8.dp), color = playerInk.copy(alpha = .20f))
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                itemVerticalAlignment = Alignment.CenterVertically) {
                                FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                                    PlayerAction(if (status.paused) "تشغيل" else "إيقاف مؤقت",
                                        if (status.paused) PlayerGlyph.Play else PlayerGlyph.Pause, pause, main = true, enabled = canTransport)
                                    if (nextEpisode != null) PlayerAction(nextEpisodeLabel, PlayerGlyph.Next, nextEpisode)
                                    if (changeSpeed != null) PlayerAction("سرعة التشغيل", PlayerGlyph.Speed, { panel = PlayerPanel.Speed },
                                        Modifier.focusRequester(toolFocus.getValue(PlayerPanel.Speed)), enabled = canTransport)
                                    if (tracks.any { !it.subtitle } || (!wideControls && changeVolume != null)) {
                                        val audio = tracks.firstOrNull { !it.subtitle && it.active }?.let(::trackLabel)
                                        PlayerAction(audio ?: "الصوت", PlayerGlyph.Audio, { panel = PlayerPanel.Audio },
                                            Modifier.focusRequester(toolFocus.getValue(PlayerPanel.Audio)), showLabel = wideControls,
                                            accessibleLabel = audio?.let { "الصوت: $it" } ?: "الصوت")
                                    }
                                    if (ready) {
                                        val sub = tracks.firstOrNull { it.subtitle && it.active }?.let(::trackLabel)
                                        PlayerAction(sub ?: "الترجمة", PlayerGlyph.Captions, { panel = PlayerPanel.Captions },
                                            Modifier.focusRequester(toolFocus.getValue(PlayerPanel.Captions)), showLabel = wideControls,
                                            accessibleLabel = "الترجمة: ${sub ?: "متوقفة أو غير متاحة"}")
                                    }
                                    if (sources != null) PlayerAction("المصادر", PlayerGlyph.Sources, openSources,
                                        Modifier.focusRequester(toolFocus.getValue(PlayerPanel.Sources)))
                                    if (episodes != null) PlayerAction("الحلقات", PlayerGlyph.Episodes, {
                                        filmstripDock = null
                                        lastFilmstripDock = null
                                        panel = PlayerPanel.Episodes
                                    },
                                        Modifier.focusRequester(toolFocus.getValue(PlayerPanel.Episodes)))
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (wideControls && changeVolume != null) {
                                        PlayerAction(if (volume == 0f) "استعادة الصوت" else "كتم الصوت", PlayerGlyph.Volume, {
                                            if (volume == 0f) changeVolume(beforeMute)
                                            else { beforeMute = volume; changeVolume(0f) }
                                        }, enabled = canTransport)
                                        VolumeSlider(volume, onChange = changeVolume, modifier = Modifier.width(102.dp), enabled = canTransport)
                                    }
                                    Text(if (status.duration > 0) "⁦${videoTime(current)} / ${videoTime(status.duration)}⁩" else "⁦–:–– / –:––⁩",
                                        Modifier.padding(start = 10.dp), color = playerInk,
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                                }
                            }
                            progressNotice?.let {
                                Text(it, color = Color(0xFFFFC2BE), style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            }
                        }
                    }
                }
            }
            seekFeedback?.takeIf { panel == null && ready && !reconnecting && error == null }?.let { feedback ->
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Surface(Modifier.align(Alignment.TopCenter).padding(top = inset),
                        shape = CircleShape, color = playerChromeSurface) {
                        Text(feedback, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = playerInk)
                    }
                }
            }
            val bufferingVideo = ready && status.buffering && !reconnecting && error == null
            if (!locked && panel == null && bufferingVideo) {
                Surface(Modifier.align(Alignment.Center), shape = CircleShape, color = playerChromeSurface) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = playerAccent, strokeWidth = 2.dp)
                        Text(if (status.waitingForPeers) "بانتظار أقران التورنت…" else "تخزين مؤقت…", color = playerInk, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            AnimatedVisibility((!locked || error != null) && panel == null && !bufferingVideo && (error != null || !ready || reconnecting),
                modifier = Modifier.align(Alignment.Center), enter = fadeIn(tween(260)), exit = fadeOut(tween(200))) {
                val heading = when {
                    error == ViewerError.VideoFrameMissing -> "لم تظهر صورة الفيديو"
                    error == ViewerError.DecoderFailed -> "تعذّر فك ترميز الفيديو"
                    error == ViewerError.TorrentBufferTimeout -> "توقّف وصول أجزاء التورنت"
                    error != null -> "تعذّر التشغيل"
                    reconnecting -> "إعادة الاتصال"
                    status.waitingForPeers -> "بانتظار أقران التورنت"
                    else -> "فتح الفيديو"
                }
                val description = error?.message ?: when {
                    reconnecting -> "نحاول استعادة الاتصال بالخادم."
                    status.waitingForPeers -> "لم تصل أجزاء الفيديو الأولى بعد."
                    status.buffering -> "ننتظر بيانات كافية لعرض أول صورة."
                    else -> "جارٍ تجهيز الفيديو للتشغيل."
                }
                Surface(
                    Modifier.padding(horizontal = inset).widthIn(max = 360.dp),
                    shape = RoundedCornerShape(24.dp), color = if (error == null) Color.Transparent else Color(0xEF15151B),
                ) {
                    Column(Modifier.padding(20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (error == null) {
                            if (workLogo != null) Image(workLogo, title, Modifier.width(240.dp).height(96.dp), contentScale = ContentScale.Fit)
                            else Text(title, color = playerInk, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                            CircularProgressIndicator(Modifier.size(22.dp), color = playerInk, strokeWidth = 2.dp)
                        }
                        Text(heading, color = playerInk, style = MaterialTheme.typography.titleLarge)
                        Text(description, color = playerQuiet, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        if (error != null) sources?.retry?.let { retry ->
                            ViewerAction(style = ViewerActionStyle.Text, onClick = retry, enabled = !sources.busy,
                                modifier = if (sources.busy) Modifier else Modifier.pointerHoverIcon(PointerIcon.Hand)) {
                                Text("إعادة محاولة المصدر", color = playerInk)
                            }
                        }
                        if (error != null) ViewerAction(style = ViewerActionStyle.Text, onClick = if (sources != null) openSources else back,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) {
                            Text(if (sources != null) "جرّب مصدرًا آخر" else "العودة", color = playerAccent)
                        }
                    }
                }
            }
            AnimatedVisibility(panel != null && panel != PlayerPanel.Episodes, enter = fadeIn(tween(160)), exit = fadeOut(tween(180))) {
                Box(Modifier.fillMaxSize().background(if (narrowSheet) Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = .35f)),
                ) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .42f))))
                    .focusProperties { canFocus = false }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = dismiss))
            }
            AnimatedVisibility(
                visible = panel != null && panel != PlayerPanel.Episodes, modifier = Modifier.align(if (narrowSheet) Alignment.BottomCenter else AbsoluteAlignment.CenterRight),
                enter = (if (narrowSheet) slideInVertically(tween(ViewerSurfaceTokens.enterMillis)) { it }
                    else slideInHorizontally(tween(ViewerSurfaceTokens.enterMillis)) { it }) + fadeIn(tween(150)),
                exit = (if (narrowSheet) slideOutVertically(tween(ViewerSurfaceTokens.exitMillis)) { it }
                    else slideOutHorizontally(tween(ViewerSurfaceTokens.exitMillis)) { it }) + fadeOut(tween(150)),
            ) {
                val active = panel?.takeUnless { it == PlayerPanel.Episodes } ?: lastPanel
                Surface(
                    Modifier.width(panelWidth).then(if (narrowSheet || compactPanel) Modifier.heightIn(max = maxHeight * .82f) else Modifier.fillMaxHeight()),
                    shape = RoundedCornerShape(if (narrowSheet || compactPanel) ViewerSurfaceTokens.panelRadius else 0.dp),
                    color = playerPanelColor.copy(alpha = .97f),
                    border = BorderStroke(1.dp, viewerLine),
                ) {
                    val panelInset = if (compact) 15.dp else 22.dp
                    val discussionPanel = active == PlayerPanel.Discussion
                    val headerInset = if (discussionPanel) Modifier.padding(horizontal = panelInset) else Modifier
                    Column(Modifier.then(if (discussionPanel) Modifier.padding(top = panelInset) else Modifier.padding(panelInset))
                        .focusGroup(), verticalArrangement = Arrangement.spacedBy(if (discussionPanel) 6.dp else 14.dp)) {
                        Row(headerInset, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(active.label, Modifier.weight(1f), color = playerInk, style = MaterialTheme.typography.headlineSmall)
                            if (active == PlayerPanel.Sources && sources != null) {
                                ViewerAction(style = ViewerActionStyle.Text, onClick = { sources.load(true) }, enabled = !sources.busy,
                                    modifier = if (sources.busy) Modifier else Modifier.pointerHoverIcon(PointerIcon.Hand)) {
                                    Text("تحديث", color = playerAccent)
                                }
                            }
                            PlayerAction("إغلاق", PlayerGlyph.Close, dismiss, modifier = Modifier.focusRequester(panelFocus))
                        }
                        LaunchedEffect(active) { panelFocus.requestFocus() }
                        if (active in listOf(PlayerPanel.Sources, PlayerPanel.Captions, PlayerPanel.Discussion)) {
                            val context = listOfNotNull(episodeContext, detail).joinToString(" · ").takeIf(String::isNotBlank)
                            Text(context?.let { "⁨$title⁩ · ⁨$it⁩" } ?: "⁨$title⁩", headerInset, style = MaterialTheme.typography.bodyMedium, color = playerQuiet)
                        }
                        if (!discussionPanel) ViewerDivider()
                        if (active == PlayerPanel.Captions && changeCaptionStyle != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DesignAction("المسارات", { captionAppearance = false }, size = ActionSize.Small,
                                    tone = ActionTone.Outline, selected = !captionAppearance)
                                DesignAction("المظهر والمزامنة", { captionAppearance = true }, size = ActionSize.Small,
                                    tone = ActionTone.Outline, selected = captionAppearance)
                            }
                        }
                        if (active == PlayerPanel.Sources && sources != null) {
                            val current = sources.choices.find { it.id == sources.selectedId }
                            if (current != null) SourceResultCard(current, active = true, status = "قيد التشغيل", playing = true, onPlay = null)
                            else PlaybackSourceCard(PlaybackSourceFace(sources.label, "المصدر الحالي", label = "قيد التشغيل"), active = true)
                        }
                        val listState = key(active, captionAppearance) { rememberLazyListState() }
                        if (active == PlayerPanel.Discussion && discussion != null) {
                            discussion(Modifier.weight(1f))
                        } else LazyColumn(Modifier.weight(1f, fill = false), state = listState, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            if (active == PlayerPanel.Speed && changeSpeed != null) {
                                for (rate in listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0)) item {
                                    PanelRow("⁦${rate.toString().removeSuffix(".0")}×⁩", "السرعة الأصلية".takeIf { rate == 1.0 }, speed == rate) {
                                        changeSpeed(rate)
                                        dismiss()
                                    }
                                }
                            } else if (active == PlayerPanel.Info) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("⁨$title⁩", color = playerInk, style = MaterialTheme.typography.titleLarge)
                                        listOfNotNull(episodeContext, detail).joinToString(" · ").takeIf(String::isNotBlank)?.let {
                                            Text(it, color = playerQuiet, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                                item { PanelRow("المصدر", sourceLabel, false, null) }
                                if (status.duration > 0) item { PanelRow("المدة", "⁦${videoTime(status.duration)}⁩", false, null) }
                                summary?.takeIf(String::isNotBlank)?.let { text -> item { Text(text, color = playerQuiet, style = MaterialTheme.typography.bodyMedium) } }
                                item { PanelRow(if (showTechnical) "إخفاء التفاصيل التقنية" else "التفاصيل التقنية", null, false) { showTechnical = !showTechnical } }
                                if (showTechnical) {
                                    videoInfo?.let { info -> item { PanelRow("الفيديو", info, false, null) } }
                                    for ((heading, track) in listOf("الصوت" to tracks.find { !it.subtitle && it.active },
                                        "الترجمة" to tracks.find { it.subtitle && it.active })) item {
                                        PanelRow(heading, track?.let {
                                            listOfNotNull(trackLabel(it), it.codec.uppercase().takeIf(String::isNotBlank)).joinToString(" · ")
                                        } ?: "غير محدد", false, null)
                                    }
                                }
                            } else if (active == PlayerPanel.Sources && sources != null) {
                                sources.playLinked?.let { play ->
                                    item {
                                        PlaybackSourceCard(PlaybackSourceFace("ملف مكتبة المنزل", "متاح لهذا الإصدار"),
                                            onPlay = play.takeUnless { sources.busy })
                                    }
                                }
                                val alternatives = sources.choices.filter { it.id != sources.selectedId }
                                if (sources.busy) item { SourceNotice("جارٍ تحميل المصادر…", busy = true) }
                                sources.error?.let { message -> item { SourceNotice(message, error = true) } }
                                if (sources.partial) item { SourceNotice("بعض المزوّدين غير متاحين. يمكنك استخدام المصادر المتوفرة.") }
                                if (!sources.busy && sources.error == null && alternatives.isEmpty() && sources.playLinked == null) {
                                    item { SourceNotice("لا توجد مصادر بديلة.") }
                                }
                                val results = sourceFilters.apply(alternatives)
                                if (alternatives.isNotEmpty()) {
                                    item { TorrentFilterBar(alternatives, sourceFilters, compact = true) { sourceFilters = it } }
                                    if (results.isEmpty()) item { SourceNotice("لا توجد مصادر تطابق التصفية.") }
                                }
                                torrentSourceRows(results, sourceFilters) { choice ->
                                    SourceResultCard(choice, active = false, status = null,
                                        onPlay = if (sources.busy) null else ({ sources.play(choice.id) }))
                                }
                            } else if (active == PlayerPanel.Captions && captionAppearance && changeCaptionStyle != null) {
                                item { CaptionStyleControls(captionStyle, tracks.firstOrNull { it.subtitle && it.active }, changeCaptionStyle) }
                            } else if (active == PlayerPanel.Audio || active == PlayerPanel.Captions) {
                                val subtitle = active == PlayerPanel.Captions
                                val available = tracks.filter { it.subtitle == subtitle }
                                if (!subtitle && changeVolume != null) item {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        PlayerAction(if (volume == 0f) "استعادة الصوت" else "كتم الصوت", PlayerGlyph.Volume, {
                                            if (volume == 0f) changeVolume(beforeMute)
                                            else { beforeMute = volume; changeVolume(0f) }
                                        }, enabled = ready)
                                        VolumeSlider(volume, changeVolume, Modifier.weight(1f), enabled = ready)
                                    }
                                }
                                if (subtitle) item {
                                    PanelRow("إيقاف الترجمة", null, available.none { it.active }) {
                                        selectTrack(true, 0)
                                    }
                                }
                                if (subtitle && subtitleSources != null) item { subtitleSources() }
                                val groups = available.groupBy(::trackLabel)
                                val filtered = captionLanguage?.takeIf(groups::containsKey)
                                if (subtitle && groups.size > 1) item {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        DesignAction("الكل", { captionLanguage = null }, size = ActionSize.Small,
                                            tone = ActionTone.Outline, selected = filtered == null)
                                        groups.forEach { (language, group) ->
                                            DesignAction("${trackFlag(group.first())} $language · ${group.size}", { captionLanguage = language },
                                                size = ActionSize.Small, tone = ActionTone.Outline, selected = filtered == language)
                                        }
                                    }
                                }
                                for ((language, group) in groups) {
                                    if (subtitle && filtered != null && filtered != language) continue
                                    for ((index, track) in group.withIndex()) item(key = "${track.subtitle}-${track.id}") {
                                        val codec = track.codec.takeIf(String::isNotBlank)?.uppercase()
                                        val label = "${trackFlag(track)} $language"
                                        PanelRow(if (group.size == 1) label else "$label · ${index + 1}",
                                            listOfNotNull(if (track.external) "ملف ترجمة" else "مدمج", codec).joinToString(" · "), track.active) {
                                            selectTrack(subtitle, track.id)
                                        }
                                    }
                                }
                                if (available.isEmpty()) item {
                                    Text(if (subtitle) "لا توجد ترجمة مدمجة" else "لا توجد مسارات صوتية", color = playerQuiet)
                                }

                            }
                        }
                    }
                }
            }
            if (episodes != null) AnimatedVisibility(
                visible = episodeBrowser, enter = fadeIn(tween(260)), exit = fadeOut(tween(240)),
            ) {
                EpisodeFilmstrip(episodes, title, status, ready && !nativeVideoBehindChrome,
                    onDock = {
                        filmstripDock = it
                        if (it != null) lastFilmstripDock = it
                    },
                    onViewport = { filmstripViewport = it }, dismiss = dismiss)
            }
        }
    }
}

// Keep one video surface and one decoder viewport; only its drawing moves into the card.
@Composable
private fun EpisodeDockVideo(
    browsing: Boolean, dock: Rect?, lastDock: Rect?, viewport: Rect?, video: @Composable () -> Unit,
) {
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val dockProgress by animateFloatAsState(
        if (browsing && lastDock != null) 1f else 0f, tween(360), label = "episode filmstrip video",
    )
    val root = bounds
    val target = lastDock
    val progress = dockProgress
    val frame = if (root != null && target != null && progress > 0f) {
        lerp(Rect(Offset.Zero, root.size), target.translate(-root.topLeft), progress)
    } else null
    val raised = frame != null
    val settled = browsing && progress >= .999f
    val window = if (settled && root != null) viewport?.translate(-root.topLeft) else null
    Box(Modifier.fillMaxSize().onGloballyPositioned { bounds = it.playerBounds() }
        .zIndex(if (raised) 1f else 0f)
        .drawWithContent drawing@{
            if (frame == null) {
                drawContent()
            } else if (!settled || dock != null) {
                val clip = if (window == null) frame else frame.intersect(window)
                if (clip.width > 0f && clip.height > 0f) {
                    val radius = CornerRadius(8.dp.toPx() * progress)
                    val mask = Path().apply { addRoundRect(RoundRect(frame, radius)) }
                    clipRect(clip.left, clip.top, clip.right, clip.bottom) {
                        clipPath(mask) {
                            drawRect(Color.Black, topLeft = frame.topLeft, size = frame.size)
                            this@drawing.drawContent()
                        }
                    }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            if (frame != null && size.width > 0f && size.height > 0f) {
                val fit = minOf(frame.width / size.width, frame.height / size.height)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = fit
                scaleY = fit
                translationX = frame.center.x - size.width * fit / 2f
                translationY = frame.center.y - size.height * fit / 2f
            } else {
                scaleX = 1f
                scaleY = 1f
                translationX = 0f
                translationY = 0f
            }
        }) { video() }
    }
}

@Composable
private fun PanelRow(title: String, description: String?, active: Boolean, onClick: (() -> Unit)?) {
    val design = Design.current
    val shape = design.shape(SurfaceKind.Control)
    val accent = design.colors.accent
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val keyboardFocus = focused && LocalViewerKeyboardNavigation.current
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (active) accent.copy(alpha = .16f) else playerInk.copy(alpha = .035f))
            .border(1.dp, if (active || keyboardFocus) accent else playerInk.copy(alpha = .08f), shape)
            .then(if (onClick != null) Modifier.pointerHoverIcon(PointerIcon.Hand)
                .clickable(interaction, null, role = Role.Button, onClick = onClick) else Modifier)
            .semantics { selected = active }.padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("⁨$title⁩", color = playerInk, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (description != null) Text(description, color = playerQuiet, style = MaterialTheme.typography.bodySmall)
        }
        if (active) ViewerIcon(ViewerGlyph.Check, accent)
    }
}

@Composable
private fun CaptionStyleControls(
    style: PlayerCaptionStyle,
    track: PlayerTrack?,
    change: (PlayerCaptionStyle) -> Unit,
) {
    val textStyle = track == null || track.codec.lowercase() in setOf("subrip", "srt", "webvtt", "mov_text", "text", "ttml")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ViewerDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("خيارات الترجمة", Modifier.weight(1f), color = playerInk, style = MaterialTheme.typography.titleMedium)
            ViewerAction(style = ViewerActionStyle.Text, onClick = { change(PlayerCaptionStyle()) }, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) {
                Text("إعادة الضبط", color = playerInk)
            }
        }
        CaptionAdjustment("المزامنة", "⁦${style.delayMs} ms⁩",
            { change(style.copy(delayMs = (style.delayMs - 100).coerceAtLeast(-5_000))) },
            { change(style.copy(delayMs = (style.delayMs + 100).coerceAtMost(5_000))) })
        if (textStyle) {
            CaptionAdjustment("حجم النص", "⁦${style.size}⁩",
                { change(style.copy(size = (style.size - 4).coerceAtLeast(24))) },
                { change(style.copy(size = (style.size + 4).coerceAtMost(80))) })
            CaptionPalette("لون النص", style.color) { change(style.copy(color = it)) }
            CaptionAdjustment("عتامة النص", "⁦${style.textOpacity}%⁩",
                { change(style.copy(textOpacity = (style.textOpacity - 10).coerceAtLeast(10))) },
                { change(style.copy(textOpacity = (style.textOpacity + 10).coerceAtMost(100))) })
            CaptionPalette("لون الخلفية", style.background) { change(style.copy(background = it, backgroundOpacity = style.backgroundOpacity.takeIf { opacity -> opacity > 0 } ?: 60)) }
            CaptionAdjustment("عتامة الخلفية", "⁦${style.backgroundOpacity}%⁩",
                { change(style.copy(backgroundOpacity = (style.backgroundOpacity - 10).coerceAtLeast(0))) },
                { change(style.copy(backgroundOpacity = (style.backgroundOpacity + 10).coerceAtMost(100))) })
            CaptionAdjustment("موضع الترجمة", "⁦${style.position}%⁩",
                { change(style.copy(position = (style.position - 5).coerceAtLeast(0))) },
                { change(style.copy(position = (style.position + 5).coerceAtMost(100))) })
            CaptionAdjustment("سُمك الحدّ", "⁦${style.outline}⁩",
                { change(style.copy(outline = (style.outline - 1).coerceAtLeast(0))) },
                { change(style.copy(outline = (style.outline + 1).coerceAtMost(8))) })
            PanelRow("خط عريض", null, style.bold) { change(style.copy(bold = !style.bold)) }
        } else {
            Text("تُحفظ هيئة الترجمة الأصلية للمسارات المصمّمة والصورية.", color = playerQuiet,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CaptionPalette(label: String, selectedColor: CaptionColor, choose: (CaptionColor) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = playerInk, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (color in CaptionColor.entries) {
                val active = color == selectedColor
                Box(Modifier.size(42.dp).clip(CircleShape)
                    .clickable(role = Role.RadioButton) { choose(color) }
                    .semantics { contentDescription = "$label: ${color.label}"; selected = active },
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(28.dp).background(Color(color.rgb or 0xFF000000.toInt()), CircleShape)
                        .border(if (active) 2.dp else 1.dp, if (active) Design.current.colors.accent else playerQuiet, CircleShape))
                }
            }
        }
    }
}

private fun trackFlag(track: PlayerTrack): String {
    val tag = track.language.lowercase().replace('_', '-')
    val base = when (tag.substringBefore('-')) {
        "ara" -> "ar"; "eng" -> "en"; "jpn" -> "ja"; "fra", "fre" -> "fr"; "spa" -> "es"
        "kor" -> "ko"; "deu", "ger" -> "de"; "ita" -> "it"; "zho", "chi", "cmn" -> "zh"
        "por" -> "pt"; "rus" -> "ru"; "hin" -> "hi"
        else -> tag.substringBefore('-')
    }
    return contextLanguageFlag(base + tag.removePrefix(tag.substringBefore('-')))
}

@Composable
private fun CaptionAdjustment(label: String, value: String, decrease: () -> Unit, increase: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = playerInk)
        ViewerAction(style = ViewerActionStyle.Text, onClick = decrease, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
            .semantics { contentDescription = "تقليل $label" }) {
            Text("−", color = playerInk)
        }
        Text(value, color = playerInk)
        ViewerAction(style = ViewerActionStyle.Text, onClick = increase, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
            .semantics { contentDescription = "زيادة $label" }) {
            Text("+", color = playerInk)
        }
    }
}

internal fun trackLabel(track: PlayerTrack): String {
    val language = when (track.language.lowercase().substringBefore('-')) {
        "ar", "ara" -> "العربية"
        "en", "eng" -> "الإنجليزية"
        "ja", "jpn" -> "اليابانية"
        "fr", "fra", "fre" -> "الفرنسية"
        "es", "spa" -> "الإسبانية"
        "ko", "kor" -> "الكورية"
        "de", "deu", "ger" -> "الألمانية"
        "it", "ita" -> "الإيطالية"
        "zh", "zho", "chi", "cmn" -> "الصينية"
        "pt", "por" -> "البرتغالية"
        "ru", "rus" -> "الروسية"
        "hi", "hin" -> "الهندية"
        "", "und" -> "لغة غير معروفة"
        else -> "⁦${track.language}⁩"
    }
    return language
}
