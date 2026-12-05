package io.nahhasio.client

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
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
) {
    val library = state.library ?: return
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val layout = ViewerLayout(maxWidth, maxHeight)
        if (state.viewerName == null) SignIn(state, library, brand, model, layout)
        else ViewerContents(state, model, decodeImage, player)
    }
}

@Composable
private fun ViewerContents(
    state: ViewerState,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    player: (@Composable (ServerPlayback, Double, (Double, Double) -> Unit, () -> Unit) -> Unit)?,
) {
    val grid = rememberLazyGridState()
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
    val discoveryGrid = when {
        state.destination == ViewerDestination.Episodes -> episodesGrid
        state.destination == ViewerDestination.Planets -> if (state.route is ViewerRoute.Detail) entityWorksGrid else planetsGrid
        EntityDirectory.forPage(state.destination) == null -> null
        state.route is ViewerRoute.Detail -> entityWorksGrid
        state.destination == ViewerDestination.Studios -> studiosGrid
        else -> peopleGrid
    }
    val homeList = rememberLazyListState()
    var query by remember { mutableStateOf(state.browse.query) }
    var returnFocus by remember { mutableStateOf<String?>(null) }
    var display by remember { mutableStateOf(BrowseDisplay()) }
    val searchFocus = remember { FocusRequester() }
    val workList = androidx.compose.runtime.key(state.work?.id) { rememberLazyListState() }
    val releaseList = androidx.compose.runtime.key(state.work?.id) { rememberLazyListState() }
    val episodeList = androidx.compose.runtime.key(state.work?.episode?.id) { rememberLazyListState() }
    var searchRequest by remember { mutableStateOf(0) }
    var handledSearch by remember { mutableStateOf(0) }
    val search: () -> Unit = {
        model.navigate(ViewerDestination.Browse)
        searchRequest++
    }
    LaunchedEffect(state.browse.page?.page, state.browse.query, state.browse.options) {
        grid.requestScrollToItem(0)
    }
    if (state.playback != null && player != null) {
        val playback = state.playback
        player(playback, state.playbackStart, { position, duration -> model.reportPlayback(playback, position, duration) }, model::back)
        return
    }
    var keyboardNavigation by remember { mutableStateOf(false) }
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
            if (it.type == KeyEventType.KeyDown && it.key == Key.K && (it.isCtrlPressed || it.isMetaPressed)) {
                search()
                true
            } else false
        }) {
            val chrome = ViewerLayout(maxWidth, maxHeight).chrome(state.work != null || state.route is ViewerRoute.Detail)
            val bottom = chrome == ViewerChrome.Dock
            val haze = if (bottom) rememberHazeState() else null
            BoxWithConstraints(
                Modifier.fillMaxSize().padding(
                    start = if (chrome == ViewerChrome.Rail) viewerRailWidth + 1.dp else 0.dp,
                ).then(if (haze != null) Modifier.hazeSource(haze) else Modifier),
                contentAlignment = Alignment.TopCenter,
            ) {
                val layout = ViewerLayout(maxWidth, maxHeight)
                CompositionLocalProvider(
                    LocalViewerKeyboardNavigation provides keyboardNavigation,
                    LocalFloatingBarClearance provides if (bottom) floatingBarClearance else 0.dp,
                ) {
                    Catalog(state, model, decodeImage, layout, player != null,
                        grid, discoveryGrid, calendarGrid, calendarDisplay, { calendarDisplay = it },
                        homeList, if (state.work?.showReleases == true) releaseList else workList, episodeList,
                        query, { query = it.take(100) }, searchFocus,
                        returnFocus, { returnFocus = it }, searchRequest != handledSearch, { handledSearch = searchRequest },
                        display, { display = it }, search)
                }
            }
            if (chrome != ViewerChrome.Hidden) Box(Modifier.align(if (bottom) Alignment.BottomCenter else Alignment.CenterStart)) {
                ViewerNavigation(state, model, bottom, keyboardNavigation, haze)
            }
        }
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
    pendingSearch: Boolean,
    consumeSearch: () -> Unit,
    display: BrowseDisplay,
    changeDisplay: (BrowseDisplay) -> Unit,
    searchBrowse: () -> Unit,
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
                LaunchedEffect(pendingSearch) {
                    if (pendingSearch) {
                        grid.scrollToItem(0)
                        withFrameNanos { }
                        searchFocus.requestFocus()
                        consumeSearch()
                    }
                }
            } else if (state.destination == ViewerDestination.Calendar) {
                LibraryCalendar(state, model, layout, calendarGrid, calendarDisplay, changeCalendarDisplay, decodeImage)
            } else if (discoveryGrid != null) {
                androidx.compose.runtime.key(state.route) { DiscoveryPage(state, model, layout, discoveryGrid, decodeImage) }
            } else {
                androidx.compose.runtime.key(state.route) {
                    ViewerPlaceholder(state, model, layout, searchBrowse)
                }
            }
        } else {
            if (state.torrent?.visible == true) {
                TorrentSourcePanel(state, model, layout, decodeImage)
                return@Column
            }
            val detail = route.detail
            if (detail == null) {
                Column(Modifier.padding(horizontal = layout.gutter, vertical = 18.dp)) {
                    WorkBack(model::back)
                    if (state.busy) Status("جارٍ تحميل المحتوى…")
                    state.error?.let { Status(it.message, error = true) }
                    if (!state.busy) TextButton(onClick = model::retryWork) {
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
private fun TorrentSourcePanel(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val picker = state.torrent ?: return
    val choices = picker.choices
    var filters by remember(picker.target) { mutableStateOf(TorrentFilters()) }
    val results = filters.apply(choices?.sources.orEmpty())
    val work = state.work
    val detail = work?.detail
    val title = detail?.titleAr?.takeIf(String::isNotBlank) ?: detail?.canonicalTitle
    val episode = work?.episode
    val targetName = episode?.title?.takeIf(String::isNotBlank)
        ?: episode?.let { episodeLabel(it.number) }
        ?: detail?.installments?.firstOrNull { it.id == picker.target.installmentId }?.title
    val linked = detail?.playbackChoice(picker.target.installmentId, picker.target.episodeId)?.linked == true
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(Modifier.widthIn(max = 960.dp).fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = layout.gutter, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            WorkBack(model::back, "العودة إلى التفاصيل")
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val art = episode?.still ?: detail?.banner
                if (art != null && !layout.narrow) {
                    CatalogArtwork(art, 320, Modifier.width(156.dp).aspectRatio(16f / 9), model, decodeImage)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (title != null) Text("⁨$title⁩", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("اختر مصدر المشاهدة", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                    if (!targetName.isNullOrBlank()) Text("⁨$targetName⁩", style = MaterialTheme.typography.titleMedium)
                }
            }
            if (state.busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Status(if (state.preparingTorrent) "خادم المنزل يجهّز فيديو التورنت…" else "جارٍ البحث عن المصادر…")
                }
            }
            state.error?.let { Status(it.message, error = true) }
            if (choices?.partial == true) Status("بعض المزوّدين غير متاحين. يمكنك استخدام المصادر المتوفرة.")
            if (choices?.sources?.isEmpty() == true) Status(ViewerError.NoTorrentSource.message)
            if (!state.busy) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (linked) Button(onClick = { model.playWork(picker.target.installmentId, picker.target.episodeId) }) {
                    Text("تشغيل ملف المنزل")
                }
                OutlinedButton(onClick = { model.openTorrentSources(picker.target.installmentId, refresh = true) }) {
                    Text("تحديث المصادر")
                }
            }
        }
        if (!choices?.sources.isNullOrEmpty()) {
            item { TorrentFilterBar(choices?.sources.orEmpty(), filters) { filters = it } }
            if (results.isEmpty()) item { Status("لا توجد مصادر تطابق التصفية.") }
            items(results.size, key = { results[it].id }) { index ->
                val source = results[index]
                val selected = source.id == picker.selectedId
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        ViewerIcon(ViewerGlyph.Play, MaterialTheme.colorScheme.primary, Modifier.size(22.dp))
                        val details = source.playbackFacts()
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("⁨${source.provider}⁩", style = MaterialTheme.typography.titleMedium)
                            if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val languages = source.languageFacts()
                            if (languages.isNotEmpty()) Text(languages, style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        FilledTonalButton(onClick = { model.playTorrent(source.id) }, enabled = !state.busy) {
                            Text(if (selected && state.error != null) "إعادة المحاولة" else "تشغيل المصدر")
                        }
                    }
                }
            }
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
    val canSubmit = !state.busy && email.isNotBlank() && password.isNotEmpty()
    val submit = {
        if (canSubmit) {
            model.login(email, password)
            password = ""
            showPassword = false
        }
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val fieldShape = RoundedCornerShape(14.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color(0xBC151720),
        unfocusedContainerColor = Color(0x99151822),
        disabledContainerColor = Color(0x99151822),
        unfocusedBorderColor = viewerLine,
        focusedBorderColor = Color(0xFFA8A1FF),
        focusedLabelColor = Color(0xFFC9C3FF),
    )
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(
        Color(0xFF102631), Color(0xFF121121), Color(0xFF080A10),
    ))).imePadding()) {
        val viewportHeight = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = viewportHeight)
                .padding(horizontal = 24.dp, vertical = if (layout.short) 18.dp else 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                Modifier.widthIn(max = 408.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (brand != null) Image(brand, null, Modifier.size(if (layout.short) 38.dp else 48.dp))
                    Text("نحّاسيو", style = MaterialTheme.typography.headlineMedium)
                }
                Spacer(Modifier.height(if (layout.short) 0.dp else 10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("تسجيل الدخول", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                    Text("مكتبتنا. حكايات تجمعنا.", color = muted, style = MaterialTheme.typography.bodyMedium)
                }
                val inputText = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)
                OutlinedTextField(
                    email, { email = it.take(254) }, Modifier.fillMaxWidth(),
                    label = { Text("البريد الإلكتروني") }, enabled = !state.busy, singleLine = true,
                    shape = fieldShape, colors = fieldColors, textStyle = inputText,
                    leadingIcon = { ViewerIcon(ViewerGlyph.Mail, muted) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    password, { password = it.take(256) }, Modifier.fillMaxWidth(),
                    label = { Text("كلمة المرور") }, enabled = !state.busy, singleLine = true,
                    shape = fieldShape, colors = fieldColors, textStyle = inputText,
                    leadingIcon = { ViewerIcon(ViewerGlyph.Lock, muted) },
                    trailingIcon = {
                        if (password.isNotEmpty()) TextButton(
                            onClick = { showPassword = !showPassword }, enabled = !state.busy,
                            modifier = Modifier.semantics { contentDescription = if (showPassword) "إخفاء كلمة المرور" else "إظهار كلمة المرور" },
                        ) { Text(if (showPassword) "إخفاء" else "إظهار", color = Color(0xFFC9C3FF)) }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                )
                state.error?.let {
                    Surface(color = Color(0xFF301E28), shape = fieldShape) {
                        Text(it.message, Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            color = Color(0xFFFFB8BF), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Button(
                    modifier = Modifier.fillMaxWidth().height(50.dp), onClick = submit, enabled = canSubmit,
                    shape = fieldShape,
                ) { Text(if (state.busy) "جارٍ تسجيل الدخول…" else "دخول المكتبة") }
                Surface(
                    modifier = Modifier.fillMaxWidth(), color = Color(0x990B0D14),
                    shape = fieldShape, border = BorderStroke(1.dp, viewerLine),
                ) {
                    Row(
                        Modifier.padding(start = 14.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ViewerIcon(ViewerGlyph.Server, muted)
                        Column(Modifier.weight(1f)) {
                            Text("⁨${library.name}⁩", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("⁦${library.origin}⁩", color = muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = model::changeLibrary, enabled = !state.busy) {
                            Text("تغيير", color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                Text("كلمة مرورك لا تُحفظ على هذا الجهاز.", Modifier.align(Alignment.CenterHorizontally),
                    color = muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun WorkBack(back: () -> Unit, label: String = "العودة إلى المكتبة", modifier: Modifier = Modifier) {
    ViewerPill(onClick = back, modifier = modifier, glass = LocalDetailGlass.current) {
        ViewerIcon(ViewerGlyph.Back, MaterialTheme.colorScheme.onSurface, Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
