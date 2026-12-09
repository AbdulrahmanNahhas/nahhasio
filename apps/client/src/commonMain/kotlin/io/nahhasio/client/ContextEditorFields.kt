package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.*

private data class EditField(val key: String, val label: String, val limit: Int, val lines: Int = 1, val optional: Boolean = false)

private fun fields(kind: ContextKind) = buildList {
    add(EditField("name", if (kind.isPlanet) "الاسم العربي" else "الاسم", 300))
    if (kind.isPlanet) {
        add(EditField("englishName", "الاسم الإنجليزي", 300, optional = true))
        add(EditField("description", "الوصف", 20000, 3))
        add(EditField("icon", "الأيقونة", 80))
        add(EditField("primaryColor", "اللون الأساسي · #RRGGBB", 7))
        add(EditField("secondaryColor", "اللون الثانوي · #RRGGBB", 7))
    } else {
        add(EditField("sortName", "اسم الفرز", 300))
        add(EditField("description", if (kind == ContextKind.Person) "السيرة" else "الوصف", 20000, 3))
        if (kind == ContextKind.Person) {
            add(EditField("birthDate", "تاريخ الميلاد", 10, optional = true))
            add(EditField("deathDate", "تاريخ الوفاة", 10, optional = true))
            add(EditField("birthPlace", "مكان الميلاد", 300, optional = true))
        } else {
            add(EditField("foundedOn", "تاريخ التأسيس", 10, optional = true))
            add(EditField("country", "البلد", 100, optional = true))
        }
    }
}

@Composable
internal fun ContextInput(label: String, value: String, limit: Int, enabled: Boolean, lines: Int = 1,
    modifier: Modifier = Modifier.fillMaxWidth(), ltr: Boolean = false, onDone: (() -> Unit)? = null, update: (String) -> Unit) {
    val submit = if (onDone == null) modifier else modifier.onPreviewKeyEvent {
        if (it.key == Key.Enter && it.type == KeyEventType.KeyDown) { onDone(); true } else false
    }
    OutlinedTextField(value, { update(it.take(limit)) }, modifier = submit, enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = if (ltr) KeyboardType.Ascii else KeyboardType.Text,
            imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default),
        keyboardActions = if (onDone != null) KeyboardActions(onDone = { onDone() }) else KeyboardActions.Default, shape = RoundedCornerShape(15.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = if (ltr) TextDirection.Ltr else TextDirection.Content),
        label = { Text(label) }, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 8,
        colors = contextInputColors())
}

@Composable
internal fun contextInputColors() = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.onSurface,
            focusedLabelColor = MaterialTheme.colorScheme.onSurface, cursorColor = MaterialTheme.colorScheme.onSurface,
            unfocusedBorderColor = viewerLine, focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .35f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .22f))

@Composable
internal fun ContextFields(kind: ContextKind, draft: JsonObject, enabled: Boolean, change: (String, JsonElement) -> Unit) {
    ContextPanel("الهوية والبيانات") {
        val fields = fields(kind).filterNot { kind.isPlanet && it.key in setOf("icon", "primaryColor", "secondaryColor") }
        val input: @Composable (EditField, Modifier) -> Unit = { field, modifier ->
            val value = draft.string(field.key).orEmpty()
            fun update(next: String?) {
                change(field.key, next?.takeUnless { field.optional && it.isBlank() }?.let(::JsonPrimitive) ?: JsonNull)
            }
            when (field.key) {
                "foundedOn", "birthDate", "deathDate" -> ContextDateField(field.label, value, modifier, enabled, ::update)
                "country" -> ContextCountryField(value, modifier, enabled, ::update)
                else -> ContextInput(field.label, value, field.limit, enabled, field.lines, modifier, update = ::update)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 460.dp
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (wide) fields.filter { it.lines == 1 }.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { input(it, Modifier.weight(1f)) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                } else fields.filter { it.lines == 1 }.forEach { input(it, Modifier.fillMaxWidth()) }
                fields.filter { it.lines > 1 }.forEach { input(it, Modifier.fillMaxWidth()) }
            }
        }
    }
    if (kind.isPlanet) ContextPanel("مظهر الكوكب") {
        PlanetAppearance(draft, enabled, change)
    }
    if (!kind.isPlanet) ContextPanel("الأسماء والترجمات والمراجع") {
        CompactRows("الترجمات", draft.children("translations"), enabled, 35,
            listOf(EditField("language", "رمز اللغة", 35), EditField("name", "الاسم المترجم", 300),
                EditField("description", if (kind == ContextKind.Person) "السيرة المترجمة" else "الوصف المترجم", 20000, 3)),
            "إضافة ترجمة", { buildJsonObject { put("language", ""); put("name", ""); put("description", "") } },
            { row -> row.string("name")?.takeIf(String::isNotBlank) ?: row.string("description").orEmpty() },
            { change("translations", it) })
        HorizontalDivider(color = viewerLine)
        CompactRows("الأسماء البديلة", draft.children("aliases"), enabled, 50,
            listOf(EditField("alias", "الاسم البديل", 300), EditField("language", "رمز اللغة", 30, optional = true)),
            "إضافة اسم بديل", { buildJsonObject { put("id", JsonNull); put("alias", ""); put("language", JsonNull) } },
            { it.string("alias").orEmpty() }, { change("aliases", it) })
        HorizontalDivider(color = viewerLine)
        CompactRows("المراجع الخارجية", draft.children("urls"), enabled, 30,
            listOf(EditField("label", "اسم المرجع", 100), EditField("url", "الرابط", 2000)),
            "إضافة مرجع", { buildJsonObject { put("label", ""); put("url", "") } }, { it.string("label").orEmpty() },
            { change("urls", it) })
    }
}

@Composable
private fun CompactRows(
    title: String, rows: List<JsonObject>, enabled: Boolean, limit: Int, fields: List<EditField>, addLabel: String,
    empty: () -> JsonObject, label: (JsonObject) -> String, change: (JsonArray) -> Unit,
) {
    var editing by remember { mutableStateOf<Int?>(null) }
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(if (rows.isEmpty()) "لا توجد عناصر" else "⁦${rows.size}⁩",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }
        WorkButton(addLabel, ViewerGlyph.Plus, { editing = -1 }, enabled = enabled && rows.size < limit)
    }
    rows.take(if (expanded) rows.size else 3).forEachIndexed { index, row ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("⁨${label(row)}⁩", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                row.string("url")?.let { Text("⁦$it⁩", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            row.string("language")?.takeIf(String::isNotBlank)?.let { ContextLanguageBadge(it) }
            WorkButton("تحرير", ViewerGlyph.Artwork, { editing = index }, enabled = enabled)
        }
    }
    if (rows.size > 3) WorkButton(if (expanded) "عرض أقل" else "عرض الكل", ViewerGlyph.Layers,
        { expanded = !expanded }, enabled = enabled)
    editing?.let { index ->
        var entry by remember(index) { mutableStateOf(rows.getOrNull(index) ?: empty()) }
        val hasLanguage = fields.any { it.key == "language" }
        val language = entry.string("language").orEmpty()
        val languageValid = !hasLanguage || (language.isBlank() && fields.first { it.key == "language" }.optional) ||
            contextLanguageCode(language) != null
        val valid = languageValid && when {
            "alias" in entry -> !entry.string("alias").isNullOrBlank()
            "url" in entry -> !entry.string("label").isNullOrBlank() &&
                entry.string("url").orEmpty().trim().matches(Regex("https?://\\S+", RegexOption.IGNORE_CASE))
            else -> !entry.string("name").isNullOrBlank() || !entry.string("description").isNullOrBlank()
        }
        ContextDialog(if (index < 0) addLabel else "تحرير · $title", { editing = null }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fields.forEach { field ->
                    val update: (String) -> Unit = {
                        val value = if (field.optional && it.isBlank()) JsonNull else JsonPrimitive(it)
                        entry = JsonObject(entry + (field.key to value))
                    }
                    if (field.key == "language") {
                        var showSuggestions by remember { mutableStateOf(false) }
                        ContextInput("اللغة أو رمزها", language, field.limit, enabled) {
                            update(it)
                            showSuggestions = true
                        }
                        if (enabled && showSuggestions) ContextLanguageSuggestions(language) {
                            update(it)
                            showSuggestions = false
                        } else contextLanguageCode(language)?.let { ContextLanguageBadge(it) }
                    } else ContextInput(field.label, entry.string(field.key).orEmpty(), field.limit, enabled, field.lines,
                        ltr = field.key == "url", update = update)
                }
            }
            ContextActions {
                if (index >= 0) WorkButton("إزالة", ViewerGlyph.Close, {
                    change(JsonArray(rows.filterIndexed { i, _ -> i != index }))
                    editing = null
                }, enabled = enabled)
                WorkButton(if (index < 0) "إضافة إلى المسودة" else "تحديث المسودة", ViewerGlyph.Check, {
                    val updated = if (hasLanguage) JsonObject(entry + ("language" to
                        (contextLanguageCode(language)?.let(::JsonPrimitive) ?: JsonNull))) else entry
                    change(JsonArray(if (index < 0) rows + updated else rows.mapIndexed { i, old -> if (i == index) updated else old }))
                    editing = null
                }, enabled = enabled && valid, primary = true, neutralPrimary = true, compact = true)
            }
        }
    }
}

@Composable
internal fun ContextReview(
    kind: ContextKind, before: JsonObject, after: JsonObject, membership: List<MembershipEdit>,
    service: ContextEditorService, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?,
) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    fields(kind).filter { before[it.key] != after[it.key] }.forEach { field ->
        ContextPanel(field.label) {
            Text("الحالي: ⁨${before.string(field.key).orEmpty().ifBlank { "—" }}⁩")
            Text("المقترح: ⁨${after.string(field.key).orEmpty().ifBlank { "—" }}⁩")
        }
    }
    listOf("translations" to "الترجمات", "aliases" to "الأسماء البديلة", "urls" to "المراجع", "credits" to "الأعمال والأدوار")
        .filter { (key, _) -> before[key] != after[key] }.forEach { (key, label) ->
            val old = before.children(key)
            val current = after.children(key)
            ContextPanel(label) {
                fun describe(row: JsonObject) = when (key) {
                    "urls" -> "${row.string("label").orEmpty()} · ${row.string("url").orEmpty()}"
                    "credits" -> listOfNotNull(row.string("roleLabel"),
                        "رئيسي".takeIf { row["isPrimary"] == JsonPrimitive(true) },
                        (row["languages"] as? JsonArray).orEmpty().filterIsInstance<JsonPrimitive>()
                            .joinToString("، ") { contextLanguageLabel(it.content) }.takeIf(String::isNotEmpty)).joinToString(" · ")
                    "aliases" -> listOfNotNull(row.string("alias"), row.string("language")?.let(::contextLanguageLabel)).joinToString(" · ")
                    else -> listOfNotNull(row.string("language")?.let(::contextLanguageLabel), row.string("name"), row.string("description"))
                        .filter(String::isNotBlank).joinToString(" · ")
                }
                for ((side, rows) in listOf("قبل" to (old - current.toSet()), "بعد" to (current - old.toSet()))) {
                    rows.forEach { row ->
                        if (key == "credits") {
                            val id = row.string("workId")
                            val work by produceState<ContextLinkedWork?>(null, service, id) {
                                if (id != null) runStudio({}) { value = service.linkedWork(id) }
                            }
                            ContextReviewWork(work?.title ?: row.string("workTitle").orEmpty(), "$side: ${describe(row)}",
                                work?.posterId, model, decode)
                        } else Text("$side: ⁨${describe(row)}⁩")
                    }
                }
            }
        }
    if (membership.isNotEmpty()) ContextPanel("انتماء الأعمال") {
        membership.forEach { edit ->
            val from = edit.work.children("memberships").firstOrNull()?.string("name") ?: "بلا كوكب"
            ContextReviewWork(edit.work.string("title").orEmpty(), "من ⁨$from⁩ إلى ⁨${edit.destinationName ?: "بلا كوكب"}⁩",
                edit.work.string("posterId"), model, decode)
        }
    }
}

@Composable
private fun ContextReviewWork(title: String, detail: String, posterId: String?, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?) {
    val poster by rememberCatalogBitmapId(posterId, 160, model, decode)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        StudioImage(StudioRole.Poster, poster, Modifier.width(38.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("⁨$title⁩", style = MaterialTheme.typography.titleSmall)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun PlanetAppearance(draft: JsonObject, enabled: Boolean, change: (String, JsonElement) -> Unit) {
    val icons = listOf("🪐" to "كوكب", "🌍" to "الأرض", "🌙" to "القمر", "✨" to "النجوم",
        "🌌" to "مجرة", "☀️" to "الشمس", "🔥" to "النار", "🌊" to "البحر", "🌿" to "النبات",
        "🏰" to "قلعة", "⚔️" to "سيوف", "🦸" to "أبطال", "🚀" to "فضاء", "🐉" to "تنين")
    val icon = draft.string("icon").orEmpty()
    Text("الأيقونة", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val choices = (if (icon.isNotBlank() && icons.none { it.first == icon }) listOf(icon to "الأيقونة الحالية") else emptyList()) + icons
        choices.forEach { (value, label) ->
            FilterChip(icon == value, { change("icon", JsonPrimitive(value)) }, { Text(value) },
                modifier = Modifier.semantics { contentDescription = label }, enabled = enabled, colors = studioChipColors())
        }
    }
    PaletteControl("اللون الأساسي", draft.string("primaryColor").orEmpty(), enabled) { change("primaryColor", JsonPrimitive(it)) }
    PaletteControl("اللون الثانوي", draft.string("secondaryColor").orEmpty(), enabled) { change("secondaryColor", JsonPrimitive(it)) }
}

@Composable
private fun PaletteControl(label: String, value: String, enabled: Boolean, change: (String) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    val swatches = listOf("#803B56", "#BD5447", "#B57534", "#4A7C62", "#397A91", "#3B5790",
        "#634389", "#805F7A", "#505961", "#292B37")
    Text(label, style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp),
        itemVerticalAlignment = Alignment.CenterVertically) {
        (swatches + value).filter(String::isNotEmpty).distinctBy(String::lowercase).forEach { hex ->
            val selected = hex.equals(value, ignoreCase = true)
            Surface({ change(hex) }, Modifier.size(42.dp).semantics { contentDescription = hex },
                enabled = enabled, color = planetColor(hex) ?: MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.onSurface else viewerLine)) {
                if (selected) Box(contentAlignment = Alignment.Center) {
                    ViewerIcon(ViewerGlyph.Check, Color.White, Modifier.size(17.dp))
                }
            }
        }
        WorkButton(if (custom) "إخفاء الضبط" else "ضبط اللون", ViewerGlyph.Layers, { custom = !custom }, enabled = enabled)
    }
    if (custom) {
        val initial = remember { hsvOf(planetColor(value) ?: Color(0xFF803B56)) }
        var hue by remember { mutableFloatStateOf(initial[0]) }
        var saturation by remember { mutableFloatStateOf(initial[1]) }
        var brightness by remember { mutableFloatStateOf(initial[2]) }
        fun apply() {
            val rgb = Color.hsv(hue.coerceAtMost(359.99f), saturation, brightness).toArgb() and 0xFFFFFF
            change("#" + rgb.toString(16).padStart(6, '0').uppercase())
        }
        val colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.onSurface,
            activeTrackColor = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf("درجة اللون" to hue, "التشبّع" to saturation, "السطوع" to brightness).forEachIndexed { index, (name, amount) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, Modifier.width(78.dp), style = MaterialTheme.typography.bodySmall)
                Slider(amount, { next ->
                    when (index) { 0 -> hue = next; 1 -> saturation = next; else -> brightness = next }
                    apply()
                }, Modifier.weight(1f).semantics { contentDescription = name }, enabled = enabled,
                    valueRange = if (index == 0) 0f..360f else 0f..1f, colors = colors)
            }
        }
    }
}

private fun hsvOf(color: Color): FloatArray {
    val max = maxOf(color.red, color.green, color.blue)
    val delta = max - minOf(color.red, color.green, color.blue)
    val sector = when {
        delta == 0f -> 0f
        max == color.red -> (color.green - color.blue) / delta
        max == color.green -> (color.blue - color.red) / delta + 2f
        else -> (color.red - color.green) / delta + 4f
    }
    return floatArrayOf((sector * 60f + 360f) % 360f, if (max == 0f) 0f else delta / max, max)
}
