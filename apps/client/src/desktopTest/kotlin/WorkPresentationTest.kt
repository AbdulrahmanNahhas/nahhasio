package io.nahhasio.client

import io.nahhasio.client.ui.ViewerGlyph
import androidx.compose.ui.graphics.Color
import io.nahhasio.client.api.model.Artwork
import io.nahhasio.client.api.model.Vocabulary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkPresentationTest {
    @Test
    fun facetChipsKeepCanonicalKeysSeparateFromDisplayLabels() {
        val genre = Vocabulary("1", "mystery", "Mystery", "mystery", "", "")
        val country = Vocabulary("2", "jp", "JP", "JP", "", "")
        assertEquals(WorkFacetChip(WorkFacet.Genres, "mystery", "غموض", ViewerGlyph.Search),
            vocabularyChips(WorkFacet.Genres, listOf(genre, genre)).single())
        assertEquals(WorkFacetChip(WorkFacet.Countries, "jp", "🇯🇵 اليابان"),
            vocabularyChips(WorkFacet.Countries, listOf(country)).single())
        assertEquals(WorkFacetChip(WorkFacet.DubLanguages, "ja", "اليابانية"),
            languageChips(listOf("ja"), WorkFacet.DubLanguages).single())
    }

    @Test
    fun scoresUseTheSameGreenAndBlueBandsOnBrowseAndWork() {
        assertEquals(Color(0xFF46BF78), catalogScoreTone(89))
        assertEquals(Color(0xFF6FC4FF), catalogScoreTone(90))
        assertEquals(catalogScoreTone(90), catalogScoreTone(93))
    }

    @Test
    fun episodeOriginalsAreBoundedByDimensionsAndBytes() {
        val still = Artwork("still", "", "image/jpeg", 1920, 1080, 320_000, "", "", 50, 50)
        assertTrue(useOriginalEpisodeArtwork(still))
        assertFalse(useOriginalEpisodeArtwork(still.copy(width = 3840)))
        assertFalse(useOriginalEpisodeArtwork(still.copy(width = 2300, height = 2300)))
        assertFalse(useOriginalEpisodeArtwork(still.copy(byteSize = 5 * 1024 * 1024)))
        assertFalse(useOriginalEpisodeArtwork(still.copy(width = 0)))
    }
}
