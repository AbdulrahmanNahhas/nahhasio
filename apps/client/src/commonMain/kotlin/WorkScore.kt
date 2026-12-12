package io.nahhasio.client

import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.hoverable
import io.nahhasio.client.ui.SurfaceKind
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Scores
import io.nahhasio.client.api.model.WorkDetail
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class ScoreCriterion(
    val label: String, val axis: String, val weight: Double, val field: (Scores) -> Double?,
)

private val scoreCriteria = listOf(
    ScoreCriterion("القصة والحبكة", "القصة", .25, Scores::story),
    ScoreCriterion("الشخصيات", "الشخصيات", .20, Scores::characters),
    ScoreCriterion("العمق", "العمق", .20, Scores::depth),
    ScoreCriterion("بناء العالم", "بناء العالم", .10, Scores::worldBuilding),
    ScoreCriterion("الأصالة", "الأصالة", .10, Scores::originality),
    ScoreCriterion("الإبداع والتنفيذ", "التنفيذ", .15, Scores::craft),
)

// The React rating palette, converted from OKLCH to sRGB.
private val scoreColors = listOf(
    Color(0xFFE75E70), Color(0xFFF3606B), Color(0xFFFF6364), Color(0xFFFF7064),
    Color(0xFFFF7C63), Color(0xFFFF883E), Color(0xFFFE9839), Color(0xFFF6AD3B),
    Color(0xFF35C572), Color(0xFF3EB7F7), Color(0xFF72BAFF),
)

private fun scoreColor(score: Double) = scoreColors[score.toInt().coerceIn(0, 10)]

internal fun catalogScoreTone(score: Int): Color = when {
    score >= 90 -> Color(0xFF6FC4FF)
    score >= 75 -> Color(0xFF46BF78)
    score >= 60 -> Color(0xFFED9746)
    else -> Color(0xFFF7857D)
}

internal fun criterionScores(scores: Scores?): List<Double?> =
    scoreCriteria.map { criterion -> scores?.let(criterion.field)?.takeIf { it in 0.0..10.0 } }

internal fun installmentScore(values: List<Double?>): Double? {
    if (values.size != scoreCriteria.size || values.any { it == null }) return null
    return (scoreCriteria.indices.sumOf { checkNotNull(values[it]) * scoreCriteria[it].weight } * 10).roundToInt() / 10.0
}

internal fun formatCriterionScore(value: Double): String =
    ((value * 100).roundToInt() / 100.0).toString().removeSuffix(".0")

@Composable
internal fun WorkScoreHeader(detail: WorkDetail, helpOpen: Boolean, toggleHelp: () -> Unit, modifier: Modifier) {
    val rating = detail.score.rating
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (rating != null) {
            val color = scoreColor(rating)
            Surface(
                shape = Design.current.shape(SurfaceKind.Card, 1), color = color.copy(alpha = .12f),
                border = BorderStroke(1.dp, color.copy(alpha = .35f)),
            ) {
                Column(Modifier.sizeIn(minWidth = 62.dp, minHeight = 62.dp).padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("⁦${(rating * 10).roundToInt()}⁩", color = color,
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("من ⁦100⁩", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⁨${detail.displayTitle()}⁩", Modifier.weight(1f, fill = false).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                IconButton(toggleHelp, Modifier.semantics {
                    contentDescription = "كيف يُحسب التقييم؟"
                    stateDescription = if (helpOpen) "موسّع" else "مطوي"
                }) {
                    val color = if (helpOpen) MaterialTheme.colorScheme.primary else LocalContentColor.current
                    Box(Modifier.size(16.dp).border(1.4.dp, color, CircleShape).clearAndSetSemantics {},
                        contentAlignment = Alignment.Center) {
                        Text("؟", color = color, style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text("الأجزاء المحتسبة ⁦${detail.score.scored}⁩ من ⁦${detail.score.total}⁩",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun WorkScore(detail: WorkDetail, showHelp: Boolean) {
    val parts = remember(detail.installments) { detail.installments.map { it to criterionScores(it.scores) } }
    val complete = parts.map { it.second }.filter { values -> values.all { it != null } }
    val rating = detail.score.rating
    var expanded by remember(detail.id) { mutableStateOf(setOf<String>()) }

    if (showHelp) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("كيف يُحسب التقييم؟", style = MaterialTheme.typography.titleMedium)
                Text(
                    "تقييم العمل هو متوسط الدرجات الموزونة للأجزاء المكتملة، ويُقرّب مرة واحدة إلى منزلة عشرية.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(scoreCriteria.joinToString("، ") { "${it.label} ⁦${(it.weight * 100).roundToInt()}%⁩" },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (parts.none { (_, values) -> values.any { it != null } }) {
        Text("لم يُقيّم هذا العمل بعد", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }

    if (rating != null && complete.isNotEmpty()) {
        val averages = scoreCriteria.indices.map { index -> complete.map { checkNotNull(it[index]) }.average() }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 540.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)) {
                        CriterionRows(averages, Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                    }
                    ScoreRadar(averages, rating, Modifier.weight(1f))
                }
            } else {
                CriterionRows(averages, Modifier.fillMaxWidth())
            }
        }
    } else {
        Text("يظهر التقييم الكلي عند اكتمال المعايير الستة في أحد الأجزاء.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    if (parts.size > 1 || rating == null) {
        val design = Design.current
        val p = design.colors
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            parts.forEach { (part, values) ->
                key(part.id) {
                    val open = part.id in expanded
                    val partRating = installmentScore(values)
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    val interaction = remember { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    val focused by interaction.collectIsFocusedAsState()
                    val shape = design.shape(SurfaceKind.Control, 1)
                    Row(
                        Modifier.fillMaxWidth().clip(shape).background(if (open || hovered || focused) p.raised else p.canvas)
                            .hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
                            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                                expanded = if (open) expanded - part.id else expanded + part.id
                            }.semantics { stateDescription = if (open) "موسّع" else "مطوي" }
                            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("⁨${part.displayTitle()}⁩", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        if (partRating == null) {
                            Text(if (values.any { it != null }) "غير مكتمل" else "غير مقيّم",
                                color = muted, style = MaterialTheme.typography.labelMedium)
                        } else {
                            Text(buildAnnotatedString {
                                append("⁦")
                                withStyle(SpanStyle(color = scoreColor(partRating), fontWeight = FontWeight.SemiBold)) {
                                    append(partRating.toString())
                                }
                                withStyle(SpanStyle(color = muted)) { append(" / 10") }
                                append("⁩")
                            })
                        }
                        ViewerIcon(ViewerGlyph.Chevron, muted, Modifier.size(18.dp).rotate(if (open) 180f else 0f))
                    }
                    if (open) CriterionRows(values, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun CriterionRows(values: List<Double?>, modifier: Modifier) {
    Column(modifier) {
        scoreCriteria.forEachIndexed { index, criterion ->
            if (index > 0) ViewerDivider()
            val value = values[index]
            Row(Modifier.fillMaxWidth().heightIn(min = 39.dp).padding(vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(criterion.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (value == null) {
                        Text("غير مقيّم", Modifier.fillMaxWidth(), textAlign = TextAlign.End,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    } else {
                        Box(Modifier.weight(1f).height(8.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .11f), CircleShape)) {
                            Box(Modifier.fillMaxWidth((value / 10).toFloat()).fillMaxHeight().background(scoreColor(value), CircleShape))
                        }
                        Text("⁦${formatCriterionScore(value)}⁩", Modifier.width(40.dp), textAlign = TextAlign.End,
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private fun radarPoint(index: Int, radius: Float): Offset {
    val angle = -PI / 2 - index * PI / 3
    return Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat())
}

@Composable
private fun ScoreRadar(values: List<Double>, rating: Double, modifier: Modifier) {
    val outline = scoreColor(rating)
    // The accessible criterion rows already provide the same data.
    Layout(content = {
        Canvas(Modifier) {
            val radius = size.width * (110f / 360)
            fun point(index: Int, scale: Double) = center + radarPoint(index, (radius * scale).toFloat())
            fun ring(scales: List<Double>) = Path().apply {
                scales.forEachIndexed { index, scale ->
                    val p = point(index, scale)
                    if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
                close()
            }
            repeat(5) { level ->
                drawPath(ring(List(scoreCriteria.size) { (level + 1) / 5.0 }), viewerLine, style = Stroke(1.dp.toPx()))
            }
            repeat(scoreCriteria.size) { drawLine(viewerLine, center, point(it, 1.0), 1.dp.toPx()) }
            val scales = values.map { it / 10 }
            val polygon = ring(scales)
            drawPath(polygon, outline.copy(alpha = .15f))
            drawPath(polygon, outline, style = Stroke(2.dp.toPx()))
            scales.forEachIndexed { index, scale ->
                drawCircle(scoreColor(values[index]), 3.dp.toPx(), point(index, scale))
            }
        }
        scoreCriteria.forEach {
            Text(it.axis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }, modifier = modifier.aspectRatio(360f / 320).clearAndSetSemantics {}) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val chart = measurables.first().measure(Constraints.fixed(width, height))
        val labels = measurables.drop(1).map { it.measure(Constraints(maxWidth = width / 3)) }
        layout(width, height) {
            chart.place(0, 0)
            labels.forEachIndexed { index, label ->
                val offset = radarPoint(index, width * (132f / 360))
                // Physical placement keeps the labels aligned with the canvas axes in RTL.
                label.place((width / 2f + offset.x - label.width / 2f).roundToInt(),
                    (height / 2f + offset.y - label.height / 2f).roundToInt())
            }
        }
    }
}
