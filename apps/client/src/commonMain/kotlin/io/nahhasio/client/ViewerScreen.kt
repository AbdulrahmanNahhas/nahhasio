package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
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
) {
    val library = state.library ?: return
    if (state.viewerName == null) {
        SignIn(state, library, brand, model)
        return
    }

    val grid = rememberLazyGridState()
    var query by remember { mutableStateOf(state.browse.query) }
    var returnFocus by remember { mutableStateOf<String?>(null) }
    val page = state.browse.page
    LaunchedEffect(page?.page, state.browse.query) {
        if (page != null) grid.scrollToItem(0)
    }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.work != null) TextButton(onClick = model::back) { Text("العودة") }
            else Text("تصفّح", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = model::logout) { Text("تسجيل الخروج") }
        }
        if (state.busy) Status("جارٍ تحميل المحتوى…")
        state.error?.let { Status(it.message, error = true) }
        val route = state.work
        if (route == null) {
            Browse(
                state, model, grid, query, { query = it.take(100) }, decodeImage,
                returnFocus = returnFocus,
                focused = { returnFocus = null },
                openWork = { id ->
                    returnFocus = id
                    model.openWork(id)
                },
            )
        } else {
            if (route.detail == null && !state.busy) {
                TextButton(onClick = { model.openWork(route.id) }) { Text("إعادة المحاولة") }
            }
            route.detail?.let { detail -> Work(detail, route, model, decodeImage) }
        }
    }
}

@Composable
private fun SignIn(state: ViewerState, library: SavedLibrary, brand: ImageBitmap?, model: ViewerViewModel) {
    var email by remember(library.origin) { mutableStateOf("") }
    var password by remember(library.origin) { mutableStateOf("") }
    val submit = {
        if (!state.busy && email.isNotBlank() && password.isNotEmpty()) {
            model.login(email, password)
            password = ""
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(
            Color(0xFF08202D), Color(0xFF05090D), Color(0xFF0C0D17),
        ))),
        contentPadding = PaddingValues(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (brand != null) Image(brand, null, Modifier.size(56.dp))
                Text("نحّاسيو", style = MaterialTheme.typography.headlineLarge)
            }
        }
        item {
            Column(
                Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "من يشاهد؟",
                    Modifier.fillMaxWidth().semantics { heading() },
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    "سجّل الدخول إلى مكتبتك.",
                    Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    val text = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it.take(254) },
                        label = { Text("البريد الإلكتروني") },
                        modifier = Modifier.fillMaxWidth(),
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
                }
                state.error?.let { Status(it.message, error = true) }
                OutlinedButton(
                    onClick = submit,
                    enabled = !state.busy && email.isNotBlank() && password.isNotEmpty(),
                ) { Text(if (state.busy) "يرجى الانتظار…" else "الدخول بالبريد الإلكتروني") }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("⁨${library.name}⁩", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = model::changeLibrary, enabled = !state.busy) { Text("تغيير المكتبة") }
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
    returnFocus: String?,
    focused: () -> Unit,
    openWork: (String) -> Unit,
) {
    val current = state.browse
    val page = current.page
    val search = { model.browse(query) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            query, changeQuery, Modifier.weight(1f),
            label = { Text("ابحث في المكتبة") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
        )
        OutlinedButton(onClick = search, enabled = !state.busy) { Text("بحث") }
    }
    if (page == null) {
        if (!state.busy) TextButton(onClick = search) { Text("إعادة المحاولة") }
        return
    }
    if (page.items.isEmpty() && !state.busy) Status("لا توجد نتائج.")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${page.total} عمل", color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(
            onClick = { model.browse(current.query, page.page - 1) },
            enabled = !state.busy && page.page > 1,
        ) { Text("السابق") }
        TextButton(
            onClick = { model.browse(current.query, page.page + 1) },
            enabled = !state.busy && page.page.toLong() * browsePageSize < page.total,
        ) { Text("التالي") }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(144.dp),
        state = grid,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(page.items) { entry ->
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
    }
}

@Composable
private fun Work(detail: WorkDetail, route: WorkRoute, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?) {
    val episode = route.episode
    val title = detail.titleAr?.takeIf { it.isNotBlank() } ?: detail.canonicalTitle
    val workList = rememberLazyListState()
    val episodeList = rememberLazyListState()
    LazyColumn(
        state = if (episode == null) workList else episodeList,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))) {
                val image = if (episode == null) detail.banner ?: detail.poster else episode.still
                val background = MaterialTheme.colorScheme.background
                if (image != null) {
                    CatalogArtwork(image, 640, Modifier.matchParentSize(), model, decodeImage)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        listOf(background.copy(alpha = 0.66f), background),
                    )))
                }
                Column(
                    Modifier.widthIn(max = 680.dp).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("⁨$title⁩", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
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
                    Text((episode?.summary ?: detail.summary).ifBlank { "لا يوجد ملخص." })
                }
            }
        }
        if (episode == null) {
            detail.installments.forEach { part ->
                item {
                    Text(
                        part.title.ifBlank { "الجزء ⁦${part.position}⁩" },
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                items(part.episodes.size) { index ->
                    val entry = part.episodes[index]
                    TextButton(onClick = { model.openEpisode(entry.id) }) {
                        val label = listOfNotNull(episodeLabel(entry.number), entry.title?.takeIf { it.isNotBlank() })
                        Text(label.joinToString(" · "))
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
