package io.nahhasio.client

import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.SurfaceKind

import io.nahhasio.client.ui.ViewerChip
import io.nahhasio.client.ui.ViewerCatalogSearch
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerSurfaceTokens
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.viewerLine
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.TorrentSourceChoice

@Composable
internal fun TorrentSourcePage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val picker = state.torrent ?: return
    val choices = picker.choices
    val sources = choices?.sources.orEmpty()
    var overrideFilters by remember(picker.target) { mutableStateOf<TorrentFilters?>(null) }
    val filters = overrideFilters ?: remember(sources) {
        val arabic = sources.filter { "ar" in it.languages() }
        TorrentFilters(language = "ar".takeIf { arabic.isNotEmpty() },
            resolution = arabic.ifEmpty { sources }.mapNotNull { it.resolution }.maxOrNull())
    }
    val results = remember(filters, sources) { filters.apply(sources) }
    val route = state.work
    val detail = route?.detail
    val title = detail?.displayTitle().orEmpty()
    val part = detail?.installments?.firstOrNull { it.id == picker.target.installmentId }
    val episode = part?.episodes?.firstOrNull { it.id == picker.target.episodeId }
    val targetName = (episode?.displayTitle() ?: part?.title)?.takeUnless { it.isBlank() || it == title }
    val linked = detail?.playbackChoice(picker.target.installmentId, picker.target.episodeId)?.linked == true
    val transfer = state.transfer?.takeIf {
        it.workId == picker.target.workId && it.installmentId == picker.target.installmentId && it.episodeId == picker.target.episodeId
    }
    val installed = if (picker.downloading) state.downloadFor(
        picker.target.workId, picker.target.installmentId, picker.target.episodeId,
    ) else null
    val initialLoading = installed == null && choices == null && state.busy && !state.preparingTorrent
    val still by rememberCatalogBitmap(episode?.still ?: detail?.banner ?: detail?.poster, 1280, model, decodeImage)
    val logo by rememberCatalogBitmap(detail?.logo, 640, model, decodeImage)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(horizontal = layout.gutter)) {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                WorkBack(model::back, if (route?.inlineEpisode == true) "العودة إلى الحلقات" else "العودة إلى التفاصيل",
                    Modifier.weight(1f, fill = false))
                if (!initialLoading && installed == null) WorkButton(if (state.error == null) "تحديث" else "إعادة البحث",
                    ViewerGlyph.Reset, model::refreshTorrentSources,
                    enabled = !state.busy)
            }
            AnimatedContent(initialLoading, Modifier.fillMaxSize(),
                transitionSpec = {
                    (fadeIn(tween(265, delayMillis = 35)) +
                        slideInVertically(tween(335, easing = FastOutSlowInEasing)) { it / 22 })
                        .togetherWith(fadeOut(tween(145)))
                }, label = "Source discovery") { loading ->
                if (loading) {
                    SourceDiscoveryStill(title, targetName, still, logo, picker.downloading)
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 7.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item(key = "source-context") { SourcePageContext(title, targetName, still, picker.downloading) }
                        if (installed != null) {
                            item("download-ready") {
                                SourceNotice("اكتمل التنزيل · ${sourceSizeLabel(installed.size)}")
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    WorkButton("شاهد من الجهاز", ViewerGlyph.Play, { model.openDeviceDownload(installed) },
                                        enabled = !state.busy, primary = true)
                                    WorkButton("فتح التنزيلات", ViewerGlyph.Download, { model.navigate(ViewerDestination.Downloads) })
                                }
                            }
                            state.error?.let { error -> item("device-error") { SourceNotice(error.message, error = true) } }
                            return@LazyColumn
                        }
                        if (state.busy) item(key = "source-busy") {
                            SourceNotice(if (state.preparingTorrent) "بانتظار بيانات الفيديو من أقران التورنت…" else "جارٍ تحديث المصادر…", busy = true)
                        }
                        state.error?.let { error -> item(key = "source-error") { SourceNotice(error.message, error = true) } }
                        if (choices?.partial == true) item(key = "source-partial") {
                            SourceNotice("بعض المزوّدين غير متاحين. يمكنك استخدام المصادر المتوفرة.")
                        }
                        if (picker.downloading && transfer != null) item("device-transfer") {
                            DeviceTransferStatus(transfer, model, showChooseSource = false)
                        }
                        if (linked && !picker.downloading) item(key = "source-linked") {
                            PlaybackSourceCard(PlaybackSourceFace("ملف مكتبة المنزل", "متاح لهذا الإصدار"),
                                onPlay = if (state.busy) null else ({
                                    model.playWork(picker.target.installmentId, picker.target.episodeId)
                                }))
                        }
                        if (sources.isNotEmpty()) item(key = "source-filters") {
                            SourcePageFilters(sources, filters, results.size) { overrideFilters = it }
                        }
                        if (!state.busy && state.error == null && (!linked || picker.downloading) && choices?.sources?.isEmpty() == true) {
                            item(key = "source-empty") { SourceNotice(ViewerError.NoTorrentSource.message) }
                        }
                        if (sources.isNotEmpty() && results.isEmpty()) item(key = "source-no-match") {
                            SourceNotice("لا توجد مصادر تطابق التصفية.")
                        }
                        torrentSourceRows(results, filters) { source ->
                            val selected = source.id == picker.selectedId
                            SourceResultCard(source, active = selected, status = when {
                                selected && picker.downloading && transfer?.running == true -> "جارٍ التنزيل"
                                selected && state.preparingTorrent -> "جارٍ الاتصال"
                                selected && state.error != null -> "إعادة المحاولة"
                                else -> null
                            }, downloading = picker.downloading,
                                onPlay = if (state.busy || picker.downloading && state.transfer?.running == true) null else ({
                                    if (picker.downloading) model.downloadTorrent(source.id) else model.playTorrent(source.id)
                                }))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceDiscoveryStill(title: String, episode: String?, still: ImageBitmap?, logo: ImageBitmap?, downloading: Boolean) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val short = maxHeight < 405.dp
        LazyColumn(Modifier.widthIn(max = if (short) 400.dp else 570.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 15.dp)) {
            item {
                Box(Modifier.fillMaxWidth().widthIn(max = 570.dp).aspectRatio(if (short) 2.45f else 16f / 9f)
                    .clip(RoundedCornerShape(20.dp)).background(colors.surface), contentAlignment = Alignment.Center) {
                    SourceStill(still, Modifier.matchParentSize().background(
                        Brush.linearGradient(listOf(colors.surfaceVariant, colors.background))))
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = .23f), Color.Black.copy(alpha = .66f)))))
                    if (logo != null) {
                        Image(logo, title, Modifier.fillMaxWidth(.56f).height(if (short) 56.dp else 95.dp),
                            contentScale = ContentScale.Fit)
                    } else if (title.isNotBlank()) {
                        Text("⁨$title⁩", Modifier.padding(18.dp), color = Color.White, textAlign = TextAlign.Center,
                            style = if (short) type.titleLarge else type.headlineMedium, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (episode != null) item {
                Text("⁨$episode⁩", style = type.titleMedium, textAlign = TextAlign.Center, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
            }
            item {
                Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    LinearProgressIndicator(Modifier.width(118.dp), color = colors.onSurface,
                        trackColor = colors.onSurface.copy(alpha = .14f))
                    Text(if (downloading) "جارٍ البحث عن مصادر التنزيل" else "جارٍ البحث عن مصادر المشاهدة", color = colors.onSurfaceVariant, style = type.bodyMedium,
                        textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun SourceStill(still: ImageBitmap?, modifier: Modifier) {
    AnimatedContent(still, modifier, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
        label = "Source episode artwork") { image ->
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ViewerIcon(ViewerGlyph.Layers, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f), Modifier.size(24.dp))
        }
    }
}

@Composable
private fun SourcePageContext(title: String, episode: String?, still: ImageBitmap?, downloading: Boolean) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (still != null) SourceStill(still, Modifier.width(105.dp).aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(10.dp)).background(colors.surface))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (title.isNotBlank()) Text("⁨$title⁩", color = colors.onSurfaceVariant, style = type.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (downloading) "اختر مصدر التنزيل إلى هذا الجهاز" else "اختر مصدر المشاهدة", Modifier.semantics { heading() }, style = type.titleLarge)
            episode?.let { Text("⁨$it⁩", style = type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun SourcePageFilters(
    sources: List<TorrentSourceChoice>, filters: TorrentFilters, count: Int, update: (TorrentFilters) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val searchFocus = remember { FocusRequester() }
    val providers = remember(sources) { sources.map { it.provider }.distinct() }
    val resolutions = remember(sources) { sources.mapNotNull { it.resolution }.distinct().sortedDescending() }
    val languages = remember(sources) { sources.flatMap { it.languages() }.distinct().sortedBy(::languageMarker) }
    val audio = remember(sources) { sources.mapNotNull { it.audioTag }.distinct() }
    val codecs = remember(sources) { sources.mapNotNull { it.codec }.distinct().sorted() }
    Surface(shape = Design.current.shape(SurfaceKind.Card), color = Design.current.colors.panel,
        border = BorderStroke(1.dp, viewerLine)) {
        Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val search: @Composable (Modifier) -> Unit = { modifier ->
                ViewerCatalogSearch(filters.query, { update(filters.copy(query = it.take(100))) }, searchFocus,
                    submit = {}, modifier = modifier, hint = "ابحث بالترميز أو الجودة أو اللغة…")
            }
            val actions: @Composable (Modifier) -> Unit = { modifier ->
                FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(5.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (filters != TorrentFilters()) WorkButton("مسح", ViewerGlyph.Close, { update(TorrentFilters()) })
                    ViewerChoice("الترتيب", filters.sort, TorrentSort.entries, { it.label }, Modifier.width(148.dp),
                        leading = ViewerGlyph.Sort) { update(filters.copy(sort = it)) }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 680.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                        search(Modifier.weight(1f))
                        actions(Modifier.widthIn(max = 350.dp))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        search(Modifier.fillMaxWidth())
                        actions(Modifier.fillMaxWidth())
                    }
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text("⁦$count⁩", Modifier.clip(CircleShape).background(colors.onSurface.copy(alpha = .08f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clearAndSetSemantics { contentDescription = "$count مصدر" },
                    style = type.labelLarge, color = colors.onSurfaceVariant)
                if (resolutions.isNotEmpty()) ViewerChoice("الجودة", filters.resolution, listOf(null) + resolutions,
                    { it?.let { value -> "⁦${value}p⁩" } ?: "كل الجودات" }, Modifier.width(128.dp)) {
                    update(filters.copy(resolution = it))
                }
                if (providers.size > 1 || filters.provider != null) ViewerChoice("المزوّد", filters.provider, listOf(null) + providers,
                    { it ?: "كل المزوّدين" }, Modifier.width(142.dp)) { update(filters.copy(provider = it)) }
                if (languages.isNotEmpty() || filters.language != null) ViewerChoice("اللغة", filters.language, listOf(null) + languages,
                    { it?.let(::languageMarker) ?: "كل اللغات" }, Modifier.width(142.dp)) { update(filters.copy(language = it)) }
                if (audio.isNotEmpty() || filters.audioTag != null) ViewerChoice("الصوت", filters.audioTag, listOf(null) + audio,
                    { it?.let(::audioLabel) ?: "كل أنواع الصوت" }, Modifier.width(142.dp)) { update(filters.copy(audioTag = it)) }
                if (codecs.isNotEmpty() || filters.codec != null) ViewerChoice("الترميز", filters.codec, listOf(null) + codecs,
                    { it ?: "كل الترميزات" }, Modifier.width(142.dp)) { update(filters.copy(codec = it)) }
                if (sources.any { it.hdr } || filters.hdrOnly) ViewerChip(selected = filters.hdrOnly,
                    onClick = { update(filters.copy(hdrOnly = !filters.hdrOnly)) }, label = { Text("⁦HDR⁩") })
            }
        }
    }
}

@Composable
internal fun SourceResultCard(source: TorrentSourceChoice, active: Boolean, status: String?, playing: Boolean = false, downloading: Boolean = false, onPlay: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val design = Design.current
    val p = design.colors
    val shape = design.shape(SurfaceKind.Card)
    val input = remember { MutableInteractionSource() }
    val focused by input.collectIsFocusedAsState()
    val hovered by input.collectIsHoveredAsState()
    val languages = source.reportedLanguages.orEmpty().distinct()
    Surface(
        modifier = Modifier.fillMaxWidth().then(if (onPlay == null) Modifier else Modifier.clip(shape)
            .hoverable(input).pointerHoverIcon(PointerIcon.Hand)
            .clickable(input, null, role = Role.Button, onClickLabel = status ?: if (downloading) "تنزيل من هذا المصدر" else "تشغيل المصدر", onClick = onPlay))
            .semantics { selected = active },
        shape = shape,
        color = if (active || focused || hovered) p.raised else p.panel,
        border = BorderStroke(if (focused) 2.dp else 1.dp, if (focused || active || (hovered && design.phantom)) p.accent else p.line),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(73.dp).heightIn(min = 45.dp).clip(design.shape(SurfaceKind.Control))
                    .background(if (design.phantom) p.accent.copy(alpha = .13f) else p.raised).padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(source.resolution?.let { "⁦${it}p⁩" } ?: "غير محددة",
                        style = if (source.resolution == null) type.labelSmall else type.titleMedium,
                        color = if (design.phantom) p.accent else p.ink, maxLines = 1)
                    if (source.hdr) Text("⁦HDR⁩", style = type.labelSmall, color = colors.onSurfaceVariant)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("⁨${source.provider}⁩", style = type.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val facts = listOfNotNull(source.codec?.let { "⁦$it⁩" }, source.sizeBytes?.let(::sourceSizeLabel),
                        source.seeders?.let { "⁦$it⁩ مشارك" })
                    if (facts.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        facts.forEach { Text(it, color = colors.onSurfaceVariant, style = type.labelMedium) }
                    }
                }
                val vividAction = design.phantom && (active || focused || hovered)
                val playInk = if (vividAction) p.onAccent else p.ink
                Box(Modifier.size(40.dp).clip(design.shape(SurfaceKind.Control, 1))
                    .background(if (vividAction) p.accent else p.raised),
                    contentAlignment = Alignment.Center) {
                    if (active && onPlay == null && status != null && !playing) {
                        CircularProgressIndicator(Modifier.size(17.dp), color = playInk, strokeWidth = 2.dp)
                    } else {
                        ViewerIcon(if (onPlay != null && downloading) ViewerGlyph.Download else if (onPlay != null) ViewerGlyph.FilledPlay else if (active) ViewerGlyph.Check else ViewerGlyph.Layers,
                            if (onPlay != null || active) playInk else p.muted, Modifier.size(17.dp))
                    }
                }
            }
            if (languages.isNotEmpty() || source.englishInferred == true || status != null || source.audioTag != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    status?.let { SourceTag(it, emphasized = playing) }
                    source.audioTag?.let { SourceTag(audioLabel(it), emphasized = true) }
                    languages.forEach { code ->
                        SourceTag(listOfNotNull(languageFlag(code), languageMarker(code)).joinToString(" "))
                    }
                    if (source.englishInferred == true && "en" !in languages) SourceTag("≈ الإنجليزية (ترجيح)")
                }
            }
        }
    }
}

@Composable
private fun SourceTag(label: String, emphasized: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(label, Modifier.clip(Design.current.shape(SurfaceKind.Control, 1))
        .background(colors.onSurface.copy(alpha = if (emphasized) .16f else .07f))
        .padding(horizontal = 8.dp, vertical = 3.dp), color = if (emphasized) colors.onSurface else colors.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall)
}

private fun languageFlag(code: String): String? = when (code) {
    "ar" -> "🌐"
    "en" -> "🇬🇧"
    "es" -> "🇪🇸"
    "ja" -> "🇯🇵"
    "fr" -> "🇫🇷"
    "de" -> "🇩🇪"
    "ko" -> "🇰🇷"
    "zh" -> "🌐"
    "hi" -> "🇮🇳"
    else -> null
}
