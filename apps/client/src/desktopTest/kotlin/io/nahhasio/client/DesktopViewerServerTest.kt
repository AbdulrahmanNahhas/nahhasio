package io.nahhasio.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopViewerServerTest {
    @Test
    fun playsCatalogTorrentAndPreservesEpisodeChoiceAndPosition() = runBlocking {
        val library = fixtureLibrary()
        assertTrue(desktopPlayerAvailable)
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(library)
                login("admin@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            withContext(Dispatchers.Main) { viewer.openWork("97100000-0000-4000-8000-000000000001") }
            val part = assertNotNull(viewer.idle().work?.detail).installments.single()
            val episode = part.episodes[1]
            withContext(Dispatchers.Main) {
                viewer.openEpisode(episode.id)
                viewer.openTorrentSources(part.id)
            }
            val (choice, alternate) = assertNotNull(viewer.idle().torrent?.choices).sources
            withContext(Dispatchers.Main) { viewer.playTorrent(choice.id) }
            val started = withTimeout(24_000) { viewer.state.first { !it.busy } }
            assertNull(started.error)
            val playback = assertNotNull(started.playback)
            withDesktopPlayer(DesktopPlayback.Remote(playback)) { native, source ->
                withTimeout(18_000) {
                    val samples = mutableSetOf<Int>()
                    while (samples.size < 3) {
                        pollFrame(native, source)?.let { frame ->
                            var rgb = 0
                            for (i in frame.indices step 68) {
                                for (channel in 0..2) rgb = 31 * rgb + frame[i + channel]
                            }
                            samples += rgb
                        }
                        delay(16)
                    }
                }
                val tracks = playerTracks(native)
                val audio = tracks.single { !it.subtitle && it.language == "ara" }
                val subtitle = tracks.single { it.subtitle && it.language == "ara" }
                NativeProof.selectTrack(native, false, audio.id)
                NativeProof.selectTrack(native, true, subtitle.id)
                withTimeout(6_000) {
                    while (playerTracks(native).count { it.language == "ara" && it.active } != 2) {
                        pollFrame(native, source)
                        delay(45)
                    }
                }
                NativeProof.seek(native, 11.0)
                withTimeout(10_000) {
                    while (playerStatus(native).position < 11.0) {
                        pollFrame(native, source)
                        delay(16)
                    }
                }
                assertNotNull(withTimeout(4_000) {
                    var frame = pollFrame(native, source)
                    while (frame == null) {
                        delay(16)
                        frame = pollFrame(native, source)
                    }
                    frame
                })
                withContext(Dispatchers.Main) { viewer.reportPosition(playerStatus(native).position) }
            }
            withContext(Dispatchers.Main) { viewer.loadPlayerSources() }
            assertEquals(episode.id, viewer.state.value.work?.episode?.id)
            assertEquals(playback, viewer.state.value.playback)
            assertEquals(choice.id, viewer.state.value.torrent?.selectedId)
            assertEquals(false, viewer.state.value.torrent?.visible)
            // The drawer keeps the session alive until the alternate is selected.
            playback.keepAlive()
            withContext(Dispatchers.Main) { viewer.selectPlayerSource(alternate.id) }
            val reopened = withTimeout(24_000) { viewer.state.first { !it.busy } }
            assertNull(reopened.error)
            assertNotNull(reopened.playback)
            assertTrue(reopened.playbackStart >= 11.0)
            assertEquals(alternate.id, reopened.torrent?.selectedId)
            assertTrue(assertFailsWith<ViewerException> { playback.keepAlive() }.reason in
                setOf(ViewerError.NotFound, ViewerError.PlaybackExpired))
            withContext(Dispatchers.Main) { viewer.nextEpisode() }
            val next = viewer.idle()
            val nextId = part.episodes[2].id
            assertEquals(nextId, next.work?.episode?.id)
            assertEquals(nextId, next.torrent?.target?.episodeId)
            assertTrue(next.torrent?.visible == true)
            assertNull(next.playback)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
        }
    }

    @Test
    fun rendersMovingFramesFromAnAuthenticatedEpisodeAndReturnsToIt() = runBlocking {
        val library = fixtureLibrary()
        assertTrue(desktopPlayerAvailable)
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(library)
                login("admin@demo.local", "demo12345")
            }
        }
        assertNull(viewer.idle().error)
        withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Home) }
        val featured = assertNotNull(viewer.idle().home).featured.orEmpty()
            .single { it.id == "97100000-0000-4000-8000-000000000001" }
        withContext(Dispatchers.Main) { viewer.watchFeatured(featured.id, canPlay = true) }
        val started = viewer.idle()
        assertNull(started.error)
        val part = assertNotNull(started.work?.detail).installments.single()
        assertEquals(part.episodes.first().id, started.work?.episode?.id)
        assertNotNull(started.playback)
        val episode = part.episodes[1]
        withContext(Dispatchers.Main) { viewer.nextEpisode() }
        assertEquals(episode.id, viewer.idle().work?.episode?.id)
        val playback = kotlin.test.assertIs<LinkedPlayback>(viewer.idle().playback)
        assertEquals("97500000-0000-4000-8000-000000000002", playback.file.id)
        withDesktopPlayer(DesktopPlayback.Remote(playback)) { native, source ->
            withTimeout(12_000) {
                val samples = mutableSetOf<Int>()
                while (samples.size < 3) {
                    pollFrame(native, source)?.let { frame ->
                        if (frame.any { it != 0.toByte() }) samples += frame.contentHashCode()
                    }
                    delay(16)
                }
            }
            assertTrue(playerStatus(native).duration in 17.0..19.0)
            suspend fun awaitStatus(accept: (PlayerStatus) -> Boolean) = withTimeout(6_000) {
                var sample = playerStatus(native)
                while (!accept(sample)) {
                    pollFrame(native, source)
                    sample = playerStatus(native)
                    delay(16)
                }
            }
            NativeProof.control(native, 0)
            awaitStatus { it.paused }
            NativeProof.seek(native, 12.0)
            awaitStatus { it.position in 11.9..12.2 && it.paused }
            NativeProof.control(native, 0)
            awaitStatus { it.position > 12.2 && !it.paused }
        }
        withContext(Dispatchers.Main) { viewer.back() }
        assertNull(viewer.state.value.playback)
        assertEquals(episode.id, viewer.state.value.work?.episode?.id)
        withContext(Dispatchers.Main) { viewer.logout() }
        assertNull(viewer.idle().error)
    }

    @Test
    fun readsOnlyVerifiedRangesForTheSelectedEpisode() = runBlocking {
        val library = fixtureLibrary()
        val api = ViewerApi(library, desktopHttpClient())
        val file = try {
            api.login("admin@demo.local", "demo12345")
            val work = api.work("97100000-0000-4000-8000-000000000001")
            val part = work.installments.single()
            val episode = part.episodes.first()
            val target = assertNotNull(LinkedTarget.from(work, part.id, episode.id))
            val another = assertNotNull(LinkedTarget.from(work, part.id, part.episodes[2].id))
            assertNull(LinkedTarget.from(work, part.id, null))
            assertTrue(api.linkedFiles(another).isEmpty())
            val found = api.linkedFiles(target).single()
            assertEquals(LinkedFile("97500000-0000-4000-8000-000000000001", 10), found)
            assertEquals("0123", api.readLinkedRange(found, 0, 4).decodeToString())
            assertEquals("789", api.readLinkedRange(found, 7, 3).decodeToString())
            assertFailsWith<IllegalArgumentException> { api.readLinkedRange(found, Long.MAX_VALUE, 1) }
            assertEquals(ViewerError.InvalidResponse, assertFailsWith<ViewerException> {
                api.readLinkedRange(found.copy(size = 11), 0, 1)
            }.reason)
            api.logout()
            assertEquals(ViewerError.Expired, assertFailsWith<ViewerException> {
                api.readLinkedRange(found, 0, 1)
            }.reason)
            found
        } finally {
            api.close()
        }
        val restricted = ViewerApi(library, desktopHttpClient())
        try {
            restricted.login("friend@demo.local", "demo12345")
            assertEquals(ViewerError.Forbidden, assertFailsWith<ViewerException> {
                restricted.readLinkedRange(file, 0, 1)
            }.reason)
            restricted.logout()
        } finally {
            restricted.close()
        }
    }

    @Test
    fun opensTheCatalogAndAnEpisodeThenSignsOut() = runBlocking {
        val library = fixtureLibrary()
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(library)
                login("admin@demo.local", "demo12345")
            }
        }
        val signedIn = viewer.idle()
        assertNull(signedIn.error, "Sign-in or first Browse request failed")
        assertEquals("المشرف التجريبي", signedIn.viewerName)
        assertEquals(3, signedIn.browse.page?.total)
        withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Home) }
        val home = viewer.idle()
        assertNull(home.error)
        assertEquals(ViewerDestination.Home, home.destination)
        assertTrue(assertNotNull(home.home).featured.orEmpty().isNotEmpty())
        assertTrue(home.homeReleases.isNotEmpty())
        assertTrue(home.homeReleases.all { it.installment != null })
        val episodeCard = assertNotNull(home.home.recentEpisodes.orEmpty().firstOrNull { it.episodeId != null })
        withContext(Dispatchers.Main) { viewer.openViewingItem(episodeCard, resume = false) }
        val opened = viewer.idle()
        assertNull(opened.error)
        assertEquals(episodeCard.episodeId, opened.work?.episode?.id)
        withContext(Dispatchers.Main) {
            viewer.back()
            viewer.back()
            viewer.browseHomeReleases()
        }
        val released = viewer.idle()
        assertNull(released.error)
        assertEquals(ViewerDestination.Browse, released.destination)
        assertEquals(BrowseView.Installments, released.browse.options.view)
        assertTrue(released.browse.options.releasedOnly)
        withContext(Dispatchers.Main) {
            viewer.browse("", options = BrowseOptions(BrowseSort.Title, BrowseWatch.Watched))
        }
        val watched = viewer.idle()
        assertNull(watched.error)
        assertEquals(0, assertNotNull(watched.browse.page).total)

        withContext(Dispatchers.Main) { viewer.browse("رحلة القمر", options = BrowseOptions()) }
        val filtered = viewer.idle()
        assertNull(filtered.error)
        val result = assertNotNull(filtered.browse.page).items.single().work
        assertEquals("رحلة القمر", result.titleAr)
        val poster = assertNotNull(result.poster)
        assertTrue(withContext(Dispatchers.Main) { viewer.artwork(poster.id, 320)?.isNotEmpty() == true })

        withContext(Dispatchers.Main) {
            viewer.browse("رحلة القمر", options = BrowseOptions(view = BrowseView.Installments, group = BrowseGroup.Year))
        }
        val installmentBrowse = viewer.idle().browse
        val installmentPage = assertNotNull(installmentBrowse.page)
        val entry = installmentPage.items.single()
        val installment = assertNotNull(entry.installment)
        assertEquals(result.id, installment.workId)
        assertEquals("موسم تجريبي من ثلاث حلقات.", installment.summary)
        assertEquals("2024", entry.groupKey)
        assertEquals(1, installmentPage.groups.orEmpty().single().count)

        withContext(Dispatchers.Main) { viewer.openWork(result.id, installment.id) }
        val workState = viewer.idle()
        assertNull(workState.error)
        val work = assertNotNull(workState.work?.detail)
        assertEquals(installment.id, workState.work?.installmentId)
        val episode = work.installments.single().episodes.first()
        withContext(Dispatchers.Main) { viewer.openEpisode(episode.id) }
        assertEquals(episode.id, viewer.state.value.work?.episode?.id)
        withContext(Dispatchers.Main) { viewer.back() }
        assertEquals(work.id, viewer.state.value.work?.id)
        withContext(Dispatchers.Main) { viewer.back() }
        assertEquals(installmentBrowse, viewer.state.value.browse)
        withContext(Dispatchers.Main) { viewer.setBrowseWatched(entry) }
        val marked = viewer.idle()
        assertNull(marked.error)
        val markedEntry = assertNotNull(marked.browse.page).items.single()
        assertEquals("watched", markedEntry.watchState)
        withContext(Dispatchers.Main) { viewer.setBrowseWatched(markedEntry) }
        val unmarked = viewer.idle()
        assertNull(unmarked.error)
        assertEquals("unwatched", assertNotNull(unmarked.browse.page).items.single().watchState)
        withContext(Dispatchers.Main) { viewer.logout() }
        val signedOut = viewer.idle()
        assertNull(signedOut.error)
        assertNull(signedOut.viewerName)
        assertNull(signedOut.browse.page)
        assertNull(withContext(Dispatchers.Main) { viewer.artwork(poster.id, 320) })

        withContext(Dispatchers.Main) { viewer.login("friend@demo.local", "demo12345") }
        val restricted = viewer.idle()
        assertEquals(ViewerError.Forbidden, restricted.error)
        assertNull(restricted.browse.page)
        withContext(Dispatchers.Main) { viewer.logout() }
        assertNull(viewer.idle().viewerName)
    }

    private suspend fun ViewerViewModel.idle(): ViewerState = withTimeout(20_000) {
        state.first { !it.busy }
    }

    private fun fixtureLibrary(): SavedLibrary {
        val origin = System.getenv("NAHHASIO_COMPOSE_VIEWER_TEST_ORIGIN")
        assumeTrue(origin != null)
        require(origin != null && origin.startsWith("http://127.0.0.1:") && serverOrigin(origin) == origin)
        return SavedLibrary(origin, "مكتبة الاختبار", "97900000-0000-4000-8000-000000000001")
    }
}
