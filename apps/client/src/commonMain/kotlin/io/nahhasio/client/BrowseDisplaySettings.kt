package io.nahhasio.client

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseDisplaySettings(display: BrowseDisplay, change: (BrowseDisplay) -> Unit) {
    var open by remember { mutableStateOf(false) }
    BrowseToolbarButton("العرض", { open = true }, leading = ViewerGlyph.Settings)
    if (open) ModalBottomSheet(
        onDismissRequest = { open = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 550.dp,
        shape = RoundedCornerShape(topStart = 25.dp, topEnd = 25.dp),
        containerColor = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(Modifier.padding(top = 9.dp, bottom = 10.dp).size(28.dp, 3.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .31f), CircleShape))
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(39.dp).clip(RoundedCornerShape(11.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                ViewerIcon(ViewerGlyph.Settings, MaterialTheme.colorScheme.onSurface, Modifier.size(19.dp))
            }
            Text("العرض", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            DrawerIcon("استعادة العرض الافتراضي", ViewerGlyph.Reset) { change(BrowseDisplay()) }
            DrawerIcon("إغلاق خيارات العرض", ViewerGlyph.Close) { open = false }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val glass = rememberHazeState()
            val active = if (display.table) CardArtwork.entries.size else display.artwork.ordinal
            val position by animateFloatAsState(active.toFloat(), spring(dampingRatio = .79f, stiffness = 510f),
                label = "Display selection")
            BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).padding(4.dp)) {
                val slot = maxWidth / (CardArtwork.entries.size + 1)
                Box(Modifier.matchParentSize().hazeSource(glass).background(MaterialTheme.colorScheme.background))
                Box(Modifier.offset(x = slot * position).width(slot).height(64.dp)
                    .padding(horizontal = 2.dp).viewerGlass(glass, RoundedCornerShape(14.dp), outlined = false))
                Row(Modifier.fillMaxWidth().selectableGroup()) {
                    for (artwork in CardArtwork.entries) {
                        val glyph = when (artwork) {
                            CardArtwork.Poster -> ViewerGlyph.Poster
                            CardArtwork.Banner -> ViewerGlyph.Banner
                            CardArtwork.Logo -> ViewerGlyph.Type
                        }
                        LayoutTile(artwork.label, glyph, !display.table && display.artwork == artwork, Modifier.weight(1f)) {
                            change(display.copy(artwork = artwork, table = false))
                        }
                    }
                    LayoutTile("جدول", ViewerGlyph.Table, display.table, Modifier.weight(1f)) {
                        change(display.copy(table = true))
                    }
                }
            }
            if (display.table) {
                DrawerGroup {
                    DisplayChoiceRow("لغة العنوان") {
                        TitleLanguageChoices(display.tableOptions.originalTitle) { change(display.editTable { copy(originalTitle = it) }) }
                    }
                    HorizontalDivider(color = viewerLine)
                    DisplayChoiceRow("كثافة الصفوف") {
                        CardChoices(CardDensity.entries, display.tableDensity, { if (it == CardDensity.Compact) "مكثّفة" else "مريحة" }) {
                            change(display.copy(tableDensity = it))
                        }
                    }
                }
                DrawerGroup {
                    DisplayToggle("صور مصغرة", ViewerGlyph.Poster, display.tablePosters) { change(display.copy(tablePosters = it)) }
                    DisplayToggle("الإصدار والسنة", ViewerGlyph.Info, display.tableOptions.metadata) { change(display.editTable { copy(metadata = it) }) }
                    DisplayToggle("التقييم", ViewerGlyph.Star, display.tableOptions.score) { change(display.editTable { copy(score = it) }) }
                    DisplayToggle("حالة الإصدار", ViewerGlyph.Calendar, display.tableOptions.status) { change(display.editTable { copy(status = it) }) }
                    DisplayToggle("حالة المشاهدة", ViewerGlyph.Eye, display.tableOptions.progress) { change(display.editTable { copy(progress = it) }) }
                }
                return@Column
            }
            val sizeLabel = when (display.artwork) {
                CardArtwork.Poster -> "حجم الملصقات"
                CardArtwork.Banner -> "حجم اللافتات"
                CardArtwork.Logo -> "حجم الشعارات"
            }
            DrawerGroup {
                DisplayChoiceRow(sizeLabel) {
                    CardChoices(CardDensity.entries, display.card.density, CardDensity::label) { change(display.editCard { copy(density = it) }) }
                }
                if (display.artwork == CardArtwork.Logo) {
                    HorizontalDivider(color = viewerLine)
                    DisplayToggle("شعارات دون إطار", ViewerGlyph.Banner, display.card.borderless) { change(display.editCard { copy(borderless = it) }) }
                }
            }
            DrawerGroup {
                Text("معلومات البطاقة", Modifier.padding(start = 8.dp, top = 7.dp, bottom = 2.dp)
                    .semantics { heading() }, style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                DisplayToggle("العناوين", ViewerGlyph.Type, display.card.title) { change(display.editCard { copy(title = it) }) }
                if (display.card.title) DisplayChoiceRow("لغة العنوان") {
                    TitleLanguageChoices(display.card.originalTitle) { change(display.editCard { copy(originalTitle = it) }) }
                }
                DisplayToggle("التقييم", ViewerGlyph.Star, display.card.score) { change(display.editCard { copy(score = it) }) }
                DisplayToggle("حالة الإصدار", ViewerGlyph.Calendar, display.card.status) { change(display.editCard { copy(status = it) }) }
                DisplayToggle("حالة المشاهدة", ViewerGlyph.Eye, display.card.progress) { change(display.editCard { copy(progress = it) }) }
                DisplayToggle("السنة ومعلومات العمل", ViewerGlyph.Info, display.card.metadata) { change(display.editCard { copy(metadata = it) }) }
            }
        }
    }
}

@Composable
private fun DrawerIcon(label: String, glyph: ViewerGlyph, action: () -> Unit) {
    WorkIconButton(label, glyph, action, Modifier.size(ViewerSurfaceTokens.touchTarget))
}

@Composable
private fun DrawerGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth().animateContentSize(tween(190)), shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, viewerLine)) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp), content = content)
    }
}

@Composable
private fun LayoutTile(label: String, glyph: ViewerGlyph, selected: Boolean, modifier: Modifier, choose: () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val tint by animateColorAsState(if (selected || focused) colors.onSurface else colors.onSurfaceVariant, tween(145))
    Column(
        modifier.height(64.dp).padding(horizontal = 2.dp).viewerButtonMotion(interaction).clip(shape)
            .background(if (hovered) colors.onSurface.copy(alpha = .07f) else Color.Transparent)
            .then(if (focused) Modifier.border(1.dp, colors.onSurface.copy(alpha = .68f), shape) else Modifier)
            .hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
            .selectable(selected, interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = choose),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        ViewerIcon(glyph, tint, Modifier.size(19.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DisplayChoiceRow(label: String, choices: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        choices()
    }
}

@Composable
private fun <T> CardChoices(options: List<T>, selected: T, label: (T) -> String, choose: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        for ((index, option) in options.withIndex()) SegmentedButton(
            selected = option == selected, onClick = { choose(option) },
            shape = SegmentedButtonDefaults.itemShape(index, options.size),
            label = { Text(label(option), maxLines = 1) },
        )
    }
}

@Composable
private fun TitleLanguageChoices(original: Boolean, change: (Boolean) -> Unit) {
    CardChoices(listOf(false, true), original, { if (it) "English" else "العربية" }, change)
}

@Composable
private fun DisplayToggle(label: String, glyph: ViewerGlyph, value: Boolean, change: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val track by animateColorAsState(if (value) colors.onSurface else colors.surfaceVariant, tween(150))
    val thumb by animateColorAsState(if (value) colors.surface else colors.onSurfaceVariant, tween(150))
    val shift by animateDpAsState(if (value) 17.dp else 0.dp, tween(150))
    val shape = RoundedCornerShape(9.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = ViewerSurfaceTokens.touchTarget).clip(shape)
        .background(if (hovered || focused) colors.onSurface.copy(alpha = .07f) else Color.Transparent)
        .then(if (focused) Modifier.border(1.dp, colors.onSurface.copy(alpha = .58f), shape) else Modifier)
        .hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
        .toggleable(value, interactionSource = interaction, indication = null, role = Role.Switch, onValueChange = change)
        .padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        ViewerIcon(glyph, colors.onSurfaceVariant, Modifier.size(17.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Box(Modifier.size(39.dp, 22.dp).clip(CircleShape).background(track)
            .border(1.dp, if (value) track else colors.onSurface.copy(alpha = .22f), CircleShape)
            .padding(3.dp), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.offset(x = shift).size(16.dp).background(thumb, CircleShape))
        }
    }
}
