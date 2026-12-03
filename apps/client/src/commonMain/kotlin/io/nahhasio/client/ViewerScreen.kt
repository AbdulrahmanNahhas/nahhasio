package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
        else Catalog(state, model, decodeImage, layout, player)
    }
}

@Composable
private fun Catalog(
    state: ViewerState,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    layout: ViewerLayout,
    player: (@Composable (ServerPlayback, Double, (Double) -> Unit, () -> Unit) -> Unit)?,
) {
    val grid = rememberLazyGridState()
    var query by remember { mutableStateOf(state.browse.query) }
    var returnFocus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.browse.page?.page, state.browse.query) {
        grid.requestScrollToItem(0)
    }
    Column(
        Modifier.widthIn(max = layout.contentWidth).fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val route = state.work
        if (route == null) {
            Browse(
                state, model, grid, query, { query = it.take(100) }, decodeImage,
                layout = layout,
                returnFocus = returnFocus,
                focused = { returnFocus = null },
                openWork = { id ->
                    returnFocus = id
                    model.openWork(id)
                },
            )
        } else {
            val workList = rememberLazyListState()
            val episodeList = rememberLazyListState()
            if (state.playback != null && player != null) {
                player(state.playback, state.playbackStart, model::reportPosition, model::back)
                return@Column
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = layout.gutter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = model::back) { Text("العودة") }
                TextButton(onClick = model::logout) { Text("تسجيل الخروج") }
            }
            if (state.torrent?.visible == true) {
                TorrentSourcePanel(state, model, layout)
                return@Column
            }
            if (state.busy) Status("جارٍ تحميل المحتوى…")
            state.error?.let { Status(it.message, error = true) }
            if (route.detail == null && !state.busy) {
                TextButton(onClick = { model.openWork(route.id) }) { Text("إعادة المحاولة") }
            }
            route.detail?.let { detail ->
                Work(detail, route, model, decodeImage, layout, workList, episodeList, player != null)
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
    val spacing = if (layout.short) 12.dp else 22.dp
    LazyColumn(
        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(
            Color(0xFF08202D), Color(0xFF05090D), Color(0xFF0C0D17),
        ))),
        contentPadding = PaddingValues(horizontal = layout.gutter, vertical = spacing),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterVertically),
    ) {
        item {
            Column(
                Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (brand != null) Image(brand, null, Modifier.size(if (layout.short) 42.dp else 56.dp))
                    Text("نحّاسيو", style = if (layout.short) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge)
                }
                Text(
                    if (entering) "تسجيل الدخول" else "من يشاهد؟",
                    Modifier.semantics { heading() },
                    textAlign = TextAlign.Center,
                    style = if (layout.short) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                )
                if (entering) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(if (layout.short) 12.dp else 20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val text = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it.take(254) },
                                label = { Text("البريد الإلكتروني") },
                                modifier = Modifier.fillMaxWidth().focusRequester(emailFocus),
                                enabled = !state.busy,
                                singleLine = true,
                                textStyle = text,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it.take(256) },
                                label = { Text("كلمة المرور") },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.busy,
                                singleLine = true,
                                textStyle = text,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { submit() }),
                            )
                            state.error?.let { Status(it.message, error = true) }
                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = submit,
                                enabled = !state.busy && email.isNotBlank() && password.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = Color(0xFF171717),
                                ),
                            ) { Text(if (state.busy) "جارٍ تسجيل الدخول…" else "الدخول بالبريد الإلكتروني") }
                            TextButton(
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                                enabled = !state.busy,
                                onClick = {
                                    password = ""
                                    restoreEntryFocus = true
                                    entering = false
                                },
                            ) { Text("العودة") }
                        }
                    }
                    LaunchedEffect(Unit) { emailFocus.requestFocus() }
                } else {
                    OutlinedButton(
                        onClick = { entering = true },
                        modifier = Modifier.focusRequester(entryFocus),
                        enabled = !state.busy,
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                Modifier.size(if (layout.short) 36.dp else 48.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                    .semantics { hideFromAccessibility() },
                                contentAlignment = Alignment.Center,
                            ) { Text("+", style = MaterialTheme.typography.titleLarge) }
                            Text("الدخول بالبريد الإلكتروني")
                        }
                    }
                    LaunchedEffect(restoreEntryFocus) {
                        if (restoreEntryFocus) {
                            entryFocus.requestFocus()
                            restoreEntryFocus = false
                        }
                    }
                    state.error?.let { Status(it.message, error = true) }
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("المكتبة المختارة", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "⁨${library.name}⁩",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(onClick = model::changeLibrary, enabled = !state.busy) { Text("تغيير المكتبة") }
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
    returnFocus: String?,
    focused: () -> Unit,
    openWork: (String) -> Unit,
) {
    val current = state.browse
    val page = current.page
    val search = { model.browse(query) }
    val searchField: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                query, changeQuery, Modifier.weight(1f),
                label = { Text("ابحث في المكتبة") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
            )
            OutlinedButton(onClick = search, enabled = !state.busy) { Text("بحث") }
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(layout.posterMinWidth),
        state = grid,
        contentPadding = PaddingValues(horizontal = layout.gutter, vertical = if (layout.short) 8.dp else 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "browse-header", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(if (layout.short) 4.dp else 12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "تصفّح", Modifier.semantics { heading() },
                            style = if (layout.short) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                        )
                        if (page != null && !layout.short) {
                            Text("عدد الأعمال: ⁦${page.total}⁩", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (!layout.narrow) searchField(Modifier.weight(1.35f))
                    TextButton(onClick = model::logout) { Text("تسجيل الخروج") }
                }
                if (layout.narrow) searchField(Modifier.fillMaxWidth())
                if (state.busy) Status("جارٍ تحميل المحتوى…")
                state.error?.let { Status(it.message, error = true) }
                if (page == null && !state.busy) TextButton(onClick = search) { Text("إعادة المحاولة") }
                if (page?.items?.isEmpty() == true && !state.busy) Status("لا توجد نتائج.")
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
            Surface(
                onClick = { openWork(work.id) },
                modifier = Modifier.focusRequester(focus),
                enabled = !state.busy,
                shape = RoundedCornerShape(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CatalogArtwork(work.poster, 320, Modifier.fillMaxWidth().aspectRatio(2f / 3), model, decodeImage)
                    Text(
                        "⁨$title⁩",
                        Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp).heightIn(min = 40.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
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
    LazyColumn(
        state = if (episode == null) workList else episodeList,
        contentPadding = PaddingValues(horizontal = layout.gutter, vertical = if (layout.short) 4.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (layout.short) 8.dp else 16.dp),
    ) {
        item(key = "work-hero") {
            val image = if (episode == null) detail.banner ?: detail.poster else episode.still
            Box(
                Modifier.fillMaxWidth()
                    .heightIn(min = if (image == null) 0.dp else layout.heroHeight)
                    .clip(RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.BottomStart,
            ) {
                val background = MaterialTheme.colorScheme.background
                if (image != null) {
                    CatalogArtwork(image, if (layout.wide) 1280 else 640, Modifier.matchParentSize(), model, decodeImage)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to background.copy(alpha = 0.15f),
                        0.45f to background.copy(alpha = 0.7f),
                        1f to background,
                    )))
                    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                        listOf(Color.Transparent, background.copy(alpha = 0.75f)),
                    )))
                }
                Column(
                    Modifier.widthIn(max = 680.dp).padding(if (layout.short) 12.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "⁨$title⁩", Modifier.semantics { heading() },
                        style = when {
                            layout.short -> MaterialTheme.typography.headlineSmall
                            layout.wide -> MaterialTheme.typography.headlineLarge
                            else -> MaterialTheme.typography.headlineMedium
                        },
                    )
                    if (episode != null) {
                        val episodeTitle = episode.title?.takeIf { it.isNotBlank() } ?: episodeLabel(episode.number)
                        Text("⁨$episodeTitle⁩", style = MaterialTheme.typography.titleLarge)
                    }
                    val date = if (episode == null) detail.releaseYear?.toString() else episode.releaseDate
                    val age = episode?.classification?.age ?: detail.age
                    val metadata = listOfNotNull(date?.let { "⁦$it⁩" }, when {
                        age == "all" -> "للجميع"
                        age.isNotBlank() -> "⁦$age⁩"
                        else -> null
                    })
                    if (metadata.isNotEmpty()) Text(metadata.joinToString(" · "))
                }
            }
        }
        if (playTarget != null) {
            item(key = "play-linked") {
                Button(onClick = { model.playLinked(playTarget.id) }) { Text("تشغيل من المنزل") }
            }
        }
        if (torrentTarget != null) {
            item(key = "torrent-sources") {
                OutlinedButton(onClick = { model.openTorrentSources(torrentTarget.id) }) { Text("مصادر التورنت") }
            }
        }
        val summary = (episode?.summary ?: detail.summary).ifBlank { "لا يوجد ملخص." }
        item(key = "work-summary") {
            Text(summary, Modifier.widthIn(max = 720.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (episode == null) {
            detail.installments.forEach { part ->
                item(key = "part-${part.id}") {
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
                items(part.episodes.size, key = { "episode-${part.episodes[it].id}" }) { index ->
                    val entry = part.episodes[index]
                    Surface(
                        onClick = { model.openEpisode(entry.id) },
                        modifier = Modifier.widthIn(max = 920.dp).fillMaxWidth(),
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
) {
    val bitmap by produceState<ImageBitmap?>(null, artwork?.id, width) {
        value = null
        val bytes = artwork?.let { model.artwork(it.id, width) }
        if (bytes != null) value = withContext(Dispatchers.Default) { decodeImage(bytes) }
    }
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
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
