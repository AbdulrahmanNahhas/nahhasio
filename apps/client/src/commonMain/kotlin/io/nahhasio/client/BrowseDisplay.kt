package io.nahhasio.client

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable

@Serializable
internal enum class CardArtwork(val label: String, val ratio: Float) {
    Poster("ملصقات", 2f / 3), Banner("لافتات", 16f / 9), Logo("شعارات", 16f / 9),
}

@Serializable
internal enum class CardDensity(val label: String) {
    Compact("صغير"), Comfortable("كبير"),
}

@Serializable
internal data class CardDisplay(
    val density: CardDensity = CardDensity.Compact,
    val title: Boolean = true,
    val metadata: Boolean = true,
    val score: Boolean = true,
    val status: Boolean = true,
    val progress: Boolean = true,
    val originalTitle: Boolean = false,
    val borderless: Boolean = false,
)

@Serializable
internal data class BrowseDisplay(
    val artwork: CardArtwork = CardArtwork.Poster,
    val cardViews: Map<CardArtwork, CardDisplay> = emptyMap(),
    val table: Boolean = false,
    val tablePosters: Boolean = true,
    val tableDensity: CardDensity = CardDensity.Compact,
    val tableOptions: CardDisplay = CardDisplay(),
) {
    val card: CardDisplay get() = cardViews[artwork] ?: when (artwork) {
        CardArtwork.Poster -> CardDisplay(density = CardDensity.Comfortable, title = false, metadata = false, status = false)
        CardArtwork.Banner -> CardDisplay()
        CardArtwork.Logo -> CardDisplay(density = CardDensity.Comfortable, borderless = true)
    }

    fun editCard(update: CardDisplay.() -> CardDisplay) = copy(cardViews = cardViews + (artwork to card.update()))
    fun editTable(update: CardDisplay.() -> CardDisplay) = copy(tableOptions = tableOptions.update())

    fun cardWidth(layout: ViewerLayout) = when (artwork) {
        CardArtwork.Poster -> if (layout.narrow) {
            if (card.density == CardDensity.Compact) 105.dp else 148.dp
        } else layout.posterMinWidth + 20.dp + if (card.density == CardDensity.Compact) 0.dp else 34.dp
        CardArtwork.Banner -> if (layout.narrow) {
            if (card.density == CardDensity.Compact) 148.dp else 240.dp
        } else {
            if (card.density == CardDensity.Compact) 228.dp else 310.dp
        }
        CardArtwork.Logo -> if (layout.narrow) {
            if (card.density == CardDensity.Compact) 116.dp else 155.dp
        } else {
            if (card.density == CardDensity.Compact) 148.dp else 200.dp
        }
    }

    fun columns(layout: ViewerLayout): Int {
        val available = minOf(layout.width, layout.contentWidth) - layout.gutter * 2
        val withGap = available + layout.posterGap
        fun count(width: Dp) =
            (withGap / (width + layout.posterGap)).toInt().coerceAtLeast(1)
        val columns = count(cardWidth(layout))
        if (card.density == CardDensity.Compact || (layout.narrow && artwork == CardArtwork.Poster)) return columns
        val compactWidth = editCard { copy(density = CardDensity.Compact) }.cardWidth(layout)
        return minOf(columns, (count(compactWidth) - 1).coerceAtLeast(1))
    }

    fun singleColumnWidth(layout: ViewerLayout) = minOf((layout.width - layout.gutter * 2).coerceAtLeast(0.dp), when {
        card.density == CardDensity.Compact -> cardWidth(layout)
        artwork == CardArtwork.Poster -> maxOf(230.dp, cardWidth(layout))
        else -> cardWidth(layout)
    })
}
