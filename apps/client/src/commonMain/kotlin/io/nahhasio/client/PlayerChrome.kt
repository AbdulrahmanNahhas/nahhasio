package io.nahhasio.client

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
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
import androidx.compose.ui.unit.sp
import io.nahhasio.client.api.model.TorrentSourceChoice
import kotlinx.coroutines.delay

internal data class PlayerStatus(
    val position: Double = 0.0,
    val duration: Double = 0.0,
    val paused: Boolean = false,
    val buffered: Double = 0.0,
    val buffering: Boolean = false,
)

internal data class PlayerTrack(val subtitle: Boolean, val id: Int, val language: String, val active: Boolean)

private val ink = Color(0xFFF9F8FF)
private val quiet = Color(0xFFC9C6D0)
private val accent = Color(0xFFAAA2FF)
private val panelColor = Color(0xFF17171A)
private val chromeSurface = Color(0xAA18181D)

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
)

private enum class PlayerPanel(val label: String) {
    Episodes("الحلقات"), Sources("المصادر"), Audio("الصوت"), Captions("الترجمة"),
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
    error: String?,
    back: () -> Unit,
    fullscreenToggle: () -> Unit,
    pause: () -> Unit,
    skip: (forward: Boolean) -> Unit,
    seek: (Double) -> Unit,
    selectTrack: (subtitle: Boolean, id: Int) -> Unit,
    sources: PlayerSources?,
    nextEpisode: (() -> Unit)?,
    controlsVisible: (Boolean) -> Unit,
    episodes: PlayerEpisodes? = null,
    progressNotice: String? = null,
    video: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    var focused by remember { mutableStateOf(false) }
    val controlsInteraction = remember { MutableInteractionSource() }
    val hovering by controlsInteraction.collectIsHoveredAsState()
    var panel by remember { mutableStateOf<PlayerPanel?>(null) }
    var lastPanel by remember { mutableStateOf(PlayerPanel.Sources) }
    LaunchedEffect(panel) { panel?.let { lastPanel = it } }
    var drag by remember { mutableStateOf<Float?>(null) }
    val playerFocus = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val show: () -> Unit = { visible = true; activity++ }
    LaunchedEffect(progressNotice) { if (progressNotice != null) show() }
    val dismiss: () -> Unit = {
        panel = null
        playerFocus.requestFocus()
        show()
    }
    val openSources: () -> Unit = {
        sources?.load?.invoke(false)
        panel = PlayerPanel.Sources
    }
    val pinned = !ready || reconnecting || status.paused || status.buffering || error != null ||
        panel != null || drag != null || focused || hovering
    var seekFeedback by remember { mutableStateOf<Boolean?>(null) }
    var seeks by remember { mutableIntStateOf(0) }
    LaunchedEffect(seeks) {
        if (seeks > 0) {
            delay(650)
            seekFeedback = null
        }
    }
    val surfaceTap by rememberUpdatedState<() -> Unit>({
        if (pinned || !visible) show() else visible = false
    })
    val surfaceSeek by rememberUpdatedState<(Boolean) -> Unit>({ forward ->
        if (ready && !reconnecting && error == null) {
            skip(forward)
            seekFeedback = forward
            seeks++
        }
    })
    val showChrome = (visible || pinned) && panel == null
    LaunchedEffect(showChrome, ready) { if (ready) controlsVisible(showChrome) }
    LaunchedEffect(playerFocus) { playerFocus.requestFocus() }
    LaunchedEffect(activity, pinned) {
        if (pinned) visible = true else {
            delay(3_200)
            visible = false
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Move && event.changes.none { it.pressed }) show()
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false
                else {
                    show()
                    when (event.key) {
                        Key.Escape -> if (panel != null) { dismiss(); true } else false
                        Key.F11 -> { fullscreenToggle(); true }
                        Key.Spacebar -> if (!focused && panel == null && ready) { pause(); true } else false
                        Key.DirectionLeft -> if (!focused && panel == null && ready) { skip(false); true } else false
                        Key.DirectionRight -> if (!focused && panel == null && ready) { skip(true); true } else false
                        else -> false
                    }
                }
            }
            .focusRequester(playerFocus).focusable(),
    ) {
        val compact = maxWidth < 590.dp || maxHeight < 410.dp
        val inset = if (compact) 14.dp else if (fullscreen) 36.dp else 26.dp
        val panelWidth = maxWidth.coerceAtMost(420.dp)
        val panelDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
        video()
        Box(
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
        AnimatedVisibility(
            visible = showChrome, modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(110)), exit = fadeOut(tween(270)),
        ) {
            Box(Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }.focusGroup()) {
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color(0xE8000000), Color.Transparent)))
                        .padding(start = inset, end = inset, top = if (compact) 13.dp else 20.dp, bottom = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Action("العودة", PlayerGlyph.Back, back)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val size = if (compact) 17.sp else 23.sp
                        Text("⁨$title⁩", color = ink, style = MaterialTheme.typography.titleLarge.copy(fontSize = size),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        detail?.let { Text("⁨$it⁩", color = quiet, style = MaterialTheme.typography.labelLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Action(if (fullscreen) "خروج من ملء الشاشة" else "ملء الشاشة",
                        if (fullscreen) PlayerGlyph.Minimize else PlayerGlyph.Fullscreen, fullscreenToggle)
                }
                if (ready && !status.buffering && !reconnecting && error == null && panel == null && seekFeedback == null) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Action("الرجوع عشر ثوانٍ", PlayerGlyph.Rewind, { skip(false) })
                            Action(if (status.paused) "متابعة" else "إيقاف مؤقت",
                                if (status.paused) PlayerGlyph.Play else PlayerGlyph.Pause, pause, main = true)
                            Action("التقديم عشر ثوانٍ", PlayerGlyph.Forward, { skip(true) })
                        }
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .hoverable(controlsInteraction)
                        .background(Brush.verticalGradient(0f to Color.Transparent, .42f to Color(0xB9000000), 1f to Color(0xF2000000)))
                        .padding(start = inset, end = inset, top = if (compact) 12.dp else 36.dp, bottom = if (compact) 10.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 7.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.weight(1f)) {
                            Surface(shape = CircleShape, color = Color(0xAE26262B)) {
                                Text("⁨$sourceLabel⁩", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (status.duration > 0) {
                            val current = drag?.let { it * status.duration } ?: status.position
                            Text("⁦${videoTime(current)} / ${videoTime(status.duration)}⁩", color = ink,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                        }
                    }
                    if (status.duration > 0) {
                        Timeline(status, drag, { drag = it }, {
                            drag?.let { seek(it.toDouble() * status.duration) }
                            drag = null
                            show()
                        })
                    }
                    FlowRow(Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (nextEpisode != null) Action("الحلقة التالية", PlayerGlyph.Next, nextEpisode, showLabel = !compact)
                        if (episodes != null) Action("الحلقات", PlayerGlyph.Episodes, { panel = PlayerPanel.Episodes }, showLabel = !compact)
                        if (sources != null) Action("المصادر", PlayerGlyph.Sources, openSources, showLabel = !compact)
                        if (tracks.any { !it.subtitle }) Action("الصوت", PlayerGlyph.Audio, { panel = PlayerPanel.Audio }, showLabel = !compact)
                        if (tracks.any { it.subtitle }) Action("الترجمة", PlayerGlyph.Captions, { panel = PlayerPanel.Captions }, showLabel = !compact)
                    }
                    progressNotice?.let {
                        Text(it, color = Color(0xFFFFC2BE), style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
            }
        }
        seekFeedback?.takeIf { panel == null && ready && !reconnecting && error == null }?.let { forward ->
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Surface(Modifier.align(if (forward) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = inset),
                    shape = CircleShape, color = chromeSurface) {
                    Text(if (forward) "⁦+10 s⁩" else "⁦−10 s⁩", Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = ink)
                }
            }
        }
        val bufferingVideo = ready && status.buffering && !reconnecting && error == null
        if (panel == null && bufferingVideo) {
            Surface(Modifier.align(Alignment.Center), shape = CircleShape, color = chromeSurface) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = accent, strokeWidth = 2.dp)
                    Text("تخزين مؤقت…", color = ink, style = MaterialTheme.typography.labelLarge)
                }
            }
        } else if (panel == null && (error != null || !ready || reconnecting)) {
            val heading = when {
                error != null -> "تعذّر التشغيل"
                reconnecting -> "إعادة الاتصال"
                else -> "فتح الفيديو"
            }
            val description = error ?: when {
                reconnecting -> "نحاول استعادة الاتصال بالخادم."
                status.buffering -> "ننتظر بيانات كافية لعرض أول صورة."
                else -> "جارٍ تجهيز الفيديو للتشغيل."
            }
            Surface(
                Modifier.align(Alignment.Center).padding(horizontal = inset).widthIn(max = 360.dp),
                shape = RoundedCornerShape(24.dp), color = Color(0xEF15151B), border = BorderStroke(1.dp, viewerLine),
            ) {
                Column(Modifier.padding(20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (error == null) CircularProgressIndicator(Modifier.size(24.dp), color = accent, strokeWidth = 2.dp)
                    Text(heading, color = ink, style = MaterialTheme.typography.titleLarge)
                    Text(description, color = quiet, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    if (error != null) TextButton(onClick = if (sources != null) openSources else back) {
                        Text(if (sources != null) "جرّب مصدرًا آخر" else "العودة", color = accent)
                    }
                }
            }
        }
        AnimatedVisibility(panel != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(180))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .46f)).focusProperties { canFocus = false }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = dismiss))
        }
        AnimatedVisibility(
            visible = panel != null, modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(tween(240)) { it * panelDirection } + fadeIn(tween(150)),
            exit = slideOutHorizontally(tween(190)) { it * panelDirection } + fadeOut(tween(150)),
        ) {
            val active = panel ?: lastPanel
            Surface(
                Modifier.width(panelWidth).fillMaxHeight(),
                shape = RoundedCornerShape(topStart = if (compact) 0.dp else 24.dp, bottomStart = if (compact) 0.dp else 24.dp),
                color = panelColor, border = BorderStroke(1.dp, viewerLine),
            ) {
                Column(Modifier.padding(if (compact) 15.dp else 22.dp).focusGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(active.label, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.headlineSmall)
                        if (active == PlayerPanel.Sources && sources != null) {
                            TextButton(onClick = { sources.load(true) }, enabled = !sources.busy) { Text("تحديث", color = accent) }
                        }
                        Action("إغلاق", PlayerGlyph.Close, dismiss, modifier = Modifier.focusRequester(panelFocus))
                    }
                    LaunchedEffect(active) { panelFocus.requestFocus() }
                    val context = if (active == PlayerPanel.Episodes) episodes?.release else detail
                    Text(context?.let { "⁨$title⁩ · ⁨$it⁩" } ?: "⁨$title⁩", style = MaterialTheme.typography.bodyMedium, color = quiet)
                    HorizontalDivider(color = viewerLine)
                    val listState = key(active, episodes?.selectedIndex) {
                        rememberLazyListState(
                            initialFirstVisibleItemIndex = if (active == PlayerPanel.Episodes) episodes?.selectedIndex ?: 0 else 0,
                        )
                    }
                    LazyColumn(Modifier.weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        if (active == PlayerPanel.Episodes) {
                            episodes?.content?.invoke(this, dismiss)
                        } else if (active == PlayerPanel.Sources && sources != null) {
                            item { PanelRow(sources.label, "المصدر الحالي", true, null) }
                            sources.playLinked?.let { play ->
                                item { PanelRow("مكتبة المنزل", "الملف المسجّل لهذا الإصدار", false, play.takeUnless { sources.busy }) }
                            }
                            if (sources.busy) item { Text("جارٍ تحميل المصادر…", color = quiet, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                            sources.error?.let { message -> item { Text(message, color = Color(0xFFFFAAA8)) } }
                            if (sources.partial) item { Text("بعض المزوّدين غير متاحين.", color = quiet) }
                            if (!sources.busy && sources.error == null && sources.choices.isEmpty()) {
                                item { Text("لا توجد مصادر بديلة.", color = quiet) }
                            }
                            for (choice in sources.choices.filter { it.id != sources.selectedId }) {
                                item(key = choice.id) {
                                    PanelRow(choice.provider, choice.playbackFacts().ifBlank { "مصدر تورنت" }, false,
                                        if (sources.busy) null else ({ sources.play(choice.id) }))
                                }
                            }
                        } else {
                            val subtitle = active == PlayerPanel.Captions
                            val available = tracks.filter { it.subtitle == subtitle }
                            if (subtitle) item {
                                PanelRow("إيقاف الترجمة", null, available.none { it.active }) {
                                    selectTrack(true, 0)
                                    dismiss()
                                }
                            }
                            for (track in available) item(key = track.id) {
                                PanelRow(trackLabel(track), "المسار ⁦${track.id}⁩", track.active) {
                                    selectTrack(subtitle, track.id)
                                    dismiss()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun TorrentSourceChoice.playbackFacts(): String = listOfNotNull(
    resolution?.let { "⁦${it}p⁩" },
    codec?.let { "⁦$it⁩" },
    "HDR".takeIf { hdr },
    seeders?.let { "مُشاركون حسب المزوّد: ⁦$it⁩" },
).joinToString(" · ")

@Composable
private fun PanelRow(title: String, description: String?, active: Boolean, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(15.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (active) Color(0xFF2C2741) else Color(0xFF232326))
            .border(1.dp, if (active) accent.copy(alpha = .55f) else viewerLine, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics { selected = active }.padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("⁨$title⁩", color = ink, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (description != null) Text(description, color = quiet, style = MaterialTheme.typography.bodySmall)
        }
        if (active) ViewerIcon(ViewerGlyph.Check, accent)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun Timeline(status: PlayerStatus, drag: Float?, change: (Float) -> Unit, finish: () -> Unit) {
    val played = drag ?: (status.position / status.duration).toFloat().coerceIn(0f, 1f)
    val buffered = (status.buffered / status.duration).toFloat().coerceIn(0f, 1f)
    val interactive = remember { MutableInteractionSource() }
    val hovered by interactive.collectIsHoveredAsState()
    val focused by interactive.collectIsFocusedAsState()
    val active = hovered || focused || drag != null
    val thumbSize by animateDpAsState(if (active) 16.dp else 10.dp, tween(140))
    val trackHeight by animateDpAsState(if (active) 7.dp else 4.dp, tween(140))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Slider(
            value = played, onValueChange = change, onValueChangeFinished = finish,
            interactionSource = interactive,
            modifier = Modifier.fillMaxWidth().height(36.dp).hoverable(interactive).semantics { contentDescription = "موضع التشغيل" },
            thumb = {
                Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(thumbSize).background(ink, CircleShape))
                }
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(trackHeight)) {
                    val corner = CornerRadius(size.height / 2)
                    drawRoundRect(ink.copy(alpha = 0.23f), cornerRadius = corner)
                    if (buffered > 0) drawRoundRect(ink.copy(alpha = 0.55f), size = Size(size.width * buffered, size.height), cornerRadius = corner)
                    if (played > 0) drawRoundRect(accent, size = Size(size.width * played, size.height), cornerRadius = corner)
                }
            },
        )
    }
}

private fun videoTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total / 60 % 60).toString().padStart(if (hours > 0) 2 else 1, '0')
    val rest = (total % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:$minutes:$rest" else "$minutes:$rest"
}

private fun trackLabel(track: PlayerTrack): String {
    val language = when (track.language.lowercase().substringBefore('-')) {
        "ar", "ara" -> "العربية"
        "en", "eng" -> "الإنجليزية"
        "", "und" -> "لغة غير معروفة"
        else -> "⁦${track.language}⁩"
    }
    return language
}

private enum class PlayerGlyph { Back, Fullscreen, Minimize, Play, Pause, Rewind, Forward, Next, Episodes, Sources, Audio, Captions, Close }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Action(
    label: String,
    glyph: PlayerGlyph,
    action: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    main: Boolean = false,
    showLabel: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val color = (if (main) Color(0xFF171329) else ink).copy(alpha = if (enabled) 1f else .5f)
    val shape = CircleShape
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState(),
    ) {
        Row(
            modifier.height(if (main) 56.dp else 48.dp).then(if (showLabel) Modifier else Modifier.width(if (main) 56.dp else 48.dp))
                .clip(shape).background(when {
                    main -> if (hovered || focused) Color.White else accent
                    hovered || focused -> Color(0xBB4B4A52)
                    else -> chromeSurface
                }).then(if (focused) Modifier.border(1.dp, ink, shape) else Modifier)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = action)
                .semantics { if (!showLabel) contentDescription = label }
                .padding(horizontal = if (showLabel) 12.dp else 0.dp),
            horizontalArrangement = if (showLabel) Arrangement.spacedBy(7.dp) else Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(20.dp)) {
                fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                    drawLine(color, Offset(size.width * x1, size.height * y1), Offset(size.width * x2, size.height * y2),
                        strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                when (glyph) {
                    PlayerGlyph.Back -> {
                        line(.15f, .5f, .82f, .5f)
                        line(.82f, .5f, .53f, .22f)
                        line(.82f, .5f, .53f, .78f)
                    }
                    PlayerGlyph.Pause -> {
                        line(.35f, .2f, .35f, .8f)
                        line(.65f, .2f, .65f, .8f)
                    }
                    PlayerGlyph.Play -> drawPath(
                        Path().apply {
                            moveTo(size.width * .32f, size.height * .15f)
                            lineTo(size.width * .84f, size.height * .5f)
                            lineTo(size.width * .32f, size.height * .85f)
                            close()
                        }, color,
                    )
                    PlayerGlyph.Rewind, PlayerGlyph.Forward -> {
                        val flip = glyph == PlayerGlyph.Forward
                        fun x(value: Float) = if (flip) 1 - value else value
                        drawArc(color, if (flip) -130f else -50f, if (flip) -270f else 270f, false,
                            Offset(size.width * .15f, size.height * .18f), Size(size.width * .7f, size.height * .7f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx(), cap = StrokeCap.Round))
                        line(x(.21f), .14f, x(.21f), .38f)
                        line(x(.21f), .38f, x(.43f), .38f)
                        line(.42f, .52f, .42f, .71f)
                        line(.57f, .52f, .66f, .52f); line(.66f, .52f, .66f, .71f)
                        line(.66f, .71f, .57f, .71f); line(.57f, .71f, .57f, .52f)
                    }
                    PlayerGlyph.Next -> {
                        line(.71f, .22f, .71f, .78f); line(.28f, .22f, .28f, .78f)
                        line(.28f, .22f, .67f, .5f); line(.67f, .5f, .28f, .78f)
                    }
                    PlayerGlyph.Episodes -> {
                        for (y in listOf(.24f, .50f, .76f)) {
                            line(.12f, y, .20f, y); line(.36f, y, .87f, y)
                        }
                    }
                    PlayerGlyph.Sources -> {
                        for (step in listOf(0f, .19f, .37f)) {
                            if (step == 0f) {
                                line(.12f, .30f, .5f, .12f); line(.5f, .12f, .88f, .30f)
                            }
                            line(.12f, .30f + step, .5f, .50f + step); line(.5f, .50f + step, .88f, .30f + step)
                        }
                    }
                    PlayerGlyph.Audio -> {
                        for ((x, h) in listOf(.17f to .19f, .34f to .42f, .5f to .72f, .66f to .42f, .83f to .19f)) {
                            line(x, .5f - h / 2, x, .5f + h / 2)
                        }
                    }
                    PlayerGlyph.Captions -> {
                        drawRoundRect(color, Offset(size.width * .09f, size.height * .20f), Size(size.width * .82f, size.height * .6f),
                            CornerRadius(3.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx()))
                        line(.24f, .45f, .44f, .45f); line(.55f, .45f, .75f, .45f)
                        line(.24f, .61f, .61f, .61f); line(.70f, .61f, .76f, .61f)
                    }
                    PlayerGlyph.Close -> { line(.25f, .25f, .75f, .75f); line(.25f, .75f, .75f, .25f) }
                    PlayerGlyph.Fullscreen, PlayerGlyph.Minimize -> {
                        val outer = if (glyph == PlayerGlyph.Fullscreen) .17f else .38f
                        val inner = if (glyph == PlayerGlyph.Fullscreen) .38f else .17f
                        for (x in listOf(false, true)) for (y in listOf(false, true)) {
                            fun mirror(value: Float, flip: Boolean) = if (flip) 1 - value else value
                            val x1 = mirror(outer, x)
                            val y1 = mirror(outer, y)
                            line(x1, y1, mirror(inner, x), y1)
                            line(x1, y1, x1, mirror(inner, y))
                        }
                    }
                }
            }
            if (showLabel) Text(label, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
