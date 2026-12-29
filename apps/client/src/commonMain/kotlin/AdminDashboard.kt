package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.CatalogPage
import io.nahhasio.client.api.model.WorkSummary
import io.nahhasio.client.ui.*
import kotlinx.coroutines.delay

private enum class CatalogIssue(val wire: String?, val label: String) {
    All(null, "كل الأعمال"),
    ExternalIds("external-ids", "بلا معرّفات خارجية"),
    Tmdb("tmdb", "بلا معرّف TMDB للعمل"),
    Imdb("imdb", "بلا معرّف IMDb للعمل"),
    ArabicTitle("arabic-title", "بلا عنوان عربي"),
    Summary("summary", "بلا ملخص"),
    Genres("genres", "بلا أنواع فنية"),
    Tags("tags", "بلا وسوم"),
    Poster("poster", "بلا ملصق"),
    Banner("banner", "بلا لافتة"),
    Logo("logo", "بلا شعار"),
    Stills("stills", "صور حلقات ناقصة"),
    Unlinked("unlinked", "إصدارات أو حلقات بلا فيديو مسجّل"),
    MissingFiles("missing-files", "ملفات فيديو مسجّلة مفقودة"),
    UnreadableFiles("unreadable-files", "ملفات فيديو غير قابلة للقراءة"),
}

private enum class CatalogFormat(val wire: String?, val label: String) {
    All(null, "كل الصيغ"), Animated("animated", "رسوم متحركة"), LiveAction("live-action", "تمثيل حي"),
}

private enum class CatalogRelease(val wire: String?, val label: String) {
    All(null, "كل حالات الإصدار"),
    Completed("completed", "اكتملت الإصدارات المعروفة"),
    Ongoing("ongoing", "قيد العرض أو له إصدارات قادمة"),
    Announced("announced", "مُعلن ولم يبدأ عرضه"),
    Unknown("unknown", "حالة الإصدار غير محدّدة"),
}

internal enum class EditorialState(val wire: String?, val label: String) {
    All(null, "كل حالات التحرير"), Draft("draft", "مسودة"), InReview("in_review", "قيد المراجعة"),
    Approved("approved", "معتمد"), Published("published", "منشور"), Archived("archived", "مؤرشف"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminDashboard(
    model: ViewerViewModel, layout: ViewerLayout, decode: (ByteArray) -> ImageBitmap?, editVersion: Int,
    addWork: () -> Unit, openWork: (StudioTarget) -> Unit,
) {
    val api = model.settingsAdminApi() ?: return
    var library by rememberSaveable { mutableStateOf(BrowseLibrary.All) }
    var privacy by rememberSaveable { mutableStateOf(BrowsePrivacy.All) }
    var format by rememberSaveable { mutableStateOf(CatalogFormat.All) }
    var release by rememberSaveable { mutableStateOf(CatalogRelease.All) }
    var issue by rememberSaveable { mutableStateOf(CatalogIssue.All) }
    var workflow by rememberSaveable { mutableStateOf(EditorialState.All) }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(1) }
    var posters by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var result by remember(api, query, library, privacy, format, release, issue, workflow, page) { mutableStateOf<CatalogPage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val grid = rememberLazyGridState()
    fun changePage(next: Int = 1) {
        page = next
        grid.requestScrollToItem(0)
    }
    LaunchedEffect(api, query, library, privacy, format, release, issue, workflow, page, retry, editVersion) {
        error = null
        delay(150)
        runStudio({ error = it }) {
            val options = BrowseOptions(sort = if (query.isBlank()) BrowseSort.Updated else BrowseSort.Title,
                library = library, filters = BrowseFilters(privacy = privacy,
                    facets = listOfNotNull(
                        format.wire?.let { BrowseFacet("formats", include = listOf(it)) },
                        release.wire?.let { BrowseFacet("releaseStatuses", include = listOf(it)) },
                    )))
            val loaded = api.browse(query.trim(), page, options, editorIssue = issue.wire, editorWorkflow = workflow.wire)
            if (loaded.items.isEmpty() && page > 1) {
                val last = ((loaded.total.toLong() + loaded.pageSize - 1) / loaded.pageSize).toInt().coerceAtLeast(1)
                if (page > last) changePage(last) else result = loaded
            } else result = loaded
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 1360.dp).fillMaxSize().padding(horizontal = layout.gutter, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val active = listOfNotNull(
                format.label.takeUnless { format == CatalogFormat.All }, issue.label.takeUnless { issue == CatalogIssue.All },
                workflow.label.takeUnless { workflow == EditorialState.All },
            )
            val searchFocus = remember { FocusRequester() }
            val search: @Composable (Modifier) -> Unit = { modifier ->
                ViewerCatalogSearch(query, { query = it.take(160); changePage() }, searchFocus,
                    {}, modifier, "ابحث بالعنوان أو الاسم البديل…")
            }
            val heading: @Composable (Modifier) -> Unit = { modifier ->
                Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkIconButton("رجوع", ViewerGlyph.Back, model::back)
                    Text("إدارة الفهرس", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineSmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    if (layout.narrow) WorkIconButton("إضافة عمل", ViewerGlyph.Plus, addWork)
                    else WorkButton("إضافة عمل", ViewerGlyph.Plus, addWork, primary = true, compact = true)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 660.dp) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    heading(Modifier.weight(1f))
                    search(Modifier.widthIn(max = 410.dp).fillMaxWidth(.56f))
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    heading(Modifier.fillMaxWidth())
                    search(Modifier.fillMaxWidth())
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                ViewerChoice("قسم المكتبة", library, BrowseLibrary.entries, { it.label }, Modifier.width(164.dp)) {
                    library = it
                    changePage()
                }
                ViewerChoice("الظهور", privacy, BrowsePrivacy.entries, { it.label }, Modifier.width(152.dp)) {
                    privacy = it
                    changePage()
                }
                ViewerChoice("حالة الإصدار", release, CatalogRelease.entries, { it.label }, Modifier.width(230.dp)) {
                    release = it
                    changePage()
                }
                BrowseToolbarButton(if (active.isEmpty()) "خيارات المراجعة" else "خيارات المراجعة · ⁦${active.size}⁩",
                    { more = true }, leading = ViewerGlyph.Settings)
                ViewerTabs(listOf(false, true), posters, { if (it) "الملصقات" else "القائمة" },
                    glyph = { if (it) ViewerGlyph.Poster else ViewerGlyph.Table }, iconOnly = true) {
                    if (posters != it) {
                        posters = it
                        grid.requestScrollToItem(0)
                    }
                }
            }
            if (active.isNotEmpty()) Text(active.joinToString(" · "), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (more) ViewerDialog(onDismissRequest = { more = false }) {
                ViewerPagePanel(Modifier.widthIn(max = 440.dp).fillMaxWidth(.92f).heightIn(max = 490.dp)) {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("خيارات المراجعة", style = MaterialTheme.typography.titleLarge)
                        ViewerLabeledChoice("صيغة العمل", format, CatalogFormat.entries, { it.label }, Modifier.fillMaxWidth()) {
                            format = it
                            changePage()
                        }
                        ViewerLabeledChoice("نواقص الفهرس والملفات", issue, CatalogIssue.entries, { it.label }, Modifier.fillMaxWidth()) {
                            issue = it
                            changePage()
                        }
                        ViewerLabeledChoice("حالة التحرير", workflow, EditorialState.entries, { it.label }, Modifier.fillMaxWidth()) {
                            workflow = it
                            changePage()
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WorkButton("تمّ", ViewerGlyph.Check, { more = false }, filled = true)
                            if (active.isNotEmpty()) WorkButton("مسح الخيارات", ViewerGlyph.Reset, {
                                issue = CatalogIssue.All
                                workflow = EditorialState.All
                                format = CatalogFormat.All
                                changePage()
                            })
                        }
                    }
                }
            }

            val catalog = result
            when {
                error != null -> {
                    SourceNotice(error.orEmpty(), error = true)
                    WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { retry++ })
                }
                catalog == null -> SourceNotice("جارٍ تحميل الأعمال…", busy = true)
                else -> Text("⁦${catalog.total}⁩ عمل", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyVerticalGrid(if (posters) GridCells.Adaptive(135.dp) else GridCells.Fixed(1),
                Modifier.fillMaxWidth().weight(1f), state = grid,
                verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (catalog?.items?.isEmpty() == true) item(span = { GridItemSpan(maxLineSpan) }) {
                    SourceNotice("لا توجد أعمال مطابقة.")
                }
                items(catalog?.items.orEmpty(), key = { it.work.id }) { row ->
                    val work = row.work
                    val image by rememberCatalogBitmap(work.poster, if (posters) 320 else 160, model, decode)
                    val title = work.titleAr?.takeIf(String::isNotBlank) ?: work.canonicalTitle
                    val visibility = if (work.isPrivate == true) "خاص" else "عام"
                    val releaseLabel = CatalogRelease.entries.firstOrNull { it.wire == row.status }?.label
                        ?: CatalogRelease.Unknown.label
                    val metadata = listOfNotNull(visibility, work.releaseYear?.let { "⁦$it⁩" },
                        EditorialState.entries.firstOrNull { it.wire == work.workflowStatus?.value }?.label).joinToString(" · ")
                    val open = {
                        val role = when (issue) {
                            CatalogIssue.Banner -> StudioRole.Banner
                            CatalogIssue.Logo -> StudioRole.Logo
                            else -> StudioRole.Poster
                        }
                        val editorPage = when (issue) {
                            CatalogIssue.Poster, CatalogIssue.Banner, CatalogIssue.Logo -> WorkEditorPage.Artwork
                            CatalogIssue.Stills -> WorkEditorPage.Episodes
                            CatalogIssue.ExternalIds, CatalogIssue.Tmdb, CatalogIssue.Imdb -> WorkEditorPage.References
                            CatalogIssue.Unlinked, CatalogIssue.MissingFiles, CatalogIssue.UnreadableFiles -> WorkEditorPage.Media
                            else -> WorkEditorPage.Details
                        }
                        openWork(StudioTarget(work.id, StudioSlot(role), editorPage, missingStills = issue == CatalogIssue.Stills))
                    }
                    if (posters) {
                        val shortStatus = statusLabel(row.status) ?: "غير محدّد"
                        WorkPosterCard(title, "الإصدار: $shortStatus · $metadata", image, onClickLabel = "تهيئة العمل", open = open)
                    } else CatalogAdminRow(work, title, releaseLabel, metadata, image, open)
                }
            }
            if (catalog != null && (page > 1 || page.toLong() * catalog.pageSize < catalog.total)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkButton("السابق", ViewerGlyph.Back, { changePage(page - 1) }, enabled = page > 1)
                    Text("صفحة ⁦$page⁩", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    WorkButton("التالي", ViewerGlyph.Forward, { changePage(page + 1) },
                        enabled = page.toLong() * catalog.pageSize < catalog.total)
                }
            }
        }
    }
}

@Composable
private fun CatalogAdminRow(
    work: WorkSummary, title: String, releaseLabel: String, metadata: String, image: ImageBitmap?, open: () -> Unit,
) {
    val design = Design.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val focusVisible = focused && LocalViewerKeyboardNavigation.current
    val shape = design.shape(SurfaceKind.Card)
    Surface(Modifier.fillMaxWidth().clip(shape).hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClickLabel = "تهيئة العمل", onClick = open),
        shape = shape, color = if (hovered || focusVisible) design.colors.raised else design.colors.panel,
        border = if (focusVisible) BorderStroke(1.dp, design.colors.accent) else null) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StudioImage(StudioRole.Poster, image, Modifier.width(37.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(releaseLabel, style = MaterialTheme.typography.labelMedium)
                val format = when (work.format.value) {
                    "animated" -> "رسوم متحركة"
                    "live-action" -> "تمثيل حي"
                    else -> null
                }
                Text(listOfNotNull(metadata, format).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = design.colors.muted)
                val missing = listOfNotNull("ملصق".takeIf { work.poster == null }, "لافتة".takeIf { work.banner == null },
                    "شعار".takeIf { work.logo == null })
                if (missing.isNotEmpty()) Text("ناقص: ${missing.joinToString("، ")}",
                    style = MaterialTheme.typography.labelSmall, color = design.colors.muted)
            }
            ViewerIcon(ViewerGlyph.Settings, design.colors.muted)
        }
    }
}
