package io.nahhasio.client

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ArtworkStudioServiceTest {
    @Test
    fun providerLanguageDefaultsFollowArtworkOwnerAndRole() {
        fun image(language: String) = StudioCandidate("asset", "preview", "fixture", null, null, language, null)
        val images = listOf(image("en-US"), image("ara"))
        assertEquals("ar", studioDefaultLanguage(StudioSlot(StudioRole.Poster), images))
        assertEquals("en", studioDefaultLanguage(StudioSlot(StudioRole.Poster), images.take(1)))
        assertEquals("en", studioDefaultLanguage(StudioSlot(StudioRole.Poster), listOf(image("ja"))))
        assertEquals("", studioDefaultLanguage(StudioSlot(StudioRole.Poster, "part"), images))
        assertEquals("", studioDefaultLanguage(StudioSlot(StudioRole.Banner), images))
        assertEquals("", studioDefaultLanguage(StudioSlot(StudioRole.Still, "part", "episode"), images))
        assertEquals(null, studioDefaultLanguage(StudioSlot(StudioRole.Logo), images))
    }

    private val work = StudioSnapshot("r".repeat(64), buildJsonObject {
        put("id", "work")
        put("canonicalTitle", "Fixture")
        put("tmdbId", 42)
        putJsonArray("installments") {
            addJsonObject {
                put("id", "season")
                put("kind", "season")
                putJsonArray("episodes") { addJsonObject { put("id", "episode"); put("number", "3") } }
            }
        }
    })

    @Test
    fun movieArtworkUsesTheSelectedFilmOrTheFirstFilmForTheWork() = runBlocking {
        val movies = StudioSnapshot("revision", Json.parseToJsonElement("""
            {
                "canonicalTitle":"Film collection",
                "format":"animated",
                "installments":[
                    {"id":"special","kind":"special","tmdbId":10},
                    {"id":"first","kind":"movie","tmdbId":42},
                    {"id":"second","kind":"movie","tmdbId":84}
                ]
            }
        """.trimIndent()).jsonObject)
        val requestedIds = mutableListOf<String?>()
        val service = service { operation, input ->
            assertEquals(StudioOperation.Search, operation)
            assertEquals("animated-movie", input.string("kind"))
            requestedIds += input.string("tmdbId")
            buildJsonObject { putJsonArray("candidates") {} }
        }

        service.find(movies, StudioSlot(StudioRole.Poster))
        service.find(movies, StudioSlot(StudioRole.Poster, "second"))

        assertEquals(listOf<String?>("42", "84"), requestedIds)
    }

    @Test
    fun episodeFetchUsesExactOwnerAndLoadsPreviewThroughServer() = runBlocking {
        val service = service { operation, input ->
            when (operation) {
                StudioOperation.EpisodeImages -> {
                    assertEquals("""{"tmdbId":42,"season":1,"episode":3}""", input.toString())
                    Json.parseToJsonElement("""[{"url":"https://image.tmdb.org/t/p/original/a.png","previewUrl":"https://image.tmdb.org/t/p/w300/a.png"}]""")
                }
                StudioOperation.Preview -> {
                    assertEquals("https://image.tmdb.org/t/p/w780/a.png", input.string("url"))
                    buildJsonObject { put("dataUrl", "data:image/png;base64,AAE=") }
                }
                else -> error("Unexpected $operation")
            }
        }
        val candidate = service.find(work, StudioSlot(StudioRole.Still, "season", "episode")).images.single()
        assertContentEquals(byteArrayOf(0, 1), service.preview(candidate, comparison = true))
    }

    @Test
    fun libraryUsesExactTargetTypeAndDoesNotReimportSelection() = runBlocking {
        var target = StudioRole.Poster
        val service = service { operation, input ->
            assertEquals(StudioOperation.Assets, operation)
            assertEquals(target.wire, input.string("role"))
            assertEquals("2", input.string("page"))
            Json.parseToJsonElement("""
                {"total":75,"items":[
                    {"id":"a","path":"/media/a.png","health":"healthy","width":10,"height":10},
                    {"id":"b","path":"/media/b.png","health":"missing"}
                ]}
            """.trimIndent())
        }
        for (role in StudioRole.entries) {
            target = role
            val page = service.library("", 2, role)
            assertTrue(page.hasNext)
            assertEquals("/media/a.png", service.resolve(StudioDraft.Existing(page.images.single()), role, work.title))
        }
    }

    @Test
    fun refusesToSaveReviewWithAnUnexpectedField() = runBlocking {
        val service = service { operation, _ ->
            assertEquals(StudioOperation.Review, operation)
            Json.parseToJsonElement("""
                {"ticket":"preview","records":[{"id":"work","changes":[{"path":"titleAr","after":"unexpected"}]}]}
            """.trimIndent())
        }
        assertFailsWith<IllegalStateException> {
            service.apply(work, mapOf(StudioSlot(StudioRole.Poster) to "/media/a.png"))
        }
        Unit
    }

    private fun service(call: suspend (StudioOperation, JsonObject) -> JsonElement) =
        ArtworkStudioService(call, { error("Not used") })
}
