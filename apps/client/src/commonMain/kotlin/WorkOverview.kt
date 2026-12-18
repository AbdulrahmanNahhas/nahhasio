package io.nahhasio.client

import io.nahhasio.client.ui.SurfaceKind
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.ViewerField
import io.nahhasio.client.ui.ViewerFieldStyle
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.ViewerActionStyle
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerPill
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.WorkSectionLink
import io.nahhasio.client.ui.viewerLine
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.Artwork
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.RecommendationPage
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState
import io.nahhasio.client.api.model.Vocabulary
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun workCardColor(phantomColor: Color = Design.current.colors.panel): Color {
    val design = Design.current
    return if (design.phantom) phantomColor else design.colors.panel.copy(alpha = .87f)
}

@Composable
internal fun workCardBorder(phantomColor: Color = Design.current.colors.line): BorderStroke {
    val design = Design.current
    return BorderStroke(1.dp, if (design.phantom) phantomColor else design.colors.line.copy(alpha = .62f))
}

private val phantomWorkGlass = Color(0xDB17191B)

@Composable
internal fun WorkCommunity(detail: WorkDetail, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, layout: ViewerLayout, gutter: Dp) {
    val related by produceState<RecommendationPage?>(null, detail.id) {
        value = null
        try {
            value = model.workRecommendations(detail.id)
        } catch (_: ViewerException) {
            // Recommendation availability must not block the rest of the Work page.
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        val page = related
        if (page != null && page.items.isNotEmpty()) {
            ViewerDivider()
            val matches = page.matches.orEmpty().associateBy { it.workId }
            ViewerShelf("أعمال قد تعجبك", layout, inset = 0.dp, gap = 16.dp, edgeClearance = 12.dp) {
                items(page.items.filter { it.id != detail.id }.distinctBy { it.id }.take(12), key = { it.id }) { work ->
                    Column(Modifier.width(if (layout.narrow) 180.dp else 188.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CatalogCard(work, model, decodeImage, BrowseDisplay(), Modifier.fillMaxWidth()) { model.openWork(work.id) }
                        matches[work.id]?.let { match ->
                            val p = Design.current.colors
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                LinearProgressIndicator(
                                    progress = { (match.percentage / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.width(36.dp).height(3.dp), color = p.ink.copy(alpha = .72f),
                                    trackColor = p.ink.copy(alpha = .16f), drawStopIndicator = {},
                                )
                                Text("⁦${match.percentage}%⁩", color = p.muted, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkBackdrop(
    artwork: Artwork?, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, modifier: Modifier = Modifier,
    crossfade: Boolean = false,
) {
    val art by if (crossfade) produceState<ImageBitmap?>(null, artwork?.id, model) {
        value = loadEpisodeArtwork(artwork?.id, 320, model, decodeImage)
    } else rememberCatalogBitmap(artwork, 320, model, decodeImage)
    val background = MaterialTheme.colorScheme.background
    val shade = if (Design.current.phantom) .12f else 0f
    val backdrop: @Composable (ImageBitmap?, Modifier) -> Unit = { bitmap, fill ->
        if (bitmap != null) Image(bitmap, null, fill.graphicsLayer { scaleX = 1.17f; scaleY = 1.17f }
            .blur(60.dp), contentScale = ContentScale.Crop)
    }
    Box(modifier.fillMaxSize().clipToBounds().background(background)) {
        if (crossfade) Crossfade(art, Modifier.matchParentSize(), tween(420), label = "Episode backdrop") {
            backdrop(it, Modifier.fillMaxSize())
        } else backdrop(art, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to background.copy(alpha = .58f + shade), .48f to background.copy(alpha = .66f + shade),
            1f to background.copy(alpha = .78f + shade),
        )))
    }
}

@Composable
internal fun WorkTags(labels: List<String>, leading: ViewerGlyph? = null, compact: Boolean = false) {
    if (labels.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        labels.forEach {
            Surface(shape = CircleShape, color = Color(0x603D3D3F)) {
                Row(Modifier.padding(horizontal = if (compact) 9.dp else 12.dp, vertical = if (compact) 3.dp else 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (leading != null) ViewerIcon(leading, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(15.dp))
                    Text("⁨$it⁩", style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
internal fun WorkViewingCard(
    detail: WorkDetail, part: Installment?, choice: WorkPlaybackChoice?,
    viewing: WorkViewerState?, busy: Boolean, modifier: Modifier,
    onInfo: (WorkInfoSheet) -> Unit, requestWatch: (WorkWatchChange) -> Unit,
) {
    val summary = viewing?.summary
    val total = summary?.releasedUnits ?: 0
    val watched = summary?.watchedReleasedUnits ?: 0
    val done = workFullyWatched(viewing)
    val design = Design.current
    Surface(modifier, shape = design.shape(SurfaceKind.Card, 1), color = workCardColor(),
        border = workCardBorder(design.colors.line.copy(alpha = .62f))) {
        val mark: @Composable () -> Unit = {
            if (total > 0) WorkIconButton(if (done) "إلغاء تعيين العمل كمُشاهد" else "تعيين العمل كمُشاهد",
                ViewerGlyph.Tick, { requestWatch(WorkWatchChange(detail.displayTitle(), !done)) },
                Modifier.size(40.dp), enabled = !busy, active = done)
        }
        Column(Modifier.padding(if (done) 11.dp else 15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!done) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("التالي للمشاهدة", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium)
                        Text(choice?.episode?.displayTitle()
                            ?: detail.installments.firstOrNull { it.id == choice?.installmentId }?.displayTitle()
                            ?: part?.displayTitle() ?: detail.displayTitle(),
                            style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    mark()
                }
                if (total > 0) {
                    Text("شوهد ⁦$watched⁩ من ⁦$total⁩", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(progress = { (watched.toFloat() / total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), drawStopIndicator = {})
                }
                ViewerDivider()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(if (done) 5.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (done) mark()
                ViewerPill({ onInfo(WorkInfoSheet.Details) }, Modifier.weight(1f)) {
                    ViewerIcon(ViewerGlyph.Info, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(16.dp))
                    Text("تفاصيل العمل", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ViewerPill({ onInfo(WorkInfoSheet.Score) }, Modifier.weight(1f)) {
                    detail.score.rating?.let { WorkScoreBadge((it * 10).roundToInt()) }
                    Text("التقييم", maxLines = 1)
                }
            }
        }
    }
}

internal fun workFullyWatched(viewing: WorkViewerState?): Boolean =
    viewing?.summary?.isFullyWatched == true ||
        viewing?.units?.let { units -> units.isNotEmpty() && units.all { it.isPlayed } } == true

@Composable
internal fun WorkOverview(
    detail: WorkDetail, film: Installment?, gutter: Dp, layout: ViewerLayout, pageList: LazyListState,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, openGuide: () -> Unit,
    openReleaseInfo: () -> Unit, openDownload: (() -> Unit)?,
    savedEntry: SavedWorkEntry?, downloaded: DeviceDownload?,
    releases: (@Composable () -> Unit)?,
) {
    val moviesOnly = detail.installments.isNotEmpty() && detail.installments.all { it.kind == Installment.Kind.movie }
    if (layout.narrow) {
        CompactWorkOverview(detail, film, layout, model, decodeImage, openGuide, openReleaseInfo, releases,
            savedEntry = savedEntry, downloaded = downloaded)
        return
    }
    val creditsAnchor = remember { BringIntoViewRequester() }
    val releasesAnchor = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(start = gutter, end = gutter, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)) {
        val main: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                if (film == null) {
                    if (detail.summary.isNotBlank()) Text(detail.summary,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp, lineHeight = 34.sp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        WorkFacetChips((vocabularyChips(WorkFacet.Tones, detail.tones) +
                            vocabularyChips(WorkFacet.Tags, detail.tags)).take(8), model)
                        DeviceBadges(savedEntry, downloaded)
                    }
                    if (releases != null) {
                        ViewerDivider(Modifier.bringIntoViewRequester(releasesAnchor), color = viewerLine)
                        releases()
                    }
                } else {
                    FilmOverview(detail, film, layout, model, decodeImage, openReleaseInfo, openDownload, savedEntry, downloaded)
                }
                if (film != null) {
                    Box(Modifier.bringIntoViewRequester(creditsAnchor)) { WorkCredits(detail, model, decodeImage, layout) }
                }
            }
        }
        val side: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                WorkGuide(detail, null, openGuide)
                for (planet in detail.planets) {
                    val route = ViewerRoute.Detail.of(ViewerDetail.Planet, planet.id, planet.nameAr) ?: continue
                    val cover = planetBitmap(planet.slug, planet.artworkId, model, decodeImage)
                    PlanetCard(planet.nameAr, planet.icon, planet.primaryColor, planet.secondaryColor, cover, planetId = planet.id) {
                        model.navigate(route)
                    }
                }
                if (!moviesOnly && (releases != null || detail.contributions.isNotEmpty())) {
                    Surface(shape = Design.current.shape(SurfaceKind.Card, 1), color = workCardColor(phantomWorkGlass), border = workCardBorder(viewerLine)) {
                        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("أقسام العمل", Modifier.padding(horizontal = 9.dp, vertical = 7.dp), style = MaterialTheme.typography.titleMedium)
                            if (releases != null) WorkSectionLink("الأجزاء والإصدارات", ViewerGlyph.Layers) {
                                scope.launch { releasesAnchor.bringIntoView() }
                            }
                            if (detail.contributions.isNotEmpty()) WorkSectionLink("الاستوديوهات والأشخاص", ViewerGlyph.People) {
                                scope.launch { creditsAnchor.bringIntoView() }
                            }
                        }
                    }
                }
                WorkLinks(detail, model, relatedOnly = !moviesOnly)
            }
        }
        val content = Modifier.fillMaxWidth()
        if (layout.width >= 850.dp) StickyWorkColumns(pageList, main, side)
        else Column(content, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            side(Modifier.fillMaxWidth())
            main(Modifier.fillMaxWidth())
        }
        if (film == null) {
            Box(Modifier.bringIntoViewRequester(creditsAnchor)) { WorkCredits(detail, model, decodeImage, layout) }
        }
    }
}

@Composable
private fun CompactWorkOverview(
    detail: WorkDetail, film: Installment?, layout: ViewerLayout, model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?, openGuide: () -> Unit, openReleaseInfo: () -> Unit,
    releases: (@Composable () -> Unit)?,
    savedEntry: SavedWorkEntry?, downloaded: DeviceDownload?,
) {
    val p = Design.current.colors
    val summary = detail.summary.trim().ifBlank { film?.summary.orEmpty().trim() }
    var expanded by remember(detail.id) { mutableStateOf(false) }
    var truncated by remember(detail.id, summary) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = layout.gutter).padding(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (savedEntry != null || downloaded != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DeviceBadges(savedEntry, downloaded)
            }
        }
        if (summary.isNotBlank()) {
            Column {
                Text(summary, color = p.ink, style = MaterialTheme.typography.bodyLarge,
                    maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) truncated = it.hasVisualOverflow })
                if (truncated || expanded) {
                    ViewerAction(onClick = { expanded = !expanded }, style = ViewerActionStyle.Text,
                        useThemeShape = false, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(if (expanded) "عرض أقل" else "عرض المزيد", color = p.muted)
                    }
                }
            }
        }
        WorkCredits(detail, model, decodeImage, layout)
        CompactWorkTrailers(detail, model, decodeImage, layout)
        if (releases != null) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { releases() }
        Column {
            Text("تفاصيل العمل", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            val countries = detail.countries.map { it.labelAr.ifBlank { it.labelEn } }.filter(String::isNotBlank).distinct()
            val facts = workMetadataFacts(detail) + listOfNotNull(
                countries.takeIf { it.isNotEmpty() }?.let { "البلدان" to it.joinToString("، ") },
            )
            for ((label, value) in facts) {
                Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(label, Modifier.weight(1f), color = p.muted, style = MaterialTheme.typography.bodyMedium)
                    Text("⁨$value⁩", Modifier.weight(1f), color = p.ink, style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.End)
                }
                ViewerDivider(color = p.line.copy(alpha = .46f))
            }
            WorkSectionLink("دليل الوالدين", ViewerGlyph.Info, open = openGuide)
            if (film != null) WorkSectionLink("تفاصيل الإصدار", ViewerGlyph.Layers, open = openReleaseInfo)
        }
        if (detail.planets.isNotEmpty()) ViewerShelf("الكواكب", layout, inset = 0.dp) {
            items(detail.planets, key = { it.id }) { planet ->
                val route = ViewerRoute.Detail.of(ViewerDetail.Planet, planet.id, planet.nameAr)
                val cover = planetBitmap(planet.slug, planet.artworkId, model, decodeImage)
                PlanetCard(planet.nameAr, planet.icon, planet.primaryColor, planet.secondaryColor, cover,
                    Modifier.width(220.dp), planetId = planet.id) { route?.let(model::navigate) }
            }
        }
        WorkLinks(detail, model, relatedOnly = true)
    }
}

@Composable
private fun CompactWorkTrailers(
    detail: WorkDetail, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, layout: ViewerLayout,
) {
    val trailers = detail.trailers.orEmpty().distinctBy { it.id }
    if (trailers.isEmpty()) return
    val uri = LocalUriHandler.current
    val design = Design.current
    var failed by remember(detail.id) { mutableStateOf(false) }
    ViewerShelf("الإعلانات التشويقية", layout, open = { model.openWorkClips(detail) }, inset = 0.dp) {
        items(trailers, key = { it.id }) { trailer ->
            Column(Modifier.width(200.dp)
                .clip(design.shape(SurfaceKind.Card))
                .clickable(enabled = youtubeVideoId.matches(trailer.youtubeVideoId), onClickLabel = "فتح في يوتيوب") {
                    failed = runCatching { uri.openUri("https://www.youtube.com/watch?v=${trailer.youtubeVideoId}") }.isFailure
                }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(design.shape(SurfaceKind.Media)),
                    contentAlignment = Alignment.Center) {
                    CatalogArtwork(detail.banner ?: detail.poster, 480, Modifier.matchParentSize(), model, decodeImage, rounded = false)
                    Surface(shape = CircleShape, color = design.colors.canvas.copy(alpha = .88f)) {
                        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                            ViewerIcon(ViewerGlyph.FilledPlay, design.colors.ink, Modifier.size(18.dp))
                        }
                    }
                }
                Text("⁨${trailer.title}⁩", Modifier.padding(horizontal = 4.dp), maxLines = 2,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (failed) Status("تعذّر فتح الرابط.", error = true)
}

@Composable
private fun StickyWorkColumns(
    list: LazyListState, main: @Composable (Modifier) -> Unit, side: @Composable (Modifier) -> Unit,
) {
    Layout(content = { main(Modifier); side(Modifier) }, modifier = Modifier.fillMaxWidth()) { children, constraints ->
        val sideWidth = 256.dp.roundToPx()
        val gap = 30.dp.roundToPx()
        val topInset = 16.dp.roundToPx()
        val edgeInset = 12.dp.roundToPx()
        val mainWidth = (constraints.maxWidth - sideWidth - gap).coerceAtLeast(0)
        val body = children[0].measure(constraints.copy(minWidth = mainWidth, maxWidth = mainWidth))
        val rail = children[1].measure(constraints.copy(minWidth = sideWidth, maxWidth = sideWidth))
        val height = maxOf(body.height, rail.height)
        layout(constraints.maxWidth, height) {
            val viewport = list.layoutInfo
            val start = viewport.visibleItemsInfo.firstOrNull { it.key == "work-overview" }?.offset ?: 0
            // A tall sidebar scrolls until its bottom becomes visible, then sticks there.
            val pin = minOf(viewport.viewportStartOffset + edgeInset, viewport.viewportEndOffset - rail.height - edgeInset)
            val shift = (pin - start - topInset).coerceIn(0, height - rail.height)
            body.placeRelative(0, 0)
            rail.placeRelative(mainWidth + gap, shift)
        }
    }
}

@Composable
private fun FilmOverview(
    detail: WorkDetail, film: Installment, layout: ViewerLayout, model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?, openReleaseInfo: () -> Unit, openDownload: (() -> Unit)?,
    savedEntry: SavedWorkEntry?, downloaded: DeviceDownload?,
) {
    val posterId = film.artwork.firstOrNull { it.role.value == "poster" }?.id ?: detail.poster?.id
    val languages = languageChips(workLanguageCodes(detail, film))
    val terms = vocabularyChips(WorkFacet.Tones, detail.tones) + vocabularyChips(WorkFacet.Tags, detail.tags)
    val directors = detail.contributions.filter { it.kind == "person" && it.role == "director" && it.name.isNotBlank() }.distinctBy { it.id }
    val synopsis = detail.summary.trim().ifBlank { film.summary.trim() }
    Surface(shape = RoundedCornerShape(24.dp), color = workCardColor(phantomWorkGlass), border = workCardBorder(viewerLine)) {
        Row(Modifier.fillMaxWidth().padding(if (layout.narrow) 16.dp else 22.dp),
            horizontalArrangement = Arrangement.spacedBy(19.dp)) {
            if (posterId != null && !layout.narrow) {
                val poster by rememberCatalogBitmapId(posterId, 320, model, decodeImage)
                Surface(Modifier.width(if (layout.wide) 138.dp else 100.dp).aspectRatio(2f / 3f),
                    shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, viewerLine)) {
                    poster?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("عن الفيلم", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                if (synopsis.isNotBlank()) Text(synopsis,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 32.sp))
                WorkFacetChips(terms, model)
                ViewerDivider()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(21.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    (film.releaseDate ?: detail.releaseYear?.toString())?.let { WorkFact("تاريخ الإصدار", longReleaseDate(it)) }
                    WorkFact("نوع الفيلم", workFormat(detail))
                    if (languages.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("اللغات", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        WorkFacetChips(languages, model)
                    }
                    if (directors.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("الإخراج", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            directors.forEach { director ->
                                val route = ViewerRoute.Detail.of(ViewerDetail.Person, director.id, director.name)
                                Text("⁨${director.name}⁩",
                                    Modifier.then(if (route != null) Modifier.clickable { model.navigate(route) } else Modifier)
                                        .padding(vertical = 3.dp),
                                    style = MaterialTheme.typography.bodyLarge,
                                    textDecoration = if (route != null) TextDecoration.Underline else null)
                            }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WorkButton("تفاصيل الإصدار", ViewerGlyph.Info, openReleaseInfo)
                    DeviceBadges(savedEntry, downloaded)
                    if (openDownload != null) WorkButton("تنزيل", ViewerGlyph.Download, openDownload)
                }
            }
        }
    }
}

private val arabicMonths = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")

private fun longReleaseDate(value: String): String {
    val parts = value.split('-')
    if (parts.size != 3) return value
    val month = parts[1].toIntOrNull()?.let { arabicMonths.getOrNull(it - 1) } ?: return value
    val day = parts[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return value
    return "⁦$day⁩ $month ⁦${parts[0]}⁩"
}

@Composable
private fun WorkCredits(detail: WorkDetail, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, layout: ViewerLayout) {
    val credits = remember(detail.contributions) {
        detail.contributions.groupBy { it.kind to it.id }.values.sortedByDescending { it.first().kind == "organization" }
    }
    if (credits.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!layout.narrow) ViewerDivider()
        ViewerShelf("الاستوديوهات والأشخاص", layout, inset = 0.dp, gap = 17.dp, edgeClearance = 12.dp) {
            items(credits, key = { "${it.first().kind}:${it.first().id}" }) { roles ->
                val entity = roles.first()
                val studio = entity.kind == "organization"
                val route = ViewerRoute.Detail.of(if (studio) ViewerDetail.Studio else ViewerDetail.Person, entity.id, entity.name)
                val images = roles.flatMap { it.artwork }
                val artwork = (images.find { it.role.value == if (studio) "logo" else "profile" } ?: images.firstOrNull())
                val bitmap by rememberCatalogBitmapId(artwork?.id, 320, model, decodeImage)
                val roleLabels = roles.map { it.roleLabelAr.ifBlank { it.roleLabelEn.ifBlank { it.role } } }.distinct().joinToString("، ")
                val width = when {
                    layout.narrow && studio -> 144.dp
                    layout.narrow -> 115.dp
                    studio -> 220.dp
                    else -> 176.dp
                }
                EntityCard(entity.name, if (studio) EntityCardKind.Studio else EntityCardKind.Person, bitmap,
                    route?.let { { model.navigate(it) } }, Modifier.width(width), details = roleLabels, entityId = entity.id) {
                    Text(roleLabels,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    val languages = roles.flatMap { it.languages.orEmpty() }.distinct().map(::workLanguage)
                    if (languages.isNotEmpty()) Text(languages.joinToString("، "), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
internal fun WorkFact(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Text("⁨$value⁩", style = MaterialTheme.typography.bodyLarge)
    }
}

internal fun WorkDetail.displayTitle() = titleAr?.takeIf(String::isNotBlank) ?: canonicalTitle
internal fun workFormat(detail: WorkDetail) = if (detail.format.value == "animated") "رسوم متحركة" else "تمثيل حي"

// Fallbacks for older catalog entries whose Arabic label contains the canonical slug.
private val genreNames = mapOf(
    "action" to "أكشن", "adventure" to "مغامرة", "comedy" to "كوميديا", "crime" to "جريمة",
    "drama" to "دراما", "fantasy" to "فانتازيا", "historical" to "تاريخي", "horror" to "رعب",
    "mecha" to "ميكا", "music" to "موسيقى", "mystery" to "غموض", "psychological" to "نفسي",
    "romance" to "رومانسي", "science-fiction" to "خيال علمي", "slice-of-life" to "شريحة من الحياة",
    "sports" to "رياضة", "supernatural" to "خارق للطبيعة", "thriller" to "إثارة", "war" to "حرب",
)

internal fun Vocabulary.workGenreLabel() =
    labelAr.trim().takeIf { it.isNotEmpty() && !it.equals(slug, ignoreCase = true) } ?: genreNames[slug] ?: labelEn

internal fun workLanguageCodes(detail: WorkDetail, part: Installment?) =
    part?.languages.orEmpty().ifEmpty { detail.languages.orEmpty() }.filter(String::isNotBlank).distinct()

internal fun workLanguage(language: String) = when (language.lowercase().substringBefore('-')) {
            "ar", "ara" -> "العربية"
            "en", "eng" -> "الإنجليزية"
            "ja", "jpn" -> "اليابانية"
            "fr", "fra" -> "الفرنسية"
            "es", "spa" -> "الإسبانية"
            else -> language
    }
