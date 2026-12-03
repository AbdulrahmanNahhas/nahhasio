package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.nahhasio.client.api.model.Artwork
import io.nahhasio.client.api.model.WorkDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ViewerScreen(
    state: ViewerState,
    model: ViewerViewModel,
    brand: ImageBitmap?,
    decodeImage: (ByteArray) -> ImageBitmap?,
    player: (@Composable (ServerPlayback, Double, (Double) -> Unit, () -> Unit) -> Unit)?,
) {
    val library = state.library ?: return
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val layout = ViewerLayout(maxWidth, maxHeight)
        if (state.viewerName == null) SignIn(state, library, brand, model, layout)
        else ViewerContents(state, model, brand, decodeImage, player)
    }
}

@Composable
private fun ViewerContents(
    state: ViewerState,
    model: ViewerViewModel,
    brand: ImageBitmap?,
    decodeImage: (ByteArray) -> ImageBitmap?,
    player: (@Composable (ServerPlayback, Double, (Double) -> Unit, () -> Unit) -> Unit)?,
) {
    val grid = rememberLazyGridState()
    var query by remember { mutableStateOf(state.browse.query) }
    var returnFocus by remember { mutableStateOf<String?>(null) }
    val searchFocus = remember { FocusRequester() }
    val workList = androidx.compose.runtime.key(state.work?.id) { rememberLazyListState() }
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
        player(state.playback, state.playbackStart, model::reportPosition, model::back)
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown && it.key == Key.K && (it.isCtrlPressed || it.isMetaPressed)) {
            search()
            true
        } else false
    }) {
        val bottom = ViewerLayout(maxWidth, maxHeight).compactNavigation
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(start = if (bottom) 0.dp else 81.dp, bottom = if (bottom) 54.dp else 0.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Catalog(state, model, decodeImage, ViewerLayout(maxWidth, maxHeight), player != null,
                grid, workList, episodeList, query, { query = it.take(100) }, searchFocus,
                returnFocus, { returnFocus = it }, searchRequest != handledSearch, { handledSearch = searchRequest })
        }
        Box(Modifier.align(if (bottom) Alignment.BottomCenter else Alignment.CenterStart)) {
            ViewerNavigation(state, model, brand, bottom, search)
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
    workList: LazyListState,
    episodeList: LazyListState,
    query: String,
    changeQuery: (String) -> Unit,
    searchFocus: FocusRequester,
    returnFocus: String?,
    setReturnFocus: (String?) -> Unit,
    pendingSearch: Boolean,
    consumeSearch: () -> Unit,
) {
    Column(
        Modifier.widthIn(max = layout.contentWidth).fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val route = state.work
        if (route == null) {
            if (state.destination == ViewerDestination.Home) {
                Home(state, model, decodeImage, layout)
            } else {
                Browse(
                    state, model, grid, query, changeQuery, decodeImage,
                    layout = layout, searchFocus = searchFocus, returnFocus = returnFocus,
                    focused = { setReturnFocus(null) },
                    openWork = { id ->
                        setReturnFocus(id)
                        model.openWork(id)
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
            }
        } else {
            if (state.torrent?.visible == true) {
                Box(Modifier.padding(horizontal = layout.gutter, vertical = 10.dp)) {
                    WorkBack(model::back)
                }
                TorrentSourcePanel(state, model, layout)
                return@Column
            }
            if (state.busy) Status("جارٍ تحميل المحتوى…")
            state.error?.let { Status(it.message, error = true) }
            if (route.detail == null && !state.busy) {
                WorkBack(model::back)
                TextButton(onClick = { model.openWork(route.id) }) { Text("إعادة المحاولة") }
            }
            route.detail?.let { detail ->
                Work(detail, route, model, decodeImage, layout, workList, episodeList, canPlay)
            }
        }
    }
}

@Composable
private fun TorrentSourcePanel(state: ViewerState, model: ViewerViewModel, layout: ViewerLayout) {
    val picker = state.torrent ?: return
    val choices = picker.choices
    LazyColumn(
        contentPadding = PaddingValues(horizontal = layout.gutter, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("مصادر التورنت", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            if (state.busy) Status(if (state.preparingTorrent) "جارٍ الاتصال بالأقران وتجهيز الفيديو…" else "جارٍ البحث عن المصادر…")
            state.error?.let { Status(it.message, error = true) }
            if (choices?.partial == true) Status("بعض المزوّدين غير متاحين. يمكنك استخدام المصادر المتوفرة.")
            if (choices?.sources?.isEmpty() == true) Status(ViewerError.NoTorrentSource.message)
            if (!state.busy) {
                TextButton(onClick = { model.openTorrentSources(picker.target.installmentId, refresh = true) }) {
                    Text("تحديث المصادر")
                }
            }
        }
        if (choices != null) {
            items(choices.sources.size, key = { choices.sources[it].id }) { index ->
                val source = choices.sources[index]
                val selected = source.id == picker.selectedId
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(source.provider, style = MaterialTheme.typography.titleMedium)
                        val details = listOfNotNull(
                            source.resolution?.let { "⁦${it}p⁩" },
                            source.codec?.let { "⁦$it⁩" },
                            "HDR".takeIf { source.hdr },
                            source.seeders?.let { "الأقران: $it" },
                        ).joinToString(" · ")
                        if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { model.playTorrent(source.id) }, enabled = !state.busy) {
                            Text(if (selected && state.error != null) "إعادة المحاولة" else "تشغيل المصدر")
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
    var entering by remember(library.origin) { mutableStateOf(false) }
    var email by remember(library.origin) { mutableStateOf("") }
    var password by remember(library.origin) { mutableStateOf("") }
    var restoreEntryFocus by remember(library.origin) { mutableStateOf(false) }
    val emailFocus = remember { FocusRequester() }
    val entryFocus = remember { FocusRequester() }
    val submit = {
        if (!state.busy && email.isNotBlank() && password.isNotEmpty()) {
            model.login(email, password)
            password = ""
        }
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(
        Color(0xFF08202C), Color(0xFF060B10), Color(0xFF0C101A),
    )))) {
        val headlineGap = if (layout.short) 12.dp else 28.dp
        val minimumHeight = maxHeight
        LazyColumn(horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = minimumHeight).padding(
                        horizontal = if (layout.narrow) 20.dp else 40.dp,
                        vertical = if (layout.short) 12.dp else 24.dp,
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("مكتبتنا. حكايات تجمعنا.", Modifier.align(Alignment.Start),
                        color = muted, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f).heightIn(min = 14.dp))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(headlineGap),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (brand != null) Image(brand, null, Modifier.size(if (layout.short) 44.dp else 60.dp))
                            Text("نحّاسيو", style = MaterialTheme.typography.headlineLarge)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("من يشاهد؟", Modifier.semantics { heading() },
                                style = if (layout.short) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge)
                            Text("سجّل الدخول إلى المكتبة.", color = muted, style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.height(if (layout.short) 0.dp else 12.dp))
                        Button(onClick = { entering = true }, modifier = Modifier.focusRequester(entryFocus), enabled = !state.busy) {
                            Text("الدخول بالبريد الإلكتروني")
                        }
                        if (!entering) state.error?.let { Status(it.message, error = true) }
                    }
                    Spacer(Modifier.weight(1f).heightIn(min = 18.dp))
                    Surface(
                        modifier = Modifier.widthIn(max = 384.dp).fillMaxWidth(),
                        color = Color(0x850A0A0A), shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, viewerLine),
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ViewerIcon(ViewerGlyph.Server, muted)
                                Column(Modifier.weight(1f)) {
                                    Text("⁨${library.name}⁩", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("⁦${library.origin}⁩", color = muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(onClick = model::changeLibrary, enabled = !state.busy) { Text("تغيير", color = MaterialTheme.colorScheme.onSurface) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ViewerIcon(ViewerGlyph.Check, Color(0xFF6DD4A0), Modifier.size(15.dp))
                                Text("المكتبة المختارة", color = muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Spacer(Modifier.height(if (layout.short) 8.dp else 18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        ViewerIcon(ViewerGlyph.Lock, muted, Modifier.size(15.dp))
                        Text("بيانات الدخول لا تُحفظ على هذا الجهاز.", color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    fun closeForm() {
        if (!state.busy) {
            password = ""
            restoreEntryFocus = true
            entering = false
        }
    }
    LaunchedEffect(restoreEntryFocus) {
        if (restoreEntryFocus) {
            entryFocus.requestFocus()
            restoreEntryFocus = false
        }
    }
    if (entering) {
        Dialog(onDismissRequest = ::closeForm, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(
                Modifier.padding(16.dp).widthIn(max = 384.dp).fillMaxWidth(),
                shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, viewerLine),
            ) {
                LazyColumn(
                    Modifier.imePadding(), contentPadding = PaddingValues(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(44.dp).background(Color(0xFF2C274C), CircleShape), contentAlignment = Alignment.Center) {
                                ViewerIcon(ViewerGlyph.Mail, Color(0xFFBCB4FF))
                            }
                            Text("تسجيل الدخول", style = MaterialTheme.typography.headlineSmall)
                            Text("أدخل بيانات حسابك في المكتبة.", color = muted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    item {
                        OutlinedTextField(
                            email, { email = it.take(254) }, Modifier.fillMaxWidth().focusRequester(emailFocus),
                            label = { Text("البريد الإلكتروني") }, enabled = !state.busy, singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                        )
                        LaunchedEffect(Unit) { emailFocus.requestFocus() }
                    }
                    item {
                        OutlinedTextField(
                            password, { password = it.take(256) }, Modifier.fillMaxWidth(),
                            label = { Text("كلمة المرور") }, enabled = !state.busy, singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { submit() }),
                        )
                    }
                    state.error?.let { item { Status(it.message, error = true) } }
                    item {
                        Button(
                            modifier = Modifier.fillMaxWidth().height(46.dp), onClick = submit,
                            enabled = !state.busy && email.isNotBlank() && password.isNotEmpty(),
                        ) { Text(if (state.busy) "جارٍ تسجيل الدخول…" else "دخول المكتبة") }
                        TextButton(onClick = ::closeForm, Modifier.fillMaxWidth(), enabled = !state.busy) { Text("العودة") }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkBack(back: () -> Unit, label: String = "العودة إلى المكتبة") {
    BrowsePill(onClick = back) {
        ViewerIcon(ViewerGlyph.Back, MaterialTheme.colorScheme.onSurface, Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun BrowsePill(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val shape = CircleShape
    Row(
        modifier.heightIn(min = 36.dp).clip(shape).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, viewerLine, shape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 13.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun <T> BrowseChoice(
    selected: T, options: List<T>, label: (T) -> String, modifier: Modifier = Modifier, choose: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        BrowsePill({ open = true }, Modifier.fillMaxWidth()) {
            Text(label(selected), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ViewerIcon(ViewerGlyph.Chevron, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(17.dp))
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            for (option in options) DropdownMenuItem(
                text = { Text(label(option)) },
                trailingIcon = if (option == selected) {
                    { ViewerIcon(ViewerGlyph.Check, Color(0xFF9189FF), Modifier.size(17.dp)) }
                } else null,
                onClick = { open = false; choose(option) },
            )
        }
    }
}

@Composable
private fun Home(state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, layout: ViewerLayout) {
    val featured = state.home?.featured.orEmpty()
    val hero = featured.firstOrNull()
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (hero != null) {
            item {
                Box(Modifier.fillMaxWidth().height(layout.heroHeight + 60.dp), contentAlignment = Alignment.BottomStart) {
                    CatalogArtwork(hero.banner ?: hero.poster, if (layout.wide) 1280 else 640,
                        Modifier.matchParentSize(), model, decodeImage, rounded = false)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF0A0A0A)))))
                    Column(Modifier.padding(layout.gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("مختارات المكتبة", style = MaterialTheme.typography.labelLarge)
                        Text("⁨${hero.titleAr?.takeIf(String::isNotBlank) ?: hero.canonicalTitle}⁩", style = MaterialTheme.typography.headlineLarge)
                        Button(onClick = { model.openWork(hero.id) }) { Text("عرض العمل") }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = layout.gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.busy) Status("جارٍ تحميل الرئيسية…")
                state.error?.let {
                    Status(it.message, error = true)
                    TextButton(onClick = { model.navigate(ViewerDestination.Home) }) { Text("إعادة المحاولة") }
                }
                if (featured.isNotEmpty()) {
                    Text("مختارات المكتبة", style = MaterialTheme.typography.headlineSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (work in featured) PosterCard(
                            work.poster, work.titleAr ?: work.canonicalTitle, Modifier.width(128.dp),
                            model, decodeImage, true, true, { model.openWork(work.id) },
                        )
                    }
                }
                TextButton(onClick = { model.navigate(ViewerDestination.Browse) }) { Text("تصفّح المكتبة") }
            }
        }
    }
}

@Composable
private fun PosterCard(
    artwork: Artwork?, title: String, modifier: Modifier, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    enabled: Boolean, showTitles: Boolean, open: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    Surface(
        onClick = open, modifier = modifier, interactionSource = interaction,
        enabled = enabled, shape = shape, color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (focused) Color(0xFFA8A1FF) else viewerLine),
    ) {
        Column {
            Box(contentAlignment = Alignment.BottomStart) {
                CatalogArtwork(artwork, 320, Modifier.fillMaxWidth().aspectRatio(2f / 3), model, decodeImage, rounded = false)
                if (artwork == null || showTitles || focused || hovered) {
                    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .92f))))) {
                        Text("⁨$title⁩", Modifier.padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 10.dp),
                            color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun Browse(
    state: ViewerState,
    model: ViewerViewModel,
    grid: LazyGridState,
    query: String,
    changeQuery: (String) -> Unit,
    decodeImage: (ByteArray) -> ImageBitmap?,
    layout: ViewerLayout,
    searchFocus: FocusRequester,
    returnFocus: String?,
    focused: () -> Unit,
    openWork: (String) -> Unit,
) {
    val current = state.browse
    val page = current.page
    val search = { model.browse(query) }
    var showTitles by remember { mutableStateOf(false) }
    val searchField: @Composable (Modifier) -> Unit = { modifier ->
        androidx.compose.foundation.text.BasicTextField(
            query, changeQuery, modifier.focusRequester(searchFocus),
            singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            decorationBox = { input ->
                Row(
                    Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, viewerLine, CircleShape).padding(horizontal = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(24.dp).clickable(onClick = search).semantics { contentDescription = "بحث" },
                        contentAlignment = Alignment.Center) {
                        ViewerIcon(ViewerGlyph.Search, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(17.dp))
                    }
                    Box(Modifier.weight(1f).semantics { contentDescription = "ابحث في النتائج" }) {
                        if (query.isBlank()) Text("ابحث في النتائج…", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        input()
                    }
                }
            },
        )
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(layout.posterMinWidth),
        state = grid,
        contentPadding = PaddingValues(horizontal = layout.gutter, vertical = if (layout.short) 12.dp else 34.dp),
        horizontalArrangement = Arrangement.spacedBy(layout.posterGap),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "browse-header", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("تصفّح المكتبة", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                        page?.let {
                            Text("⁦${it.total}⁩ عمل", Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                    if (!layout.narrow) searchField(Modifier.weight(1f))
                }
                if (layout.narrow) searchField(Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BrowseChoice(current.options.watch, BrowseWatch.entries, BrowseWatch::label, Modifier.width(160.dp)) {
                        model.browse(query, options = current.options.copy(watch = it))
                    }
                    BrowseChoice(current.options.sort, BrowseSort.entries, BrowseSort::label, Modifier.width(164.dp)) {
                        model.browse(query, options = current.options.copy(sort = it))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    BrowseChoice(showTitles, listOf(false, true), { if (it) "الملصقات والعناوين" else "عرض الملصقات" }, Modifier.width(154.dp)) {
                        showTitles = it
                    }
                }
                if (state.busy) Status("جارٍ تحميل المحتوى…")
                state.error?.let { Status(it.message, error = true) }
                if (page == null && !state.busy) TextButton(onClick = search) { Text("إعادة المحاولة") }
                if (page?.items?.isEmpty() == true && !state.busy) Status("لا توجد نتائج.")
                if (!layout.short && !layout.narrow) Spacer(Modifier.height(12.dp))
            }
        }
        items(page?.items.orEmpty(), key = { it.work.id }) { entry ->
            val work = entry.work
            val title = work.titleAr?.takeIf { it.isNotBlank() } ?: work.canonicalTitle
            val focus = remember { FocusRequester() }
            LaunchedEffect(returnFocus) {
                if (returnFocus == work.id) {
                    focus.requestFocus()
                    focused()
                }
            }
            PosterCard(work.poster, title, Modifier.focusRequester(focus).semantics { contentDescription = title },
                model, decodeImage, !state.busy, showTitles) { openWork(work.id) }
        }
        if (page != null && (page.page > 1 || page.page.toLong() * browsePageSize < page.total)) {
            item(key = "browse-pages", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { model.browse(current.query, page.page - 1) },
                        enabled = !state.busy && page.page > 1,
                    ) { Text("السابق") }
                    Text("صفحة ⁦${page.page}⁩")
                    TextButton(
                        onClick = { model.browse(current.query, page.page + 1) },
                        enabled = !state.busy && page.page.toLong() * browsePageSize < page.total,
                    ) { Text("التالي") }
                }
            }
        }
    }
}

@Composable
private fun Work(
    detail: WorkDetail,
    route: WorkRoute,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    layout: ViewerLayout,
    workList: LazyListState,
    episodeList: LazyListState,
    canPlay: Boolean,
) {
    val episode = route.episode
    val title = detail.titleAr?.takeIf { it.isNotBlank() } ?: detail.canonicalTitle
    val selectedPart = if (episode == null) detail.installments.singleOrNull()
    else detail.installments.find { part -> part.episodes.any { it.id == episode.id } }
    val playTarget = selectedPart?.takeIf {
        canPlay && (episode?.hasMediaFile ?: it.hasMediaFile) &&
            LinkedTarget.from(detail, it.id, episode?.id) != null
    }
    val torrentTarget = selectedPart?.takeIf {
        canPlay && detail.playbackPolicy?.value != "files-only" && LinkedTarget.from(detail, it.id, episode?.id) != null
    }
    val firstEpisode = detail.installments.firstNotNullOfOrNull { it.episodes.firstOrNull() }
    val facts = listOfNotNull(
        (episode?.classification?.age ?: detail.age).takeIf { it.isNotBlank() }?.let { if (it == "all") "للجميع" else "⁦$it⁩" },
        (episode?.releaseDate ?: detail.releaseYear?.toString())?.let { "⁦$it⁩" },
        if (episode == null && detail.episodeCount > 0) "⁦${detail.episodeCount}⁩ حلقة" else null,
        episode?.runtimeMinutes?.let { "⁦$it⁩ دقيقة" },
    )
    val heroArt = if (episode == null) detail.banner ?: detail.poster else episode.still ?: detail.banner
    val insets = if (layout.narrow) 20.dp else if (layout.wide) 56.dp else 40.dp
    val summary = (episode?.summary ?: detail.summary).ifBlank { "لا يوجد ملخص." }
    val genres = detail.genres.take(6).map { it.labelAr.ifBlank { it.labelEn } }
    var info by remember(detail.id) { mutableStateOf<WorkInfo?>(null) }
    info?.let { active ->
        AlertDialog(
            onDismissRequest = { info = null },
            title = { Text(if (active == WorkInfo.Details) "تفاصيل العمل" else "التقييم") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (active == WorkInfo.Details) {
                        Text("⁨${detail.canonicalTitle}⁩", style = MaterialTheme.typography.titleMedium)
                        Text(facts.joinToString(" · "))
                        if (genres.isNotEmpty()) Text(genres.joinToString(" · "))
                        Text(summary)
                    } else {
                        Text(detail.score.rating?.let { "⁦$it / 10⁩" } ?: "لا يوجد تقييم بعد.", style = MaterialTheme.typography.titleLarge)
                        if (detail.score.scored > 0) Text("عدد التقييمات: ⁦${detail.score.scored}⁩")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { info = null }) { Text("إغلاق") } },
        )
    }
    val context: @Composable () -> Unit = {
        val shape = RoundedCornerShape(24.dp)
        Surface(
            shape = shape, color = Color(0xE817181B), border = BorderStroke(1.dp, viewerLine),
            modifier = Modifier.widthIn(max = 276.dp).fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (episode == null && firstEpisode != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("ابدأ المشاهدة", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        Text(firstEpisode.title ?: episodeLabel(firstEpisode.number), style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    }
                } else {
                    Text(selectedPart?.title?.takeIf { it.isNotBlank() } ?: "تفاصيل العمل", style = MaterialTheme.typography.titleMedium)
                    if (detail.canonicalTitle != title) Text("⁨${detail.canonicalTitle}⁩", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = viewerLine)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BrowsePill(onClick = { info = WorkInfo.Details }, Modifier.weight(1f)) {
                        Text("تفاصيل العمل", style = MaterialTheme.typography.labelLarge)
                    }
                    BrowsePill(onClick = { info = WorkInfo.Score }, Modifier.weight(1f)) {
                        Text("التقييم", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
    LazyColumn(
        state = if (episode == null) workList else episodeList,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(if (layout.short) 12.dp else 20.dp),
    ) {
        item(key = "work-hero") {
            val heroHeight = when {
                layout.short -> 274.dp
                layout.narrow -> 366.dp
                heroArt == null -> 320.dp
                else -> 600.dp
            }
            Box(Modifier.fillMaxWidth().heightIn(min = heroHeight)) {
                val background = MaterialTheme.colorScheme.background
                val artHeight = if (layout.narrow) 290.dp else heroHeight
                if (heroArt != null) {
                    CatalogArtwork(heroArt, if (layout.wide) 1280 else 640, Modifier.fillMaxWidth().height(artHeight), model, decodeImage, rounded = false)
                    Box(Modifier.fillMaxWidth().height(artHeight).background(Brush.verticalGradient(
                        0f to background.copy(alpha = .30f), .38f to background.copy(alpha = .12f),
                        .71f to background.copy(alpha = .66f), 1f to background,
                    )))
                    Box(Modifier.fillMaxWidth().height(artHeight).background(Brush.horizontalGradient(
                        listOf(Color.Transparent, background.copy(alpha = .66f)),
                    )))
                }
                Box(Modifier.align(Alignment.TopStart).padding(horizontal = insets, vertical = 16.dp)) {
                    WorkBack(model::back, if (episode == null) "العودة إلى المكتبة" else "العودة إلى العمل")
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(
                        start = insets, end = insets, top = 84.dp, bottom = if (layout.short) 16.dp else 42.dp,
                    ),
                    verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (episode != null) {
                            Text("⁨$title⁩", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
                        }
                        val heroTitle = if (episode == null) title else episode.title?.takeIf { it.isNotBlank() } ?: episodeLabel(episode.number)
                        val logo = detail.logo?.takeIf { episode == null }
                        if (logo != null) {
                            CatalogArtwork(
                                logo, 640, Modifier.widthIn(max = 330.dp).fillMaxWidth().height(100.dp).semantics { contentDescription = title },
                                model, decodeImage, rounded = false, scale = ContentScale.Fit,
                            )
                        } else {
                            val size = if (layout.short || layout.narrow) 36.sp else 56.sp
                            Text("⁨$heroTitle⁩", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = size, lineHeight = size * 1.18f, fontWeight = FontWeight.SemiBold,
                            ))
                        }
                        if (facts.isNotEmpty()) {
                            Surface(color = Color(0xBB202124), shape = CircleShape, border = BorderStroke(1.dp, viewerLine)) {
                                Text(facts.joinToString("   │   "), Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (playTarget != null) {
                                Button(onClick = { model.playLinked(playTarget.id) }, modifier = Modifier.height(48.dp)) {
                                    Text("تشغيل من المنزل")
                                }
                            } else if (episode == null && firstEpisode != null) {
                                Button(onClick = { model.openEpisode(firstEpisode.id) }, modifier = Modifier.height(48.dp)) {
                                    Text("شاهد الآن")
                                }
                            }
                            if (torrentTarget != null) {
                                if (playTarget == null) {
                                    Button(onClick = { model.openTorrentSources(torrentTarget.id) }) { Text("مصادر التورنت") }
                                } else {
                                    OutlinedButton(onClick = { model.openTorrentSources(torrentTarget.id) }, border = BorderStroke(1.dp, viewerLine)) {
                                        Text("مصادر التورنت", color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }
                    if (!layout.narrow && !layout.short) Box(Modifier.width(276.dp)) { context() }
                }
            }
        }
        item(key = "work-summary") {
            Column(Modifier.padding(start = insets, end = insets, top = if (layout.wide && !layout.short) 16.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(summary, Modifier.widthIn(max = 720.dp), style = MaterialTheme.typography.bodyLarge)
                if (genres.isNotEmpty()) Text(genres.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (layout.narrow || layout.short) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BrowsePill({ info = WorkInfo.Details }) { Text("تفاصيل العمل", style = MaterialTheme.typography.labelLarge) }
                    BrowsePill({ info = WorkInfo.Score }) { Text("التقييم", style = MaterialTheme.typography.labelLarge) }
                }
                HorizontalDivider(color = viewerLine)
            }
        }
        if (episode == null) {
            detail.installments.forEach { part ->
                item(key = "part-${part.id}") {
                    Column(Modifier.padding(horizontal = insets), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            part.title.ifBlank { "الجزء ⁦${part.position}⁩" },
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (part.episodes.isEmpty() && part.summary.isNotBlank()) {
                            Text(part.summary, Modifier.widthIn(max = 720.dp))
                        }
                        if (playTarget == null && canPlay && part.hasMediaFile && LinkedTarget.from(detail, part.id, null) != null) {
                            TextButton(onClick = { model.playLinked(part.id) }) { Text("تشغيل من المنزل") }
                        }
                        if (torrentTarget == null && canPlay && detail.playbackPolicy?.value != "files-only" &&
                            LinkedTarget.from(detail, part.id, null) != null
                        ) {
                            TextButton(onClick = { model.openTorrentSources(part.id) }) { Text("مصادر التورنت") }
                        }
                    }
                }
                items(part.episodes.size, key = { "episode-${part.episodes[it].id}" }) { index ->
                    val entry = part.episodes[index]
                    Surface(
                        onClick = { model.openEpisode(entry.id) },
                        modifier = Modifier.padding(horizontal = insets).fillMaxWidth(),
                        border = BorderStroke(1.dp, viewerLine),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Row(
                            Modifier.padding(if (layout.short) 8.dp else 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (entry.still != null) {
                                CatalogArtwork(
                                    entry.still, 320, Modifier.widthIn(max = if (layout.narrow) 88.dp else 128.dp)
                                        .aspectRatio(16f / 9), model, decodeImage,
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    episodeLabel(entry.number),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                entry.title?.takeIf { it.isNotBlank() }?.let {
                                    Text("⁨$it⁩", maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            entry.runtimeMinutes?.let {
                                Text("⁦$it⁩ دقيقة", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class WorkInfo { Details, Score }

private val decimalEpisode = Regex("[+-]?[0-9]+\\.[0-9]+")

private fun episodeLabel(number: String): String {
    val display = if (decimalEpisode.matches(number)) number.trimEnd('0').trimEnd('.') else number
    return "الحلقة ⁦$display⁩"
}

@Composable
private fun CatalogArtwork(
    artwork: Artwork?,
    width: Int,
    modifier: Modifier,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    rounded: Boolean = true,
    scale: ContentScale = ContentScale.Crop,
) {
    val bitmap by produceState<ImageBitmap?>(null, artwork?.id, width) {
        value = null
        val bytes = artwork?.let { model.artwork(it.id, width) }
        if (bytes != null) value = withContext(Dispatchers.Default) { decodeImage(bytes) }
    }
    Box(modifier.then(if (rounded) Modifier.clip(RoundedCornerShape(10.dp)) else Modifier).background(if (scale == ContentScale.Fit) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant)) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = scale) }
    }
}

@Composable
private fun Status(message: String, error: Boolean = false) {
    Text(
        message,
        Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
