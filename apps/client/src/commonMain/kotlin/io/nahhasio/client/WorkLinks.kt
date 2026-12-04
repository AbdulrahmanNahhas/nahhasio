package io.nahhasio.client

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
internal fun WorkLinks(detail: WorkDetail, model: ViewerViewModel, relatedOnly: Boolean = false, showHeading: Boolean = true) {
    val entities = remember(detail) {
        detail.awards.mapNotNull { ViewerRoute.Detail.of(ViewerDetail.Award, it.organizationSlug, it.organizationName) }
            .distinctBy { it.id }
    }
    val related = remember(detail) { detail.relations.filter { it.workId != detail.id && isServerId(it.workId) }.distinctBy { it.workId } }
    val hasTrailers = !relatedOnly && !detail.trailers.isNullOrEmpty()
    if ((relatedOnly || entities.isEmpty()) && related.isEmpty() && !hasTrailers) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showHeading) Text("استكشف المزيد", Modifier.padding(vertical = 5.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        for (route in if (relatedOnly) emptyList() else entities) {
            WorkSectionLink(route.title ?: route.kind.label, ViewerGlyph.Award) { model.navigate(route) }
        }
        if (hasTrailers) {
            val page = ViewerDestination.Trailers
            WorkSectionLink(page.label, ViewerGlyph.Episodes) { model.navigate(page) }
        }
        for (relation in related) {
            WorkSectionLink(relation.titleAr?.takeIf(String::isNotBlank) ?: relation.canonicalTitle, ViewerGlyph.Link) {
                model.openWork(relation.workId)
            }
        }
    }
}
