package io.nahhasio.client

import androidx.compose.foundation.layout.FlowRow
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.WorkShortcut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.WorkDetail

@Composable
internal fun WorkLinks(detail: WorkDetail, model: ViewerViewModel, relatedOnly: Boolean = false) {
    val entities = remember(detail) {
        detail.awards.mapNotNull { ViewerRoute.Detail.of(ViewerDetail.Award, it.organizationSlug, it.organizationName) }
            .distinctBy { it.id }
    }
    val related = remember(detail) { detail.relations.filter { it.workId != detail.id && isServerId(it.workId) }.distinctBy { it.workId } }
    val hasTrailers = !relatedOnly && !detail.trailers.isNullOrEmpty()
    if ((relatedOnly || entities.isEmpty()) && related.isEmpty() && !hasTrailers) return
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("استكشف المزيد", Modifier.padding(vertical = 3.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (route in if (relatedOnly) emptyList() else entities) {
                WorkShortcut(route.title ?: route.kind.label, ViewerGlyph.Award) { model.navigate(route) }
            }
            if (hasTrailers) {
                val page = ViewerDestination.Trailers
                WorkShortcut(page.label, ViewerGlyph.Episodes) { model.navigate(page) }
            }
            for (relation in related) {
                WorkShortcut(relation.titleAr?.takeIf(String::isNotBlank) ?: relation.canonicalTitle, ViewerGlyph.Link) {
                    model.openWork(relation.workId)
                }
            }
        }
    }
}
