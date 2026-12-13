package io.nahhasio.client

import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

import io.nahhasio.client.ui.ViewerField
import io.nahhasio.client.ui.ViewerFieldStyle
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.DesignPanel
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.SurfaceKind
import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.ViewerActionStyle
import io.nahhasio.client.ui.LocalDetailGlass
import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerPill
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Artwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ViewerScreen(
    state: ViewerState,
    model: ViewerViewModel,
    brand: ImageBitmap?,
    decodeImage: (ByteArray) -> ImageBitmap?,
    player: (@Composable (ServerPlayback, Double, (Double, Double) -> Unit, () -> Unit) -> Unit)?,
    pickArtwork: StudioFilePicker? = null,
    onStudioVisibility: (Boolean) -> Unit = {},
) {
    val library = state.library ?: return
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val layout = ViewerLayout(maxWidth, maxHeight)
        if (state.viewerName == null) SignIn(state, library, brand, model, layout)
        else ViewerContents(state, model, decodeImage, player, pickArtwork, onStudioVisibility)
    }
}

@Composable
private fun ViewerContents(
    state: ViewerState,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    player: (@Composable (ServerPlayback, Double, (Double, Double) -> Unit, () -> Unit) -> Unit)?,
    pickArtwork: StudioFilePicker?,
    onStudioVisibility: (Boolean) -> Unit,
) {
    val grid = rememberLazyGridState()
    val searchGrid = rememberLazyGridState()
    val collectionsGrid = rememberLazyGridState()
    val historyGrid = rememberLazyGridState()
    val libraryGrid = rememberLazyGridState()
    val profileGrid = rememberLazyGridState()
    val directoryGrid = rememberLazyGridState()
    val deviceSavedGrid = rememberLazyGridState()
    val serverDownloadsGrid = rememberLazyGridState()
    val deviceDownloadsGrid = rememberLazyGridState()
    val awardsGrid = rememberLazyGridState()
    val clipsGrid = rememberLazyGridState()
    val workClipsGrid = rememberLazyGridState()
    val awardArchiveGrid = rememberLazyGridState()
    // Keep discovery scroll outside the route's content so opening a card doesn't discard it.
    val studiosGrid = rememberLazyGridState()
    val peopleGrid = rememberLazyGridState()
    val episodesGrid = rememberLazyGridState()
    val calendarGrid = rememberLazyGridState()
    var calendarDisplay by remember { mutableStateOf(CalendarDisplay()) }
    val planetsGrid = rememberLazyGridState()
    val entityWorksGrid = rememberLazyGridState()
    LaunchedEffect(state.directory(EntityDirectory.Studios).copy(limit = directoryBatchSize)) { studiosGrid.requestScrollToItem(0) }
    LaunchedEffect(state.directory(EntityDirectory.People).copy(limit = directoryBatchSize)) { peopleGrid.requestScrollToItem(0) }
    LaunchedEffect(state.episodes.query) { episodesGrid.requestScrollToItem(0) }
    val calendarSelection = state.calendar.selection
    LaunchedEffect(calendarSelection.view, calendarSelection.query()) { calendarGrid.requestScrollToItem(0) }
    LaunchedEffect(state.planetQuery) { planetsGrid.requestScrollToItem(0) }
    LaunchedEffect(state.entityWorks?.id, state.entityWorks?.kind, state.entityWorks?.sort, state.entityWorks?.includeHidden) {
        entityWorksGrid.requestScrollToItem(0)
    }
    val discoveryGrid = when (state.destination) {
        ViewerDestination.Episodes -> episodesGrid
        ViewerDestination.Planets -> planetsGrid
        ViewerDestination.Studios -> studiosGrid
        ViewerDestination.People -> peopleGrid
        else -> null
    }
    LaunchedEffect(state.library?.serverId, state.viewerAccountId) { model.loadDeviceCatalog() }
    val homeList = rememberLazyListState()
    var query by remember { mutableStateOf(state.browse.query) }
    var returnFocus by remember { mutableStateOf<String?>(null) }
    var searchReturnFocus by remember { mutableStateOf<String?>(null) }
    val (display, changeDisplay) = rememberDevicePreference(
        settingsKey(state.library, state.viewerAccountId)?.let { "browse-$it" }, BrowseDisplay(), BrowseDisplay.serializer(),
    )
    val searchFocus = remember { FocusRequester() }
    val workList = androidx.compose.runtime.key(state.work?.id) { rememberLazyListState() }
    val releaseList = androidx.compose.runtime.key(state.work?.id) { rememberLazyListState() }
    val episodeList = androidx.compose.runtime.key(state.work?.id, state.work?.installmentId) { rememberLazyListState() }
    var searchRequest by remember { mutableStateOf(0) }
    var handledSearch by remember { mutableStateOf(0) }
    val search: () -> Unit = {
        model.navigate(ViewerDestination.Search)
        searchRequest++
    }
    LaunchedEffect(state.browse.page?.page, state.browse.query, state.browse.options) {
        grid.requestScrollToItem(0)
    }
    if (state.playback != null && player != null) {
        val playback = state.playback
        val workId = state.work?.id
        val discussion: (@Composable () -> Unit)? = workId?.let { id -> { WorkDiscussion(id, state, model, decodeImage) } }
        val subtitles = remember(playback) { model.playerSubtitleContext(playback) }
        CompositionLocalProvider(LocalPlayerDiscussion provides discussion, LocalPlayerSubtitleContext provides subtitles) {
            player(playback, state.playbackStart, { position, duration -> model.reportPlayback(playback, position, duration) }, model::back)
        }
        return
    }
    if (state.offlineOnly) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val layout = ViewerLayout(maxWidth, maxHeight)
            if (state.destination in setOf(ViewerDestination.Downloads, ViewerDestination.DeviceDownloads)) {
                DownloadWorkspace(state, model, layout, deviceDownloadsGrid, decodeImage)
            } else DeviceSavedPage(state, model, layout, deviceSavedGrid, decodeImage)
        }
        return
    }
    var keyboardNavigation by remember { mutableStateOf(false) }
    val navigationFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    var navigationHasFocus by remember { mutableStateOf(false) }
    var contextTarget by remember { mutableStateOf<ContextTarget?>(null) }
    val openContext: ((ContextTarget) -> Unit)? = if (state.viewerIsAdmin) ({ contextTarget = it }) else null
    var studioOpen by remember { mutableStateOf(false) }
    var studioTarget by remember { mutableStateOf<StudioTarget?>(null) }
    val openStudio: ((String?) -> Unit)? = if (state.viewerIsAdmin) ({ id ->
        studioTarget = id?.let(::StudioTarget)
        studioOpen = true
    }) else null
    CardOverlayHost {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press || (event.type == PointerEventType.Move &&
                                event.changes.any { it.type == PointerType.Mouse })) {
                            keyboardNavigation = false
                        }
                    }
                }
            }.onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && when (it.key) {
                    Key.Tab, Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.Menu, Key.F10 -> true
                    else -> false
                }) keyboardNavigation = true
            when {
                it.type != KeyEventType.KeyDown -> false
                it.key == Key.K && (it.isCtrlPressed || it.isMetaPressed) -> {
                    search()
                    true
                }
                it.key == Key.F6 && state.work == null && state.route !is ViewerRoute.Detail &&
                    state.destination !in setOf(ViewerDestination.Settings, ViewerDestination.About) -> {
                    keyboardNavigation = true
                    if (navigationHasFocus) contentFocus.requestFocus() else navigationFocus.requestFocus()
                }
                else -> false
            }
        }) {
            val settingsOpen = state.work == null && state.destination in setOf(ViewerDestination.Settings, ViewerDestination.About)
            val chrome = ViewerLayout(maxWidth, maxHeight).chrome(
                settingsOpen || state.work != null || state.route is ViewerRoute.Detail,
            )
            val bottom = chrome == ViewerChrome.Dock
            val floating = bottom && !Design.current.phantom
            val haze = if (floating) rememberHazeState() else null
            BoxWithConstraints(
                Modifier.fillMaxSize().focusRequester(contentFocus).focusRestorer().focusGroup().padding(
                    start = if (chrome == ViewerChrome.Rail) viewerRailWidth + 1.dp else 0.dp,
                    bottom = if (bottom && !floating) viewerDockHeight else 0.dp,
                ).then(if (haze != null) Modifier.hazeSource(haze) else Modifier),
                contentAlignment = Alignment.TopCenter,
            ) {
                val layout = ViewerLayout(maxWidth, maxHeight)
                CompositionLocalProvider(
                    LocalViewerKeyboardNavigation provides keyboardNavigation,
                    LocalFloatingBarClearance provides if (floating) floatingBarClearance else 0.dp,
                    LocalOpenArtworkStudio provides openStudio,
                    LocalContextEditor provides openContext,
                    LocalOpenEpisodeArtwork provides if (openStudio == null) null else { target ->
                        studioTarget = target
                        studioOpen = true
                    },
                ) {
                    if (state.destination == ViewerDestination.Search && state.work == null) {
                        SearchPage(state, model, layout, searchGrid, decodeImage,
                            searchRequest != handledSearch, { handledSearch = searchRequest },
                            searchReturnFocus, { searchReturnFocus = it })
                    } else if (state.destination == ViewerDestination.DeviceSaved && state.work == null) {
                        DeviceSavedPage(state, model, layout, deviceSavedGrid, decodeImage)
                    } else if (state.personalSection != null && state.work == null) {
                        val personalGrid = when (state.destination) {
                            ViewerDestination.History -> historyGrid
                            else -> collectionsGrid
                        }
                        PersonalLibrary(state, model, layout, personalGrid, decodeImage)
                    } else if (state.work == null && state.destination == ViewerDestination.Directory) {
                        ViewerDirectory(state, model, layout, directoryGrid)
                    } else if (state.work == null && state.destination in setOf(ViewerDestination.Downloads, ViewerDestination.DeviceDownloads, ViewerDestination.ServerDownloads)) {
                        DownloadWorkspace(state, model, layout,
                            if (state.destination == ViewerDestination.ServerDownloads) serverDownloadsGrid else deviceDownloadsGrid, decodeImage)
                    } else if (state.work == null && state.destination == ViewerDestination.Library) {
                        LibraryPage(state, model, layout, libraryGrid, decodeImage, canPlay = player != null)
                    } else if (state.work == null && state.destination in setOf(ViewerDestination.Settings, ViewerDestination.About)) {
                        SettingsPage(state, model, layout, display, changeDisplay)
                    } else if (state.work == null && state.destination == ViewerDestination.Profile) {
                        ProfilePage(state, model, layout, profileGrid, decodeImage)
                    } else if (state.work == null && state.destination == ViewerDestination.Trailers) {
                        val clipGrid = if (state.route is ViewerRoute.Detail) workClipsGrid else clipsGrid
                        ClipsPage(state, model, layout, clipGrid, decodeImage)
                    } else if (state.work == null && state.destination == ViewerDestination.Awards) {
                        AwardsPage(state, model, layout, if (state.route is ViewerRoute.Detail) awardArchiveGrid else awardsGrid, decodeImage)
                    } else {
                        Catalog(state, model, decodeImage, layout, player != null,
                            grid, if (state.route is ViewerRoute.Detail && discoveryGrid != null) entityWorksGrid else discoveryGrid,
                            calendarGrid, calendarDisplay, { calendarDisplay = it },
                            homeList, if (state.work?.showReleases == true) releaseList else workList, episodeList,
                            query, { query = it.take(100) }, searchFocus,
                            returnFocus, { returnFocus = it }, display, changeDisplay)
                    }
                }
            }
            if (chrome != ViewerChrome.Hidden) Box(Modifier.align(if (bottom) Alignment.BottomCenter else Alignment.CenterStart)
                .focusRequester(navigationFocus).onFocusChanged { navigationHasFocus = it.hasFocus }
                .focusRestorer().focusGroup()) {
                val avatar: @Composable (Modifier) -> Unit = {
                    AccountAvatar(state.ownProfile?.avatarKey, model, decodeImage, it)
                }
                CompositionLocalProvider(LocalNavigationAvatar provides avatar) {
                    ViewerNavigation(state, model, bottom, keyboardNavigation, haze)
                }
            }
        }
    }
    contextTarget?.takeIf { state.viewerIsAdmin }?.let { target ->
        DisposableEffect(target) {
            onStudioVisibility(true)
            onDispose { onStudioVisibility(false) }
        }
        androidx.compose.runtime.key(target) { ContextEditor(target, model, decodeImage, pickArtwork) { contextTarget = null } }
    }
    if (studioOpen && state.viewerIsAdmin) {
        DisposableEffect(Unit) {
            onStudioVisibility(true)
            onDispose { onStudioVisibility(false) }
        }
        ArtworkStudio(studioTarget, model, decodeImage, pickArtwork) { studioOpen = false }
    }
}

@Composable
private fun Catalog(
    state: ViewerState,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    layout: ViewerLayout,
    canPlay: Boolean,
    grid: LazyGridState,
    discoveryGrid: LazyGridState?,
    calendarGrid: LazyGridState,
    calendarDisplay: CalendarDisplay,
    changeCalendarDisplay: (CalendarDisplay) -> Unit,
    homeList: LazyListState,
    workList: LazyListState,
    episodeList: LazyListState,
    query: String,
    changeQuery: (String) -> Unit,
    searchFocus: FocusRequester,
    returnFocus: String?,
    setReturnFocus: (String?) -> Unit,
    display: BrowseDisplay,
    changeDisplay: (BrowseDisplay) -> Unit,
) {
    Column(
        Modifier.widthIn(max = layout.contentWidth).fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val route = state.work
        if (route == null) {
            val browseReleases: () -> Unit = {
                if (!state.busy) {
                    changeQuery("")
                    model.browseHomeReleases()
                }
            }
            if (state.destination == ViewerDestination.Home) {
                Home(state, model, decodeImage, layout, homeList, canPlay, openReleases = browseReleases, openPicks = {
                    if (!state.busy) {
                        changeQuery("")
                        model.browseHomePicks()
                    }
                })
            } else if (state.destination == ViewerDestination.Browse) {
                Browse(
                    state, model, grid, query, changeQuery, decodeImage,
                    layout = layout, searchFocus = searchFocus, returnFocus = returnFocus,
                    display = display, changeDisplay = changeDisplay,
                    focused = { setReturnFocus(null) },
                    openWork = { entry, showReleases ->
                        setReturnFocus(entry.browseKey)
                        model.openWork(entry.work.id, entry.installment?.id, showReleases)
                    },
                )
            } else if (state.destination == ViewerDestination.Calendar) {
                LibraryCalendar(state, model, layout, calendarGrid, calendarDisplay, changeCalendarDisplay, decodeImage)
            } else if (discoveryGrid != null) {
                androidx.compose.runtime.key(state.route) { DiscoveryPage(state, model, layout, discoveryGrid, decodeImage, canPlay) }
            } else {
                androidx.compose.runtime.key(state.route) {
                    ViewerPlaceholder(state, model, layout)
                }
            }
        } else {
            if (state.torrent?.visible == true) {
                TorrentSourcePage(state, model, layout, decodeImage)
                return@Column
            }
            val detail = route.detail
            if (detail == null) {
                Column(Modifier.padding(horizontal = layout.gutter, vertical = 18.dp)) {
                    WorkBack(model::back)
                    if (state.busy) Status("جارٍ تحميل المحتوى…")
                    state.error?.let { Status(it.message, error = true) }
                    if (!state.busy) ViewerAction(style = ViewerActionStyle.Text, onClick = model::retryWork) {
                        Text("إعادة المحاولة")
                    }
                }
            } else {
                WorkPage(detail, route, state, model, decodeImage, layout, workList, episodeList, canPlay)
            }
        }
    }
}

@Composable
private fun SignIn(
    state: ViewerState,
    library: SavedLibrary,
    brand: ImageBitmap?,
    model: ViewerViewModel,
    layout: ViewerLayout,
) {
    var email by remember(library.origin) { mutableStateOf("") }
    var password by remember(library.origin) { mutableStateOf("") }
    var showPassword by remember(library.origin) { mutableStateOf(false) }
    var rememberSession by remember(library.origin) { mutableStateOf(false) }
    val canSubmit = !state.busy && email.isNotBlank() && password.isNotEmpty()
    val submit = {
        if (canSubmit) {
            model.login(email, password, remember = rememberSession)
            password = ""
            showPassword = false
        }
    }
    val design = Design.current
    val p = design.colors
    val form: @Composable ColumnScope.() -> Unit = {
        Text("حساب المكتبة", color = if (design.phantom) p.accent else p.muted, style = MaterialTheme.typography.labelLarge)
        Text("تسجيل الدخول", Modifier.semantics { heading() }, color = p.ink, style = MaterialTheme.typography.headlineLarge)
        Text("تابع أفلامك وحلقاتك من حيث توقّفت.", color = p.muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(2.dp))
        ViewerField(
            email, { email = it.take(254) }, Modifier.fillMaxWidth(),
            label = "البريد الإلكتروني", enabled = !state.busy,
            style = ViewerFieldStyle.SignIn, direction = TextDirection.Ltr,
            leadingIcon = { ViewerIcon(ViewerGlyph.Mail, p.muted) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        ViewerField(
            password, { password = it.take(256) }, Modifier.fillMaxWidth(),
            label = "كلمة المرور", enabled = !state.busy,
            style = ViewerFieldStyle.SignIn, direction = TextDirection.Ltr,
            leadingIcon = { ViewerIcon(ViewerGlyph.Lock, p.muted) },
            trailingIcon = {
                if (password.isNotEmpty()) DesignAction(
                    if (showPassword) "إخفاء كلمة المرور" else "إظهار كلمة المرور",
                    { showPassword = !showPassword }, tone = ActionTone.Ghost, enabled = !state.busy,
                    icon = ViewerGlyph.Eye, iconOnly = true, selected = showPassword,
                )
            },
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
        )
        if (model.canRememberSession) {
            DesignAction("تذكّر الجلسة على هذا الجهاز", { rememberSession = !rememberSession }, tone = ActionTone.Ghost,
                icon = ViewerGlyph.Lock, selected = rememberSession, enabled = !state.busy)
            DesignAction("دخول بالجلسة المحفوظة", model::resumeRemembered, tone = ActionTone.Ghost,
                icon = ViewerGlyph.Account, enabled = !state.busy)
        }
        state.error?.let {
            Text(it.message, Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = p.error, style = MaterialTheme.typography.bodyMedium)
        }
        DesignAction(
            if (state.busy) "جارٍ تسجيل الدخول…" else "دخول المكتبة", submit,
            Modifier.fillMaxWidth(), size = ActionSize.Large,
            enabled = canSubmit, loading = state.busy, icon = ViewerGlyph.Forward,
        )
        ViewerDivider(color = p.line)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ViewerIcon(ViewerGlyph.Server, p.muted)
            Column(Modifier.weight(1f)) {
                Text("⁨${library.name}⁩", color = p.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text("⁦${library.origin}⁩", color = p.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            DesignAction("تغيير الخادم", model::changeLibrary, tone = ActionTone.Ghost, size = ActionSize.Small, enabled = !state.busy)
        }
        Text("كلمة مرورك لا تُحفظ على هذا الجهاز.", color = p.muted, style = MaterialTheme.typography.bodySmall)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(p.canvas).imePadding()) {
        val viewportHeight = maxHeight
        val wide = maxWidth >= 820.dp
        LibraryAccessBackdrop(Modifier.matchParentSize())
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = viewportHeight)
                .padding(horizontal = if (wide) 40.dp else 20.dp, vertical = if (layout.short) 18.dp else 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            if (wide) {
                Row(Modifier.widthIn(max = 1040.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    SignInIdentity(brand, Modifier.weight(1.05f), compact = false)
                    DesignPanel(Modifier.weight(.95f), content = form)
                }
            } else {
                Column(Modifier.widthIn(max = 470.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SignInIdentity(brand, Modifier.fillMaxWidth(), compact = true)
                    DesignPanel(Modifier.fillMaxWidth(), content = form)
                }
            }
        }
    }
}

@Composable
internal fun LibraryAccessBackdrop(modifier: Modifier) {
    val design = Design.current
    val p = design.colors
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.radialGradient(listOf(p.raised, p.canvas), center = Offset(w * .72f, h * .35f),
            radius = size.maxDimension * .78f))
        if (design.phantom) {
            drawPath(Path().apply {
                moveTo(w * .77f, 0f)
                lineTo(w, 0f)
                lineTo(w, h * .34f)
                lineTo(w * .56f, h * .91f)
                close()
            }, p.accent.copy(alpha = .14f))
            drawPath(Path().apply {
                moveTo(0f, h * .88f)
                lineTo(w * .42f, h * .71f)
                lineTo(w * .30f, h)
                lineTo(0f, h)
                close()
            }, p.accent.copy(alpha = .09f))
        }
    }
}

@Composable
private fun SignInIdentity(brand: ImageBitmap?, modifier: Modifier, compact: Boolean) {
    val design = Design.current
    val p = design.colors
    val shape = design.shape(SurfaceKind.Banner)
    val paper = if (design.phantom) p.ink else p.raised
    val foreground = if (design.phantom) p.canvas else p.ink
    val drift = remember { Animatable(0f) }
    LaunchedEffect(design.phantom, design.motion.enter, compact) {
        if (design.phantom && design.motion.enter > 0) {
            drift.snapTo(-1f)
            drift.animateTo(0f, tween(design.motion.enter, easing = design.motion.curve))
        } else drift.snapTo(0f)
    }
    Box(modifier.graphicsLayer { translationX = drift.value * design.motion.travel.dp.toPx() }) {
        if (design.phantom) {
            Box(Modifier.matchParentSize().offset((-7).dp, 7.dp).background(p.accent, design.shape(SurfaceKind.Banner, 1)))
        }
        Box(
            Modifier.fillMaxWidth().heightIn(min = if (compact) 88.dp else 510.dp)
                .clip(shape).background(paper).border(1.dp, p.line, shape),
        ) {
            if (design.phantom) Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                drawPath(Path().apply {
                    moveTo(0f, h * .13f)
                    lineTo(w * .42f, h * .5f)
                    lineTo(w * .17f, h)
                    lineTo(0f, h)
                    close()
                }, p.accent)
                val step = if (compact) 8.dp.toPx() else 11.dp.toPx()
                for (column in 1..13) for (row in 0..28) {
                    val x = column * step
                    val y = h * .36f + row * step
                    if (x + (y - h * .36f) * .2f < w * .23f && y < h * .89f) {
                        drawCircle(p.canvas.copy(alpha = .5f), step * .14f, Offset(x, y))
                    }
                }
            }
            Column(
                Modifier.align(if (compact) Alignment.CenterStart else Alignment.TopStart)
                    .padding(horizontal = if (compact) 18.dp else 32.dp, vertical = if (compact) 12.dp else 38.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 24.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (brand != null) {
                        Image(brand, null, Modifier.size(if (compact) 24.dp else 34.dp),
                            colorFilter = if (design.phantom) ColorFilter.tint(foreground) else null)
                    }
                    Text("نحّاسيو", color = foreground, style = MaterialTheme.typography.titleLarge)
                }
                if (!compact) {
                    Spacer(Modifier.height(28.dp))
                    Text("حكايات\nتجمعنا.", color = foreground, style = MaterialTheme.typography.displayMedium)
                    Text("مكتبة العائلة", color = foreground, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "اكتشف أعمالًا جديدة، واحتفظ بمفضّلاتك، وعُد إلى الحلقة التي توقّفت عندها.",
                        Modifier.widthIn(max = 270.dp),
                        color = foreground.copy(alpha = .85f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}


@Composable
internal fun WorkBack(back: () -> Unit, label: String = "العودة إلى المكتبة", modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        ViewerPill(onClick = back) {
            ViewerIcon(ViewerGlyph.Back, MaterialTheme.colorScheme.onSurface, Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}


private val decimalEpisode = Regex("[+-]?[0-9]+\\.[0-9]+")

internal fun episodeLabel(number: String): String {
    val display = if (decimalEpisode.matches(number)) number.trimEnd('0').trimEnd('.') else number
    return "الحلقة ⁦$display⁩"
}

@Composable
internal fun CatalogArtwork(
    artwork: Artwork?,
    width: Int,
    modifier: Modifier,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    rounded: Boolean = true,
    scale: ContentScale = ContentScale.Crop,
    imageModifier: Modifier = Modifier,
) {
    val bitmap by rememberCatalogBitmap(artwork, width, model, decodeImage)
    Box(modifier.then(if (rounded) Modifier.clip(RoundedCornerShape(10.dp)) else Modifier).background(if (scale == ContentScale.Fit) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant)) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize().then(imageModifier), contentScale = scale) }
    }
}

@Composable
internal fun rememberCatalogBitmap(
    artwork: Artwork?, width: Int, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
) = rememberCatalogBitmapId(artwork?.id, width, model, decodeImage)

@Composable
internal fun rememberCatalogBitmapId(
    id: String?, width: Int, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
) = produceState<ImageBitmap?>(null, id, width) {
    value = null
    val bytes = id?.let { model.artwork(it, width) }
    if (bytes != null) value = withContext(Dispatchers.Default) { decodeImage(bytes) }
}

@Composable
internal fun Status(message: String, error: Boolean = false) {
    Text(
        message,
        Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
