package io.nahhasio.client

import io.nahhasio.client.ui.WorkSectionLink
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.IconButton
import io.nahhasio.client.ui.ViewerDialogFrame
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.SurfaceKind
import io.nahhasio.client.ui.ViewerDialog
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerPill
import io.nahhasio.client.ui.ViewerSurfaceTokens
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.WorkDetail
import kotlinx.coroutines.launch

internal enum class WorkInfoSheet(val label: String) {
    Details("تفاصيل العمل"), Release("تفاصيل الإصدار"), Score("التقييم"), Guide("دليل الوالدين"), ServerImport("استيراد إلى خادم المنزل"),
}

private val guideGreen = Color(0xFF72D8AA)
private val guideWarning = Color(0xFFEAC565)
private val guideDanger = Color(0xFFFF666B)

@Composable
internal fun WorkScoreBadge(score: Int, size: Dp = 25.dp, modifier: Modifier = Modifier) {
    Surface(modifier.semantics { contentDescription = "التقييم $score من 100" },
        shape = CircleShape, color = catalogScoreTone(score), contentColor = Color(0xFF140E06),
        border = BorderStroke(1.dp, Color.Black.copy(alpha = .15f))) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Text("⁦$score⁩", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun WorkGuide(detail: WorkDetail, episode: Episode?, open: () -> Unit) {
    val design = Design.current
    Surface(Modifier.fillMaxWidth(), shape = design.shape(SurfaceKind.Card, 1),
        color = workCardColor(), border = workCardBorder(design.colors.line.copy(alpha = .52f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            GuideHeader(detail, episode)
            GuideRisks(detail, episode, full = false)
            WorkSectionLink("تفاصيل دليل الوالدين", ViewerGlyph.Info, open = open)
        }
    }
}

@Composable
private fun GuideHeader(detail: WorkDetail, episode: Episode?) {
    val classification = episode?.classification
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text("دليل الوالدين", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(audienceLabel(classification?.audience?.value ?: detail.audience.value),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GuideAgeBadge(classification?.age ?: detail.age)
    }
}

@Composable
private fun GuideAgeBadge(age: String, full: Boolean = false) {
    val size = if (full) 48.dp else 36.dp
    val design = Design.current
    Surface(shape = design.shape(if (full) SurfaceKind.Card else SurfaceKind.Control),
        border = BorderStroke(1.dp, design.colors.accent.copy(alpha = .35f)), color = design.colors.raised) {
        Box(Modifier.sizeIn(minWidth = size, minHeight = size).padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center) {
            Text("⁦${workAge(age)}⁩", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun GuideRisks(detail: WorkDetail, episode: Episode?, full: Boolean) {
    val c = episode?.classification
    val risks = buildList {
        add(Triple("المحتوى الجنسي", ViewerGlyph.Heart, c?.sexualityRisk?.value ?: detail.sexualityRisk.value))
        add(Triple("العنف والسلوك", ViewerGlyph.Swords, c?.behavioralRisk?.value ?: detail.behavioralRisk.value))
        if (full) add(Triple("الألفاظ النابية والكحول", ViewerGlyph.Chat, null))
        add(Triple("الموضوعات العقدية", ViewerGlyph.Book, c?.theologyRisk?.value ?: detail.theologyRisk.value))
    }
    risks.forEach { (label, glyph, risk) ->
        val level = riskSegments(risk)
        val color = guideRiskColor(risk)
        Column(verticalArrangement = Arrangement.spacedBy(if (full) 7.dp else 5.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ViewerIcon(glyph, color, Modifier.size(if (full) 17.dp else 14.dp))
                Text(label, Modifier.weight(1f), style = if (full) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium)
                Text(guideRiskLabel(risk),
                    Modifier.background(color.copy(alpha = .12f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = color, style = MaterialTheme.typography.labelMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(5) {
                    Box(Modifier.weight(1f).height(if (full) 6.dp else 3.dp)
                        .background(if (it < level) color else MaterialTheme.colorScheme.onSurface.copy(alpha = .12f), RoundedCornerShape(2.dp)))
                }
            }
        }
    }
}

private fun riskSegments(risk: String?) = when (risk) { "low" -> 1; "medium" -> 2; "high" -> 4; else -> 0 }

internal fun guideRiskLabel(risk: String?) =
    when (risk) { "none" -> "لا يوجد"; "low" -> "منخفض"; "medium" -> "متوسط"; "high" -> "مرتفع"; else -> "غير مقيّم" }

@Composable
private fun guideRiskColor(risk: String?) = when (risk) {
    "low" -> guideGreen; "medium" -> guideWarning; "high" -> guideDanger
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
internal fun WorkInfoDialog(
    detail: WorkDetail, part: Installment?, episode: Episode?, sheet: WorkInfoSheet,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, dismiss: () -> Unit,
) {
    val maxWidth = when (sheet) {
        WorkInfoSheet.Details -> 880.dp
        WorkInfoSheet.Release -> 460.dp
        WorkInfoSheet.Score -> 780.dp
        else -> 510.dp
    }
    val viewport = LocalWindowInfo.current.containerSize
    val fullScreen = with(LocalDensity.current) { viewport.width.toDp() < 600.dp }
    val width = with(LocalDensity.current) { (viewport.width.toDp() - 36.dp).coerceIn(220.dp, maxWidth) }
    val height = with(LocalDensity.current) { (viewport.height.toDp() - 40.dp).coerceAtLeast(190.dp) }
    ViewerDialog(onDismissRequest = dismiss) {
            val closeFocus = remember { FocusRequester() }
            val isScore = sheet == WorkInfoSheet.Score
            val isGuide = sheet == WorkInfoSheet.Guide
            var showScoreHelp by remember(detail.id, sheet) { mutableStateOf(false) }
            val scroll = rememberScrollState()
            val scope = rememberCoroutineScope()
            LaunchedEffect(closeFocus) { closeFocus.requestFocus() }
            val frame = if (fullScreen) Modifier.fillMaxSize() else Modifier.width(width).heightIn(max = height)
            ViewerDialogFrame(frame.onPreviewKeyEvent {
                if (it.key != Key.Escape) false else {
                    if (it.type == KeyEventType.KeyDown) dismiss()
                    true
                }
            }, fullScreen = fullScreen) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(start = 26.dp, end = 19.dp, top = 14.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (isGuide) {
                            GuideAgeBadge(episode?.classification?.age ?: detail.age, full = true)
                        }
                        if (isScore) {
                            WorkScoreHeader(detail, showScoreHelp, {
                                showScoreHelp = !showScoreHelp
                                if (showScoreHelp) scope.launch { scroll.scrollTo(0) }
                            }, Modifier.weight(1f))
                        } else if (sheet == WorkInfoSheet.Release || sheet == WorkInfoSheet.Details) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(sheet.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold)
                                val title = if (sheet == WorkInfoSheet.Release) part?.displayTitle() else detail.displayTitle()
                                title?.let {
                                    Text("⁨$it⁩", style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis)
                                }
                            }
                        } else Column(Modifier.weight(1f)) {
                            Text(sheet.label,
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Text(when (sheet) {
                                WorkInfoSheet.Guide -> audienceLabel(episode?.classification?.audience?.value ?: detail.audience.value)
                                else -> detail.displayTitle()
                            }, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        IconButton(dismiss, Modifier.focusRequester(closeFocus).semantics { contentDescription = "إغلاق" }) {
                            ViewerIcon(ViewerGlyph.Close, MaterialTheme.colorScheme.onSurface, Modifier.size(20.dp))
                        }
                    }
                    ViewerDivider(Modifier.padding(horizontal = 22.dp), color = viewerLine)
                    Column(Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(21.dp),
                        verticalArrangement = Arrangement.spacedBy(if (isGuide) 22.dp else 16.dp)) {
                        when (sheet) {
                            WorkInfoSheet.Details -> WorkMetadata(detail, model)
                            WorkInfoSheet.Guide -> {
                                GuideRisks(detail, episode, full = true)
                                if (!detail.contentWarnings.isNullOrBlank() || !detail.analysisNotes.isNullOrBlank()) ViewerDivider()
                                detail.contentWarnings?.takeIf(String::isNotBlank)?.let {
                                    val risk = listOf(detail.sexualityRisk.value, detail.behavioralRisk.value).maxBy(::riskSegments)
                                    InfoNote("تنبيه المحتوى", it, ViewerGlyph.Warning, guideRiskColor(risk))
                                }
                                detail.analysisNotes?.takeIf(String::isNotBlank)?.let {
                                    InfoNote("ملاحظات التحليل", it, ViewerGlyph.Note, guideRiskColor(detail.theologyRisk.value))
                                }
                            }
                            WorkInfoSheet.Score -> WorkScore(detail, showScoreHelp)
                            WorkInfoSheet.Release -> part?.let {
                                ReleaseDetails(detail, it, model, decodeImage)
                                val viewer by model.state.collectAsState()
                                if (viewer.viewerIsAdmin && LinkedTarget.from(detail, it.id, episode?.id) != null) {
                                    WorkButton("استيراد فيديو إلى الخادم", ViewerGlyph.Upload,
                                        { model.showWorkInfo(WorkInfoSheet.ServerImport) })
                                }
                            }
                            WorkInfoSheet.ServerImport -> {
                                ServerImportOptions(detail, part, episode, model)
                            }
                        }
                    }
                }
            }
    }
}

@Composable
internal fun WorkFactGrid(
    facts: List<Pair<String, String>>, maxColumns: Int = 3, trailing: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = minOf(maxColumns, if (maxWidth >= 650.dp) 4 else if (maxWidth >= 345.dp) 3 else 2)
        val count = facts.size + if (trailing != null) 1 else 0
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            (0 until count).chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { index ->
                        Box(Modifier.weight(1f)) {
                            val fact = facts.getOrNull(index)
                            if (fact != null) WorkFact(fact.first, fact.second) else trailing?.invoke()
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MetadataHeading(title: String, icon: ViewerGlyph) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ViewerIcon(icon, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(17.dp))
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    }
}

internal fun workMetadataFacts(detail: WorkDetail): List<Pair<String, String>> {
    val dates = detail.installments.mapNotNull { it.releaseDate }.sorted()
    val first = dates.firstOrNull()
    val latest = dates.lastOrNull()?.takeUnless { it == first }
    val seasons = detail.installments.count { it.kind == Installment.Kind.season }
    val single = detail.installments.singleOrNull()
    val status = when {
        detail.installments.any { it.status == Installment.Status.airing } -> "airing"
        detail.installments.isNotEmpty() && detail.installments.all { it.status == Installment.Status.completed } -> "completed"
        detail.installments.any { it.status == Installment.Status.announced } -> "announced"
        else -> single?.status?.value
    }
    return listOfNotNull(
        (first?.replace('-', '/') ?: detail.releaseYear?.toString())?.let { "أول إصدار" to it },
        latest?.let { "آخر إصدار مسجّل" to it.replace('-', '/') },
        "نوع العمل" to workFormat(detail), statusLabel(status)?.let { "الحالة" to it },
        detail.age.takeIf(String::isNotBlank)?.let { "الفئة العمرية" to workAge(it) },
        "الجمهور" to audienceLabel(detail.audience.value),
        detail.installmentCount.takeIf { it > 0 }?.let { (if (seasons == it) "عدد المواسم" else "عدد الإصدارات") to it.toString() },
        seasons.takeIf { it > 0 && it != detail.installmentCount }?.let { "عدد المواسم" to it.toString() },
        detail.episodeCount.takeIf { it > 0 }?.let { "عدد الحلقات" to it.toString() },
        single?.runtimeMinutes?.let { (if (single.kind == Installment.Kind.season) "مدة الحلقة" else "مدة العرض") to "⁦$it⁩ دقيقة" },
    )
}

@Composable
private fun WorkMetadata(detail: WorkDetail, model: ViewerViewModel) {
    MetadataHeading("بيانات الإصدار", ViewerGlyph.Episodes)
    Surface(shape = Design.current.shape(SurfaceKind.Card, 1),
        color = Design.current.colors.raised.copy(alpha = .52f)) {
        Box(Modifier.fillMaxWidth().padding(14.dp)) { WorkFactGrid(workMetadataFacts(detail), 4) }
    }
    val trivia = detail.trivia.map(String::trim).filter(String::isNotBlank).distinct()
    if (trivia.isNotEmpty()) {
        MetadataHeading("حقائق ومعلومات", ViewerGlyph.Info)
        Surface(shape = Design.current.shape(SurfaceKind.Card), color = Design.current.colors.raised) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                trivia.forEachIndexed { index, fact ->
                    if (index > 0) ViewerDivider()
                    Text(fact, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    val genres = vocabularyChips(WorkFacet.Genres, detail.genres)
    val groups = listOf(
        vocabularyChips(WorkFacet.Tones, detail.tones), vocabularyChips(WorkFacet.Tags, detail.tags),
        languageChips(workLanguageCodes(detail, null)), vocabularyChips(WorkFacet.Countries, detail.countries),
        languageChips(detail.dubLanguages.orEmpty(), WorkFacet.DubLanguages),
    ).filter { it.isNotEmpty() }
    if (genres.isNotEmpty() || groups.isNotEmpty()) {
        MetadataHeading("التصنيفات", ViewerGlyph.Bookmark)
        Surface(shape = Design.current.shape(SurfaceKind.Card, 1),
        color = Design.current.colors.raised.copy(alpha = .52f)) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(14.dp)) {
                val columns = if (maxWidth >= 480.dp) 2 else 1
                val group: @Composable (List<WorkFacetChip>) -> Unit = { chips ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(chips.first().facet.label, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge)
                        WorkFacetChips(chips, model)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (genres.isNotEmpty()) group(genres)
                    groups.chunked(columns).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            row.forEach { chips -> Box(Modifier.weight(1f)) { group(chips) } }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
    if (detail.awards.isNotEmpty()) {
        val uri = LocalUriHandler.current
        MetadataHeading("الجوائز والتكريمات", ViewerGlyph.Award)
        Surface(shape = Design.current.shape(SurfaceKind.Card, 1),
        color = Design.current.colors.raised.copy(alpha = .52f)) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                detail.awards.forEachIndexed { index, award ->
                    if (index > 0) ViewerDivider()
                    val organization = award.organizationName.ifBlank { award.organization?.nameAr.orEmpty() }
                    val category = award.awardCategory?.nameAr?.takeIf(String::isNotBlank) ?: award.category
                    val source = releaseReference(award.sourceUrl) ?: releaseReference(award.ceremony?.sourceUrl)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(category.ifBlank { organization.ifBlank { "تكريم" } }, style = MaterialTheme.typography.titleMedium)
                                if (category.isNotBlank() && organization.isNotBlank()) Text(organization,
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            source?.let { WorkIconButton("مصدر التكريم", ViewerGlyph.External,
                                { runCatching { uri.openUri(it) } }, Modifier.size(ViewerSurfaceTokens.touchTarget)) }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            WorkTags(listOfNotNull(if (award.result.value == "winner") "فائز" else "مرشّح",
                                "تكريم بارز".takeIf { award.isFeatured }, (award.year ?: award.ceremony?.year)?.toString(),
                                detail.installments.firstOrNull { it.id == award.installmentId }?.displayTitle()), compact = true)
                        }
                        award.notes?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoNote(title: String, note: String, glyph: ViewerGlyph, color: Color) {
    Row(Modifier.fillMaxWidth().background(color.copy(alpha = .06f), RoundedCornerShape(12.dp)).padding(11.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Box(Modifier.size(29.dp).background(color.copy(alpha = .10f), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center) {
            ViewerIcon(glyph, color, Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp))
        }
    }
}

internal fun audienceLabel(audience: String) = when (audience) {
    "general" -> "عام"; "teen" -> "مراهقون"; "young-adult" -> "للشباب"; "adult" -> "للبالغين"; else -> audience
}
