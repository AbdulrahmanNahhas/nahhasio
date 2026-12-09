package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.datetime.LocalDate

internal data class ContextCountry(val code: String, val name: String, val english: String, val flag: String)
internal expect fun contextCountries(): List<ContextCountry>

@Composable
internal fun ContextDialog(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = 590.dp).fillMaxWidth(.94f).heightIn(max = 720.dp),
            color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, viewerLine)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    WorkIconButton("إغلاق", ViewerGlyph.Close, close, Modifier.size(42.dp))
                }
                content()
            }
        }
    }
}

@Composable
internal fun ContextSelectField(label: String, value: String, glyph: ViewerGlyph, modifier: Modifier, enabled: Boolean, open: () -> Unit) {
    ContextOption(value.ifBlank { label }, false, modifier.padding(top = 8.dp), enabled = enabled,
        caption = label.takeIf { value.isNotBlank() }, glyph = glyph, field = true, select = open)
}

@Composable
internal fun ContextOption(
    label: String, selected: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), accent: Color? = null,
    enabled: Boolean = true, caption: String? = null, glyph: ViewerGlyph? = null, field: Boolean = false, select: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(15.dp)
    Row(modifier.heightIn(min = if (field) 56.dp else 40.dp).clip(shape)
        .background(colors.surfaceVariant.copy(alpha = when {
            hovered || selected -> .65f
            field -> .22f
            else -> 0f
        }))
        .border(1.dp, if (selected || (focused && LocalViewerKeyboardNavigation.current)) colors.onSurface else accent ?: viewerLine, shape)
        .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = select)
        .padding(horizontal = 13.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (accent != null) Box(Modifier.size(8.dp).background(accent, RoundedCornerShape(50)))
        Column(Modifier.weight(1f)) {
            caption?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
            Text(label, color = if (enabled && (!field || caption != null)) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        (if (selected) ViewerGlyph.Check else glyph)?.let { ViewerIcon(it, colors.onSurfaceVariant, Modifier.size(18.dp)) }
    }
}

@Composable
internal fun ContextActions(centered: Boolean = false, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp,
        if (centered) Alignment.CenterHorizontally else Alignment.End),
        verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun ContextDateField(label: String, value: String, modifier: Modifier, enabled: Boolean, change: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ContextSelectField(label, value, ViewerGlyph.Calendar, modifier, enabled) { open = true }
    if (open) {
        val dayMillis = 86_400_000L
        var text by remember { mutableStateOf(value) }
        var calendar by remember { mutableStateOf(false) }
        val parsed = runCatching { LocalDate.parse(text.trim()) }.getOrNull()?.takeIf { it.year in 1400..2100 }
        val apply = { parsed?.let { change(it.toString()); open = false }; Unit }
        ContextDialog(label, { open = false }) {
            ContextInput("التاريخ · YYYY-MM-DD", text, 10, true, ltr = true, onDone = apply) { text = it }
            if (text.isNotBlank() && parsed == null) {
                Text("أدخل تاريخًا صالحًا بصيغة السنة-الشهر-اليوم.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            WorkButton(if (calendar) "إخفاء التقويم" else "اختيار من التقويم", ViewerGlyph.Calendar, { calendar = !calendar })
            if (calendar) {
                val state = rememberDatePickerState(initialSelectedDateMillis = parsed?.toEpochDays()?.times(dayMillis),
                    yearRange = 1400..2100)
                LaunchedEffect(state.selectedDateMillis) {
                    state.selectedDateMillis?.let { text = LocalDate.fromEpochDays((it / dayMillis).toInt()).toString() }
                }
                val colors = MaterialTheme.colorScheme
                MaterialTheme(colorScheme = colors.copy(primary = colors.onSurface, onPrimary = colors.surface)) {
                    DatePicker(state, Modifier.weight(1f, fill = false).fillMaxWidth(), title = null, headline = null,
                        showModeToggle = false, colors = DatePickerDefaults.colors(containerColor = colors.surface))
                }
            }
            ContextActions {
                WorkButton("مسح التاريخ", ViewerGlyph.Reset, { change(null); open = false }, enabled = value.isNotBlank())
                WorkButton("اعتماد التاريخ", ViewerGlyph.Check, apply, enabled = parsed != null,
                    primary = true, neutralPrimary = true, compact = true)
            }
        }
    }
}

@Composable
internal fun ContextCountryField(value: String, modifier: Modifier, enabled: Boolean, change: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val countries = remember { contextCountries() }
    val chosen = countries.firstOrNull { it.code.equals(value, true) || it.name == value || it.english.equals(value, true) }
    val label = chosen?.let { "${it.flag} ${it.name}" } ?: value.ifBlank { "اختر البلد" }
    ContextSelectField("البلد", label.takeUnless { value.isBlank() }.orEmpty(), ViewerGlyph.Chevron, modifier, enabled) { open = true }
    if (open) ContextDialog("البلد", { open = false }) {
        var query by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        ViewerCatalogSearch(query, { query = it.take(100) }, focus, {}, Modifier.fillMaxWidth(), "ابحث بالاسم أو الرمز…")
        val results = remember(query, countries) {
            val term = query.trim()
            countries.filter { it.name.contains(term, true) || it.english.contains(term, true) || it.code.startsWith(term, true) }
                .sortedByDescending { it.code.equals(term, true) || it.name == term || it.english.equals(term, true) }
                .let { if (term.isBlank()) it else it.take(3) }
        }
        LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (results.isEmpty()) item { Text("لا يوجد بلد مطابق.") }
            items(results, key = { it.code }) { country ->
                ContextOption("${country.flag} ${country.name} · ⁦${country.code}⁩", country == chosen) {
                    change(country.code)
                    open = false
                }
            }
        }
        if (value.isNotBlank()) ContextActions { WorkButton("مسح البلد", ViewerGlyph.Reset, { change(null); open = false }) }
    }
}

private val contextLanguagePattern = Regex("^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$")
internal fun contextLanguageCode(value: String): String? =
    value.trim().replace('_', '-').lowercase().takeIf(contextLanguagePattern::matches)

internal data class ContextLanguage(val code: String, val name: String, val english: String)
internal expect fun contextAvailableLanguages(): List<ContextLanguage>
internal expect fun contextLanguageFlag(code: String): String

internal fun contextLanguageLabel(code: String) = "${contextLanguageFlag(code)} ${studioLanguageName(code)} · ⁦$code⁩"

@Composable
internal fun ContextLanguageSuggestions(query: String, excluded: List<String> = emptyList(), select: (String) -> Unit) {
    val languages = remember { contextAvailableLanguages() }
    val term = query.trim()
    val results = remember(term, excluded, languages) {
        if (term.isBlank()) emptyList() else languages.asSequence().filter { it.code !in excluded &&
            (it.code.startsWith(term, true) || it.name.contains(term, true) || it.english.contains(term, true))
        }.sortedByDescending { it.code.equals(term, true) || it.name == term || it.english.equals(term, true) }.take(3).toList()
    }
    if (results.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        results.forEach { language ->
            ContextOption(contextLanguageLabel(language.code), false) { select(language.code) }
        }
    }
}

@Composable
internal fun ContextLanguageBadge(code: String, remove: (() -> Unit)? = null) {
    val label = "${studioLanguageName(code)} · ⁦$code⁩"
    if (remove != null) InputChip(true, remove, {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }, trailingIcon = { ViewerIcon(ViewerGlyph.Close, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(14.dp)) })
    else Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(9.dp)) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ContextLanguages(codes: List<String>, enabled: Boolean, update: (List<String>) -> Unit) {
    var raw by remember { mutableStateOf("") }
    val pending = raw.split(',', '،', ' ').filter(String::isNotBlank).map { contextLanguageCode(it) }
    fun add(values: List<String>, remainder: String = "") {
        if (values.isNotEmpty()) update((codes + values).distinct().take(30))
        raw = remainder
    }
    if (codes.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        codes.forEach { code ->
            ContextLanguageBadge(code, if (enabled) ({ update(codes.filterNot { it == code }) }) else null)
        }
    }
    val canAdd = enabled && pending.isNotEmpty() && pending.all { it != null } && codes.size < 30
    val submit = { if (canAdd) add(pending.filterNotNull()) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ContextInput("أضف لغة أو رمزًا", raw, 140, enabled, modifier = Modifier.weight(1f), ltr = true, onDone = submit) { next ->
            val tokens = next.split(',', '،')
            val complete = tokens.dropLast(1).filter(String::isNotBlank)
            if (complete.isNotEmpty() && complete.all { contextLanguageCode(it) != null }) {
                add(complete.mapNotNull(::contextLanguageCode), tokens.last())
            } else raw = next
        }
        WorkIconButton("إضافة لغات الدور", ViewerGlyph.Plus, submit, Modifier.size(46.dp), enabled = canAdd)
    }
    if (enabled && codes.size < 30) ContextLanguageSuggestions(raw, codes) { add(listOf(it)) }
}
