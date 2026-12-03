package io.nahhasio.client

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseDisplaySettings(display: BrowseDisplay, change: (BrowseDisplay) -> Unit) {
    var open by remember { mutableStateOf(false) }
    BrowseToolbarButton("العرض", { open = true }, leading = ViewerGlyph.Settings)
    if (open) ModalBottomSheet(
        onDismissRequest = { open = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 512.dp,
        containerColor = Color(0xFF17171A),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("العرض", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            DrawerIcon("استعادة العرض الافتراضي", ViewerGlyph.Reset) { change(BrowseDisplay()) }
            DrawerIcon("إغلاق خيارات العرض", ViewerGlyph.Close) { open = false }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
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
            HorizontalDivider(color = viewerLine)
            if (display.table) {
                DisplayChoiceRow("لغة العنوان") {
                    TitleLanguageChoices(display.tableOptions.originalTitle) { change(display.editTable { copy(originalTitle = it) }) }
                }
                DisplayChoiceRow("كثافة الصفوف") {
                    CardChoices(CardDensity.entries, display.tableDensity, { if (it == CardDensity.Compact) "مكثّفة" else "مريحة" }) {
                        change(display.copy(tableDensity = it))
                    }
                }
                DisplayToggle("صور مصغرة", display.tablePosters) { change(display.copy(tablePosters = it)) }
                DisplayToggle("الإصدار والسنة", display.tableOptions.metadata) { change(display.editTable { copy(metadata = it) }) }
                DisplayToggle("التقييم", display.tableOptions.score) { change(display.editTable { copy(score = it) }) }
                DisplayToggle("حالة الإصدار", display.tableOptions.status) { change(display.editTable { copy(status = it) }) }
                DisplayToggle("حالة المشاهدة", display.tableOptions.progress) { change(display.editTable { copy(progress = it) }) }
                return@Column
            }
            val sizeLabel = when (display.artwork) {
                CardArtwork.Poster -> "حجم الملصقات"
                CardArtwork.Banner -> "حجم اللافتات"
                CardArtwork.Logo -> "حجم الشعارات"
            }
            DisplayChoiceRow(sizeLabel) {
                CardChoices(CardDensity.entries, display.card.density, CardDensity::label) { change(display.editCard { copy(density = it) }) }
            }
            if (display.artwork == CardArtwork.Logo) {
                DisplayToggle("شعارات دون إطار", display.card.borderless) { change(display.editCard { copy(borderless = it) }) }
            }
            Column(Modifier.fillMaxWidth().border(1.dp, viewerLine, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("معلومات البطاقة", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
                DisplayToggle("العناوين", display.card.title) { change(display.editCard { copy(title = it) }) }
                if (display.card.title) DisplayChoiceRow("لغة العنوان") {
                    TitleLanguageChoices(display.card.originalTitle) { change(display.editCard { copy(originalTitle = it) }) }
                }
                DisplayToggle("التقييم", display.card.score) { change(display.editCard { copy(score = it) }) }
                DisplayToggle("حالة الإصدار", display.card.status) { change(display.editCard { copy(status = it) }) }
                DisplayToggle("حالة المشاهدة", display.card.progress) { change(display.editCard { copy(progress = it) }) }
                DisplayToggle("السنة ومعلومات العمل", display.card.metadata) { change(display.editCard { copy(metadata = it) }) }
            }
        }
    }
}

@Composable
private fun DrawerIcon(label: String, glyph: ViewerGlyph, action: () -> Unit) {
    IconButton(onClick = action, modifier = Modifier.semantics { contentDescription = label }) {
        ViewerIcon(glyph, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(19.dp))
    }
}

@Composable
private fun LayoutTile(label: String, glyph: ViewerGlyph, selected: Boolean, modifier: Modifier, choose: (() -> Unit)?) {
    val shape = RoundedCornerShape(12.dp)
    val color = when {
        choose == null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .45f)
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        modifier.clip(shape).background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else viewerLine, shape)
            .then(if (choose != null) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .selectable(selected, enabled = choose != null, role = Role.RadioButton) { choose?.invoke() }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ViewerIcon(glyph, color, Modifier.size(20.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun DisplayChoiceRow(label: String, choices: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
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
private fun DisplayToggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 45.dp).toggleable(value, role = Role.Switch, onValueChange = change)
        .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = value, onCheckedChange = null)
    }
}
