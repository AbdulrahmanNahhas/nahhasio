package io.nahhasio.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

internal enum class ViewerGlyph { Home, Browse, Search, Account, Back, Chevron, Mail, Server, Lock, Check, Calendar, Orbit, Episodes, Music, Studio, Award, People, Download,
    Poster, Banner, Type, Table, Reset, Close, Settings, More, Layers, Plus, Play, Pause, Forward, Info, Star, Bookmark, Eye,
    Heart, External, Link, Chat, Sort, FilledPlay, Tick, Swords, Book, Warning, Note, Clock, Upload, Artwork, FilledBookmark, FilledStar, Logout }

@Composable
internal fun ViewerIcon(glyph: ViewerGlyph, color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        val stroke = 1.8f * unit
        fun p(x: Number, y: Number) = Offset(x.toFloat() * unit, y.toFloat() * unit)
        fun line(x: Number, y: Number, x2: Number, y2: Number) =
            drawLine(color, p(x, y), p(x2, y2), stroke, StrokeCap.Round)
        fun circle(x: Number, y: Number, radius: Float) = drawCircle(color, radius * unit, p(x, y), style = Stroke(stroke))
        fun rect(x: Int, y: Int, w: Int, h: Int) =
            drawRoundRect(color, p(x, y), Size(w * unit, h * unit), CornerRadius(2f * unit), style = Stroke(stroke))
        when (glyph) {
            ViewerGlyph.Home -> {
                line(3, 10, 12, 3); line(12, 3, 21, 10)
                line(5, 9, 5, 21); line(19, 9, 19, 21); line(5, 21, 19, 21)
                line(10, 21, 10, 14); line(10, 14, 14, 14); line(14, 14, 14, 21)
            }
            ViewerGlyph.Browse -> {
                circle(12, 12, 9f)
                line(9, 9, 16, 8); line(16, 8, 15, 15); line(15, 15, 8, 16); line(8, 16, 9, 9)
            }
            ViewerGlyph.Search -> { circle(10, 10, 6.5f); line(15, 15, 21, 21) }
            ViewerGlyph.Account -> {
                circle(12, 8, 3.5f)
                drawArc(color, 180f, 180f, false, p(4, 14), Size(16 * unit, 13 * unit), style = Stroke(stroke))
            }
            ViewerGlyph.Logout -> {
                line(11, 4, 5, 4); line(5, 4, 5, 20); line(5, 20, 11, 20)
                line(10, 12, 21, 12); line(21, 12, 17, 8); line(21, 12, 17, 16)
            }
            ViewerGlyph.Back -> { line(4, 12, 20, 12); line(20, 12, 14, 6); line(20, 12, 14, 18) }
            ViewerGlyph.Chevron -> { line(8, 10, 12, 14); line(12, 14, 16, 10) }
            ViewerGlyph.Mail -> {
                rect(3, 5, 18, 14); line(4, 7, 12, 13); line(12, 13, 20, 7)
            }
            ViewerGlyph.Server -> { rect(3, 4, 18, 6); rect(3, 14, 18, 6); line(7, 7, 8, 7); line(7, 17, 8, 17) }
            ViewerGlyph.Lock -> {
                rect(5, 10, 14, 11); line(8, 10, 8, 6); line(16, 10, 16, 6); line(8, 6, 12, 3)
                line(12, 3, 16, 6); line(12, 14, 12, 17)
            }
            ViewerGlyph.Calendar -> { rect(3, 5, 18, 16); line(3, 10, 21, 10); line(8, 3, 8, 7); line(16, 3, 16, 7) }
            ViewerGlyph.Orbit -> { circle(12, 12, 8f); circle(12, 12, 2f); line(4, 17, 20, 7) }
            ViewerGlyph.Episodes -> { rect(3, 8, 18, 13); line(3, 12, 21, 12); line(3, 8, 20, 3); line(8, 6, 10, 8) }
            ViewerGlyph.Music -> { line(9, 17, 9, 5); line(9, 5, 19, 3); line(19, 3, 19, 15); circle(6, 18, 3f); circle(16, 16, 3f) }
            ViewerGlyph.Studio -> { rect(5, 3, 14, 18); line(9, 8, 15, 8); line(9, 12, 15, 12); line(9, 16, 15, 16) }
            ViewerGlyph.Award -> { circle(12, 9, 5f); line(9, 13, 7, 21); line(15, 13, 17, 21); line(7, 21, 12, 18); line(12, 18, 17, 21) }
            ViewerGlyph.People -> {
                circle(9, 8, 3.5f); drawArc(color, 180f, 180f, false, p(2, 14), Size(14 * unit, 12 * unit), style = Stroke(stroke))
                circle(18, 9, 2f); drawArc(color, 270f, 90f, false, p(14, 14), Size(8 * unit, 12 * unit), style = Stroke(stroke))
            }
            ViewerGlyph.Download -> { line(12, 3, 12, 15); line(8, 11, 12, 15); line(16, 11, 12, 15); line(4, 16, 4, 21); line(4, 21, 20, 21); line(20, 21, 20, 16) }
            ViewerGlyph.Upload -> { line(12, 3, 12, 15); line(8, 7, 12, 3); line(16, 7, 12, 3); line(4, 16, 4, 21); line(4, 21, 20, 21); line(20, 21, 20, 16) }
            ViewerGlyph.Artwork -> { rect(3, 4, 18, 16); line(3, 17, 9, 11); line(9, 11, 13, 15); line(13, 15, 16, 12); line(16, 12, 21, 17); rect(14, 7, 2, 2) }
            ViewerGlyph.Layers -> {
                line(3, 10, 12, 4); line(12, 4, 21, 10); line(21, 10, 12, 16); line(12, 16, 3, 10)
                line(3, 15, 12, 21); line(12, 21, 21, 15)
            }
            ViewerGlyph.Poster -> rect(6, 3, 12, 18)
            ViewerGlyph.Banner -> rect(3, 6, 18, 12)
            ViewerGlyph.Type -> { line(5, 5, 19, 5); line(12, 5, 12, 20); line(9, 20, 15, 20) }
            ViewerGlyph.Table -> { rect(3, 5, 18, 14); line(3, 10, 21, 10); line(3, 15, 21, 15); line(9, 10, 9, 19) }
            ViewerGlyph.Reset -> {
                drawArc(color, 210f, 290f, false, p(4, 4), Size(16 * unit, 16 * unit), style = Stroke(stroke))
                line(4, 4, 4, 10); line(4, 10, 10, 10)
            }
            ViewerGlyph.More -> {
                for (x in listOf(5, 12, 19)) drawCircle(color, 1.4f * unit, p(x, 12))
            }
            ViewerGlyph.Plus -> { line(12, 5, 12, 19); line(5, 12, 19, 12) }
            ViewerGlyph.Play -> { line(8, 5, 19, 12); line(19, 12, 8, 19); line(8, 19, 8, 5) }
            ViewerGlyph.FilledPlay -> drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(7 * unit, 4 * unit); lineTo(21 * unit, 12 * unit); lineTo(7 * unit, 20 * unit); close()
            }, color)
            ViewerGlyph.Heart -> drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(12 * unit, 20 * unit)
                cubicTo(2 * unit, 14 * unit, 1 * unit, 8 * unit, 5 * unit, 5 * unit)
                cubicTo(8 * unit, 3 * unit, 11 * unit, 5 * unit, 12 * unit, 7 * unit)
                cubicTo(13 * unit, 5 * unit, 16 * unit, 3 * unit, 19 * unit, 5 * unit)
                cubicTo(23 * unit, 8 * unit, 22 * unit, 14 * unit, 12 * unit, 20 * unit)
            }, color, style = Stroke(stroke))
            ViewerGlyph.External -> {
                line(13, 4, 20, 4); line(20, 4, 20, 11); line(20, 4, 10, 14)
                line(9, 6, 4, 6); line(4, 6, 4, 20); line(4, 20, 18, 20); line(18, 20, 18, 15)
            }
            ViewerGlyph.Link -> { rect(2, 8, 12, 8); rect(10, 8, 12, 8); line(8, 12, 16, 12) }
            ViewerGlyph.Chat -> { rect(3, 4, 18, 13); line(4, 16, 4, 21); line(4, 21, 9, 17) }
            ViewerGlyph.Sort -> {
                line(7, 4, 7, 20); line(3, 8, 7, 4); line(7, 4, 11, 8)
                line(17, 4, 17, 20); line(13, 16, 17, 20); line(17, 20, 21, 16)
            }
            ViewerGlyph.Pause -> { line(9, 5, 9, 19); line(15, 5, 15, 19) }
            ViewerGlyph.Forward -> { line(15, 6, 9, 12); line(9, 12, 15, 18) }
            ViewerGlyph.Info -> { circle(12, 12, 9f); line(12, 11, 12, 16); circle(12, 7, .55f) }
            ViewerGlyph.Star, ViewerGlyph.FilledStar -> {
                val points = listOf(p(12, 3), p(15, 9), p(21, 10), p(17, 15), p(18, 21),
                    p(12, 18), p(6, 21), p(7, 15), p(3, 10), p(9, 9), p(12, 3))
                if (glyph == ViewerGlyph.FilledStar) {
                    drawPath(Path().apply {
                        moveTo(points.first().x, points.first().y)
                        points.drop(1).forEach { lineTo(it.x, it.y) }
                        close()
                    }, color)
                } else points.zipWithNext { a, b -> drawLine(color, a, b, stroke, StrokeCap.Round) }
            }
            ViewerGlyph.Close -> { line(6, 6, 18, 18); line(6, 18, 18, 6) }
            ViewerGlyph.Settings -> {
                line(3, 6, 21, 6); line(3, 12, 21, 12); line(3, 18, 21, 18)
                line(9, 3, 9, 9); line(15, 9, 15, 15); line(8, 15, 8, 21)
            }
            ViewerGlyph.Check -> { circle(12, 12, 9f); line(8, 12, 11, 15); line(11, 15, 16, 9) }
            ViewerGlyph.Tick -> { line(5, 12, 10, 17); line(10, 17, 19, 7) }
            ViewerGlyph.Clock -> { circle(12, 12, 9f); line(12, 7, 12, 12); line(12, 12, 16, 14) }
            ViewerGlyph.Swords -> {
                line(4, 4, 19, 19); line(4, 4, 4, 8); line(4, 8, 16, 20); line(15, 21, 21, 15)
                line(20, 4, 20, 8); line(20, 4, 15, 9); line(20, 8, 17, 11)
                line(9, 15, 4, 20); line(3, 16, 8, 21)
            }
            ViewerGlyph.Book -> {
                line(12, 6, 12, 20); line(12, 6, 8, 4); line(8, 4, 3, 4); line(3, 4, 3, 18)
                line(3, 18, 8, 18); line(8, 18, 12, 20); line(12, 6, 16, 4); line(16, 4, 21, 4)
                line(21, 4, 21, 18); line(21, 18, 16, 18); line(16, 18, 12, 20)
            }
            ViewerGlyph.Warning -> {
                line(12, 3, 22, 20); line(22, 20, 2, 20); line(2, 20, 12, 3)
                line(12, 9, 12, 13); line(12, 16, 12, 16)
            }
            ViewerGlyph.Note -> {
                line(5, 3, 14, 3); line(14, 3, 19, 8); line(19, 8, 19, 21); line(19, 21, 5, 21)
                line(5, 21, 5, 3); line(14, 3, 14, 8); line(14, 8, 19, 8)
                line(8, 12, 16, 12); line(8, 16, 16, 16)
            }
            ViewerGlyph.Bookmark -> {
                line(7, 4, 17, 4); line(17, 4, 17, 20); line(17, 20, 12, 16)
                line(12, 16, 7, 20); line(7, 20, 7, 4)
            }
            ViewerGlyph.FilledBookmark -> drawPath(Path().apply {
                moveTo(7 * unit, 4 * unit)
                lineTo(17 * unit, 4 * unit)
                lineTo(17 * unit, 20 * unit)
                lineTo(12 * unit, 16 * unit)
                lineTo(7 * unit, 20 * unit)
                close()
            }, color)
            ViewerGlyph.Eye -> {
                drawArc(color, 200f, 140f, false, p(2, 6), Size(20 * unit, 12 * unit), style = Stroke(stroke))
                drawArc(color, 20f, 140f, false, p(2, 6), Size(20 * unit, 12 * unit), style = Stroke(stroke))
                circle(12, 12, 2.4f)
            }
        }
    }
}
