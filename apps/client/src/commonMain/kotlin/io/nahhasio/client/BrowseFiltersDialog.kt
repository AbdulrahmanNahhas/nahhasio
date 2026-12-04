package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.FacetCatalog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseFiltersDialog(
    options: BrowseOptions, canApply: Boolean, load: suspend (BrowseOptions) -> FacetCatalog?, dismiss: () -> Unit,
    apply: (BrowseFilters) -> Unit,
) {
    var filters by remember(options.filters) { mutableStateOf(options.filters) }
    var catalog by remember { mutableStateOf<FacetCatalog?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var activeKey by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(options.view, options.publicOnly, retry) {
        catalog = null
        error = null
        try {
            catalog = load(options)
            if (catalog == null) error = ViewerError.Expired.message
        } catch (failure: ViewerException) {
            error = failure.reason.message
        }
    }
    val groups = catalog?.groups.orEmpty().filter { it.options.isNotEmpty() }
    val group = groups.find { it.key == activeKey } ?: groups.firstOrNull()
    val visible = remember(group, query) {
        val term = query.trim()
        group?.options.orEmpty().asSequence().filter { option -> term.isBlank() ||
            option.label.contains(term, ignoreCase = true) || option.value.contains(term, ignoreCase = true) ||
            option.searchTerms.orEmpty().any { it.contains(term, ignoreCase = true) } }.take(101).toList()
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("تصفية النتائج") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("نطاق التقييم: ⁦${filters.minimumRating} – ${filters.maximumRating}⁩",
                    style = MaterialTheme.typography.labelLarge)
                RangeSlider(
                    value = filters.minimumRating.toFloat()..filters.maximumRating.toFloat(),
                    onValueChange = { filters = filters.copy(minimumRating = it.start.toInt(), maximumRating = it.endInclusive.toInt()) },
                    valueRange = 0f..10f, steps = 9,
                )
                if (error != null) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { retry++ }) { Text("إعادة تحميل الفئات") }
                } else if (catalog == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else if (group != null) {
                    ViewerChoice("فئة التصفية", group.key, groups.map { it.key }, { key ->
                        groups.first { it.key == key }.label
                    }, Modifier.fillMaxWidth()) { key -> activeKey = key; query = "" }
                    OutlinedTextField(query, { query = it.take(100) }, Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text("ابحث في هذه الفئة") })
                    LazyColumn(Modifier.heightIn(max = 230.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(visible.take(100), key = { it.value }) { option ->
                            val selection = filters.facets.find { it.key == group.key }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                FilterChip(selected = option.value in selection?.include.orEmpty(),
                                    onClick = { filters = filters.withFacet(group.key, option.value, excluded = false) },
                                    label = { Text("⁨${option.label}⁩ · ⁦${option.count}⁩") },
                                    leadingIcon = if (group.key == WorkFacet.Genres.key) ({
                                        ViewerIcon(genreGlyph(option.value), LocalContentColor.current, Modifier.size(15.dp))
                                    }) else null,
                                    shape = CircleShape, modifier = Modifier.weight(1f))
                                FilterChip(selected = option.value in selection?.exclude.orEmpty(),
                                    onClick = { filters = filters.withFacet(group.key, option.value, excluded = true) },
                                    label = { Text("استبعاد") }, shape = CircleShape)
                            }
                        }
                        if (visible.isEmpty()) item { Text("لا توجد خيارات مطابقة.") }
                        if (visible.size > 100) item { Text("ضيّق البحث لعرض خيارات أخرى.") }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { apply(filters); dismiss() }, enabled = canApply) {
                Text(if (filters.count > 0) "تطبيق · ⁦${filters.count}⁩" else "تطبيق")
            }
        },
        dismissButton = {
            TextButton(onClick = { filters = BrowseFilters() }, enabled = filters.count > 0) { Text("إعادة ضبط") }
        },
    )
}
