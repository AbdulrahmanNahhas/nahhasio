package io.nahhasio.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.nahhasio.client.api.model.ProfileUpdate
import io.nahhasio.client.api.model.CommentMutation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import java.nio.file.Files
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopViewerServerTest {
    private val useSecondOrigin = nextFixture.getAndIncrement() % 2 == 1

    private companion object {
        val nextFixture = java.util.concurrent.atomic.AtomicInteger()
    }

    @Test
    fun renewsRememberedSessionAndRetainsScopedOfflineChangesAcrossRestart() = runBlocking {
        val library = fixtureLibrary()
        val root = Files.createTempDirectory("compose-viewer-offline-")
        val offline = DesktopOfflineLibrary(root)
        val workId = "97100000-0000-4000-8000-000000000001"
        var credentials: RememberedSession? = null
        val keyring = object : RememberedSessions {
            override suspend fun list(library: SavedLibrary) = listOfNotNull(credentials)
            override suspend fun write(library: SavedLibrary, credential: RememberedSession) { credentials = credential }
            override suspend fun remove(library: SavedLibrary, accountId: String) {
                if (credentials?.accountId == accountId) credentials = null
            }
        }
        val online = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient, keyring, { UUID.randomUUID().toString() }, offline).apply {
                openLibrary(library)
                login("offline@demo.local", "demo12345", remember = true)
            }
        }
        try {
            assertNull(online.idle().error)
            val credential = assertNotNull(credentials)
            withContext(Dispatchers.Main) { online.openWork(workId) }
            assertNull(online.idle().error)
            withContext(Dispatchers.Main) { online.saveWorkToDevice(workId) }
            assertNull(online.idle().error)
            val disconnected = withContext(Dispatchers.Main) {
                ViewerViewModel({ _, _ -> HttpClient(MockEngine { throw java.io.IOException("fixture disconnected") }) },
                    keyring, { UUID.randomUUID().toString() }, offline).apply {
                    openLibrary(library)
                    resumeRemembered(credential.accountId)
                }
            }
            assertTrue(disconnected.idle().offlineOnly)
            withContext(Dispatchers.Main) { disconnected.openDeviceSaved(workId) }
            val unit = assertNotNull(disconnected.idle().savedDetail).viewing.units.first { it.isReleased }
            withContext(Dispatchers.Main) { disconnected.queueOfflineWatch(unit, !unit.isPlayed) }
            assertEquals(!unit.isPlayed, disconnected.idle().savedDetail?.pending?.single()?.watched)
            withContext(Dispatchers.Main) { disconnected.leaveOffline() }
            val restarted = withContext(Dispatchers.Main) {
                ViewerViewModel(::openDesktopHttpClient, keyring, { UUID.randomUUID().toString() }, offline).apply {
                    assertTrue(openRememberedLibrary(library))
                }
            }
            assertNull(restarted.idle().error)
            withContext(Dispatchers.Main) { restarted.tryAutomaticSignIn() }
            assertNull(restarted.idle().error)
            assertEquals(credential.accountId, restarted.state.value.viewerAccountId)
            assertTrue(assertNotNull(credentials).renewalToken != credential.renewalToken)
            withContext(Dispatchers.Main) { restarted.navigate(ViewerDestination.DeviceSaved) }
            assertEquals(workId, restarted.idle().deviceSaved?.single()?.id)
            withContext(Dispatchers.Main) { restarted.openDeviceSaved(workId) }
            val synced = restarted.idle()
            assertNull(synced.error)
            val saved = assertNotNull(synced.savedDetail)
            assertTrue(saved.pending.isEmpty())
            val target = assertNotNull(LinkedTarget.from(saved.work, unit.installmentId, unit.episodeId))
            val syncedUnit = assertNotNull(saved.viewing.unit(target))
            assertEquals(!unit.isPlayed, syncedUnit.isPlayed)
            assertTrue(syncedUnit.playedManually)

            withContext(Dispatchers.Main) { restarted.queueOfflineWatch(syncedUnit, unit.isPlayed) }
            val onlineChange = restarted.idle()
            assertNull(onlineChange.error)
            assertTrue(assertNotNull(onlineChange.savedDetail).pending.isEmpty())
            assertEquals(0, onlineChange.deviceSaved?.single()?.pendingCount)
            val onlineUnit = assertNotNull(onlineChange.savedDetail.viewing.unit(target))
            assertEquals(unit.isPlayed, onlineUnit.isPlayed)
            val peer = ViewerApi(library, desktopHttpClient())
            try {
                peer.login("offline@demo.local", "demo12345")
                val remote = peer.savePlaybackProgress(target, onlineUnit, PlaybackProgress.from(6.0, 60.0))
                val remoteUnit = assertNotNull(remote.unit(target))
                assertEquals(6, remoteUnit.positionSeconds)
                withContext(Dispatchers.Main) { restarted.queueOfflineWatch(onlineUnit, !unit.isPlayed) }
                val conflicted = restarted.idle()
                assertEquals(ViewerError.ProgressConflict, conflicted.error)
                assertEquals(!unit.isPlayed, conflicted.savedDetail?.pending?.single()?.watched)
                assertEquals(remoteUnit, peer.workViewerState(workId).unit(target))
            } finally {
                peer.logout()
                peer.close()
            }

            withContext(Dispatchers.Main) { restarted.discardOfflineWatch() }
            assertTrue(assertNotNull(restarted.idle().savedDetail).pending.isEmpty())
            withContext(Dispatchers.Main) { restarted.logout() }
            assertNull(restarted.idle().error)
            assertNull(credentials)
        } finally {
            withContext(Dispatchers.Main) { online.logout() }
            online.idle()
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun catalogEditorFiltersBeforePaginationAndSavesDataWithArtwork() = runBlocking {
        val library = fixtureLibrary()
        val api = ViewerApi(library, desktopHttpClient())
        val member = ViewerApi(library, desktopHttpClient())
        val hiddenId = "97100000-0000-4000-8000-000000000004"
        try {
            api.login("admin@demo.local", "demo12345")
            member.login("offline@demo.local", "demo12345")
            val all = BrowseOptions(sort = BrowseSort.Title, filters = BrowseFilters(privacy = BrowsePrivacy.All))
            val privateWorks = all.copy(filters = BrowseFilters(privacy = BrowsePrivacy.Private))
            fun BrowseOptions.withRelease(status: String) =
                copy(filters = filters.copy(facets = listOf(BrowseFacet("releaseStatuses", include = listOf(status)))))
            val hidden = api.browse("Hidden Film", 1, privateWorks, pageSize = 1, editorIssue = "external-ids",
                editorWorkflow = "published")
            assertEquals(1, hidden.total)
            assertEquals(hiddenId, hidden.items.single().work.id)
            assertEquals("completed", api.browse("Hidden Film", 1, privateWorks.withRelease("completed"))
                .items.single().status)
            assertEquals("ongoing", api.browse("Forest Letters", 1, all.withRelease("ongoing"))
                .items.single().status)
            assertTrue(api.browse("Hidden Film", 1, privateWorks.copy(library = BrowseLibrary.Anime),
                editorIssue = "external-ids").items.isEmpty())
            assertTrue(api.browse("Hidden Film", 1, all.copy(filters = BrowseFilters(privacy = BrowsePrivacy.Public)),
                editorIssue = "external-ids").items.isEmpty())
            val missingLogos = api.browse("", 1, all, pageSize = 1, editorIssue = "logo")
            assertTrue(missingLogos.total > 1)
            assertTrue(api.browse("", 2, all, pageSize = 1, editorIssue = "logo")
                .items.single().work.id != missingLogos.items.single().work.id)
            assertEquals(ViewerError.Forbidden, assertFailsWith<ViewerException> {
                member.browse("", 1, all, editorIssue = "external-ids")
            }.reason)

            val fixtureWork = api.work("97100000-0000-4000-8000-000000000001")
            val season = fixtureWork.installments.single { it.id == "97200000-0000-4000-8000-000000000001" }
            val first = season.episodes.first { it.position == 1 }
            val second = season.episodes.first { it.position == 2 }
            val inventory = api.serverMediaInventory(1, 10, fixtureWork.id, season.id, first.id)
            assertEquals(1, inventory.total)
            val linked = inventory.items.single()
            assertEquals("range.mp4", linked.relativePath)
            assertEquals(ViewerError.Forbidden, assertFailsWith<ViewerException> {
                member.serverMediaInventory(1, 10, fixtureWork.id, season.id, first.id)
            }.reason)
            assertEquals(ViewerError.MediaFileConflict, assertFailsWith<ViewerException> {
                api.reassignServerFile(linked.copy(revision = "stale"), season.id, second.id)
            }.reason)
            val job = api.reassignServerFile(linked, season.id, second.id)
            assertEquals("queued", api.findServerMediaJob(job)?.status?.value)
            assertEquals(linked.id, api.serverMediaInventory(1, 10, fixtureWork.id, season.id, first.id).items.single().id)

            val editor = ArtworkStudioService(api::artworkEditor, api::work)
            val newDocument = buildJsonObject {
                put("canonicalTitle", "Compose reviewed import fixture")
                put("titleAr", "عمل جديد تجريبي")
                put("isPrivate", true)
                put("workflowStatus", "draft")
                putJsonArray("installments") {
                    addJsonObject {
                        put("kind", "season")
                        put("title", "موسم تجريبي")
                        putJsonArray("episodes") { addJsonObject { put("number", 1) } }
                    }
                }
            }
            val create = buildJsonObject { put("json", newDocument.toString()) }
            assertEquals(ViewerError.Forbidden, assertFailsWith<ViewerException> {
                member.artworkEditor(StudioOperation.Create, create)
            }.reason)
            val createReview = api.artworkEditor(StudioOperation.Create, create) as JsonObject
            val signed = buildJsonObject { put("ticket", assertNotNull(createReview.string("ticket"))) }
            val created = api.artworkEditor(StudioOperation.Save, signed) as JsonObject
            val newId = assertNotNull(created.string("createdId"))
            assertEquals(newId, (api.artworkEditor(StudioOperation.Save, signed) as JsonObject).string("createdId"))
            assertEquals(ViewerError.DuplicateWork, assertFailsWith<ViewerException> {
                api.artworkEditor(StudioOperation.Create, create)
            }.reason)
            val newWork = editor.read(newId)
            val newPart = assertNotNull(newWork.parts.single().string("id"))
            val newEpisode = assertNotNull(newWork.parts.single().children("episodes").single().string("id"))
            val newTitle = "Compose reviewed import fixture"
            assertEquals(newId, api.browse(newTitle, 1, privateWorks.withRelease("unknown")).items.single().work.id)
            val credit = editor.read(fixtureWork.id).document.children("credits").first()
            val changes = mapOf(
                WorkField("status", newPart) to JsonPrimitive("announced"),
                WorkField("dubLanguages") to JsonArray(listOf(JsonPrimitive("ar"))),
                WorkField("audience") to JsonPrimitive("teen"),
                WorkField("credits") to JsonArray(listOf(credit)),
                WorkField("relations") to JsonArray(listOf(buildJsonObject {
                    put("target", fixtureWork.canonicalTitle); put("kind", "related"); put("notes", "")
                })),
                WorkField("trailers") to JsonArray(listOf(buildJsonObject {
                    put("youtubeVideoId", "CCCCCCC0012"); put("title", "مقطع تجريبي"); put("language", JsonNull)
                    put("position", 0); put("isPrimary", true)
                })),
                WorkField("score.story", newPart) to JsonPrimitive(7.5),
                WorkField("releaseDate", newPart, newEpisode) to JsonPrimitive("2026-05-04"),
            )
            val editedWork = editor.apply(newWork, emptyMap(), changes)
            val announced = api.browse(newTitle, 1, privateWorks.withRelease("announced"), editorIssue = "logo")
            assertEquals("announced", announced.items.single { it.work.id == newId }.status)
            changes.filterKeys { it.name != "trailers" }.forEach { (field, value) ->
                assertEquals(value, field.value(editedWork), field.path)
            }
            assertEquals("CCCCCCC0012", editedWork.document.children("trailers").single().string("youtubeVideoId"))
            val structureReview = editor.reviewWork(editedWork, buildJsonObject {
                putJsonArray("installments") { addJsonObject {
                    put("id", newPart)
                    putJsonArray("episodes") {
                        addJsonObject { put("id", newEpisode) }
                        addJsonObject { put("number", 2) }
                    }
                } }
            })
            editor.saveReviewedWork(assertNotNull(structureReview.string("ticket")))
            assertEquals(listOf(1.0, 2.0), api.work(newId).installments.single().episodes.map { it.number.toDouble() })
            val sourceEntries = listOf(YouTubeImportEntry("first", "الحلقة ١", true),
                YouTubeImportEntry("duplicate-first", "Episode 1", true), YouTubeImportEntry("second", "Episode 2", true))
            assertEquals(mapOf("second" to second.id), suggestYouTubeEpisodeLinks(sourceEntries, season.episodes))

            val snapshot = editor.read(hiddenId)
            val logo = StudioSlot(StudioRole.Logo)
            val summary = WorkField("summary")
            val policy = WorkField("playbackPolicy")
            val originalPolicy = policy.value(snapshot)
            val filesOnly = kotlinx.serialization.json.JsonPrimitive("files-only")
            val originalSummary = summary.value(snapshot)
            val originalLogo = snapshot.path(logo)
            val caption = kotlinx.serialization.json.JsonPrimitive("ملخص تحريري تجريبي")
            val banner = assertNotNull(editor.read("97100000-0000-4000-8000-000000000001").path(StudioSlot(StudioRole.Banner)))
            val saved = editor.apply(snapshot, mapOf(logo to banner), mapOf(summary to caption, policy to filesOnly))
            try {
                assertEquals(caption, summary.value(saved))
                assertEquals(filesOnly, policy.value(saved))
                assertEquals("files-only", api.work(hiddenId).playbackPolicy?.value)
                assertEquals(banner, saved.path(logo))
                assertTrue(api.browse("Hidden Film", 1, privateWorks, editorIssue = "logo").items.isEmpty())
            } finally {
                editor.apply(saved, mapOf(logo to originalLogo), mapOf(summary to originalSummary, policy to originalPolicy))
            }
        } finally {
            api.logout()
            member.logout()
            api.close()
            member.close()
        }
    }
    @Test
    fun filtersClipsAndRoundTripsWorkDiscussion() = runBlocking {
        val api = ViewerApi(fixtureLibrary(), desktopHttpClient())
        val workId = "97100000-0000-4000-8000-000000000001"
        try {
            api.login("admin@demo.local", "demo12345")
            assertEquals(listOf("AAAAAAA0001"), api.clips(ClipsState(ClipCategory.Music, "رحلة اختبار")).items.map { it.trailer.youtubeVideoId })
            assertEquals(listOf("AAAAAAA0002"), api.clips(ClipsState(ClipCategory.Trailers, "رحلة اختبار")).items.map { it.trailer.youtubeVideoId })
            val marker = "نقاش تجريبي ${UUID.randomUUID()}"
            api.changeDiscussion(workId, CommentMutation(action = CommentMutation.Action.create, body = marker, containsSpoilers = true))
            val item = api.discussion(workId, 1).items.single { it.body == marker }
            assertTrue(item.containsSpoilers)
            api.changeDiscussion(workId, CommentMutation(action = CommentMutation.Action.update, commentId = item.id, body = "$marker!"))
            assertEquals("$marker!", api.discussion(workId, 1).items.single { it.id == item.id }.body)
            api.changeDiscussion(workId, CommentMutation(action = CommentMutation.Action.delete, commentId = item.id))
            assertTrue(api.discussion(workId, 1).items.none { it.id == item.id })
        } finally {
            api.logout()
            api.close()
        }
    }

    @Test
    fun storesVerifiedDeviceFilesAndIsolatesAccountData() = runBlocking {
        val library = fixtureLibrary()
        val root = Files.createTempDirectory("compose-viewer-device-")
        val store = DesktopDeviceDownloads(root)
        val api = ViewerApi(library, desktopHttpClient())
        try {
            val identity = api.login("admin@demo.local", "demo12345")
            val scope = ViewerAccountScope(checkNotNull(library.serverId), checkNotNull(identity.accountId))
            val other = scope.copy(accountId = UUID.randomUUID().toString())
            val work = api.work("97100000-0000-4000-8000-000000000001")
            val part = work.installments.single()
            val episode = part.episodes[1]
            val target = assertNotNull(LinkedTarget.from(work, part.id, episode.id))
            val file = api.linkedFiles(target).single()
            val record = DeviceDownload(file.id, work.id, part.id, episode.id, "Fixture", file.size,
                assertNotNull(file.sha256), offlineTime() + 60)
            assertFailsWith<ViewerException> {
                store.install(scope, record) { _, receive ->
                    receive(api.readLinkedRange(file, 0, 64))
                    throw ViewerException(ViewerError.Connection)
                }
            }
            assertTrue(store.list(scope).isEmpty())
            store.install(scope, record) { offset, receive ->
                assertEquals(64L, offset)
                api.transferLinkedFile(file, offset, receive)
            }
            assertEquals(listOf(record), store.list(scope))
            assertTrue(store.list(other).isEmpty())
            val initial = api.readLinkedRange(file, 0, 64)
            api.logout()
            assertTrue(store.open(scope, record).read(0, 64).contentEquals(initial))
            store.remove(scope, record)
            assertTrue(store.list(scope).isEmpty())
        } finally {
            api.close()
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun opensTheAwardArchiveByYearAndReturnsFromTheAwardedWork() = runBlocking {
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(fixtureLibrary())
                login("admin@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Awards) }
            val program = assertNotNull(viewer.idle().awards.result).programs.single { it.slug == "fixture-awards" }
            assertEquals(2025, program.propertyEntries.single().year)
            val route = assertNotNull(ViewerRoute.Detail.of(ViewerDetail.Award, program.slug, program.name))
            withContext(Dispatchers.Main) { viewer.navigate(route) }
            val archive = assertNotNull(viewer.idle().awardArchive)
            assertEquals(listOf("2025", "2024"), archive.columns.map { it.year })
            assertEquals(listOf("winner", "nominee"), archive.columns.map { it.entries.single().result.value })
            val winner = archive.columns.first().entries.single()
            assertEquals(winner.workId, winner.work?.id)
            withContext(Dispatchers.Main) { viewer.changeAwardYear("2024") }
            val entry = assertNotNull(viewer.idle().awardArchive?.program).propertyEntries.single()
            assertEquals("nominee", entry.result.value)
            withContext(Dispatchers.Main) { viewer.openWork(entry.workId, entry.installmentId) }
            assertEquals(entry.workId, viewer.idle().work?.detail?.id)
            withContext(Dispatchers.Main) { viewer.back() }
            assertEquals("2024", viewer.idle().awardArchive?.year)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
        }
    }

    @Test
    fun profileAndSettingsUseTheSignedInAccountAndServerRevisions() = runBlocking {
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(fixtureLibrary())
                login("resume@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Settings) }
            val original = assertNotNull(viewer.idle().ownProfile)
            assertEquals("resume@demo.local", original.email)
            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Profile) }
            val profile = viewer.idle()
            assertEquals(original.accountId, profile.publicProfile?.id)
            assertNull(profile.error)
            assertNotNull(profile.profileActivity?.overview?.viewing)
            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.DeviceDownloads) }
            val downloads = viewer.idle()
            assertNull(downloads.error)
            assertEquals(ViewerDestination.Downloads, downloads.destination)
            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Profile) }
            viewer.idle()
            val avatar = ProfileUpdate.AvatarKey.entries.single { it.value == original.avatarKey }
            withContext(Dispatchers.Main) { viewer.saveOwnProfile(original.name, "نبذة تجريبية", avatar, original.updatedAt) }
            val updated = assertNotNull(viewer.idle().ownProfile)
            assertEquals("نبذة تجريبية", viewer.state.value.publicProfile?.bio)
            assertTrue(original.updatedAt != updated.updatedAt)
            withContext(Dispatchers.Main) { viewer.saveOwnProfile(original.name, original.bio, avatar, updated.updatedAt) }
            assertEquals(original.bio, viewer.idle().ownProfile?.bio)
            withContext(Dispatchers.Main) {
                viewer.navigate(ViewerDestination.Settings)
                viewer.changePassword("wrong-fixture-password", "fixture-new-password")
            }
            assertEquals(ViewerError.PasswordRejected, viewer.idle().error)
            assertEquals(original.accountId, viewer.state.value.viewerAccountId)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            assertNull(viewer.idle().ownProfile)
        }
    }

    @Test
    fun updatesFavoritesThroughTheWorkAndRefreshesThePersonalLibrary() = runBlocking {
        val workId = "97100000-0000-4000-8000-000000000001"
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(fixtureLibrary())
                login("admin@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Collections) }
            val before = assertNotNull(viewer.idle().personalResults[PersonalSection.Favorites])
            withContext(Dispatchers.Main) { viewer.openWork(workId) }
            viewer.idle()
            withContext(Dispatchers.Main) { viewer.loadWorkViewing(workId) }
            val initial = assertNotNull(viewer.state.value.work?.viewing).isFavorite
            withContext(Dispatchers.Main) { viewer.toggleWorkFavorite() }
            assertEquals(!initial, viewer.idle().work?.viewing?.isFavorite)
            withContext(Dispatchers.Main) { viewer.back() }
            val after = assertNotNull(viewer.idle().personalResults[PersonalSection.Favorites])
            assertEquals(!initial, after.items.any { it.workId == workId })
            assertEquals(before.total + if (initial) -1 else 1, after.total)

            withContext(Dispatchers.Main) {
                viewer.openWork(workId)
            }
            viewer.idle()
            withContext(Dispatchers.Main) {
                viewer.loadWorkViewing(workId)
                viewer.toggleWorkFavorite()
            }
            assertEquals(initial, viewer.idle().work?.viewing?.isFavorite)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            assertTrue(viewer.idle().personalResults.isEmpty())
        }
    }

    @Test
    fun globalSearchResolvesPartialTitlesAndAliasesAndRestoresResultsAfterBack() = runBlocking {
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(fixtureLibrary())
                login("admin@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            withContext(Dispatchers.Main) {
                viewer.navigate(ViewerDestination.Search)
                viewer.changeSearch(SearchSelection("Moon"))
            }
            val works = viewer.idle().search
            val moon = assertNotNull(works.works).items.single()
            assertEquals("Moon Journey", moon.work.canonicalTitle)
            withContext(Dispatchers.Main) { viewer.openWork(moon.work.id) }
            assertEquals(moon.work.id, viewer.idle().work?.detail?.id)
            withContext(Dispatchers.Main) { viewer.back() }
            assertEquals(works, viewer.idle().search)

            withContext(Dispatchers.Main) { viewer.changeSearch(SearchSelection("اِسفار الى القمر 2", SearchScope.Works)) }
            val aliases = assertNotNull(viewer.idle().search.works).items
            assertEquals(listOf("Moon Journey", "Forest Letters"), aliases.take(2).map { it.work.canonicalTitle })
            assertEquals("أَسفارٌ إلى القمر ٢", aliases.first().matchedAlias)
            withContext(Dispatchers.Main) { viewer.changeSearch(SearchSelection("رِحلَة القَمَر", SearchScope.Works)) }
            assertEquals(moon.work.id, viewer.idle().search.works?.items?.firstOrNull()?.work?.id)

            withContext(Dispatchers.Main) { viewer.changeSearch(SearchSelection("sal reem", SearchScope.People)) }
            val people = viewer.idle().search
            val person = people.links.getValue(SearchScope.People).single()
            assertEquals("ريم سليم", person.label)
            withContext(Dispatchers.Main) { viewer.navigate(person.route) }
            assertEquals(moon.work.id, viewer.idle().entityWorks?.results?.items?.single()?.work?.id)
            withContext(Dispatchers.Main) { viewer.back() }
            assertEquals(people, viewer.idle().search)

            withContext(Dispatchers.Main) { viewer.changeSearch(SearchSelection("المدار", SearchScope.Planets)) }
            assertEquals("عالم المدار", viewer.idle().search.links.getValue(SearchScope.Planets).single().label)
            withContext(Dispatchers.Main) { viewer.changeSearch(SearchSelection("المخفي", SearchScope.Movies)) }
            assertEquals(0, viewer.idle().search.works?.total)
            withContext(Dispatchers.Main) { viewer.changeSearch(SearchSelection("المخفي", SearchScope.Movies, includeHidden = true)) }
            assertEquals("Hidden Film", viewer.idle().search.works?.items?.single()?.work?.canonicalTitle)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            assertEquals(SearchState(), viewer.idle().search)
        }
    }

    @Test
    fun switchesCalendarViewsAndRestoresTheSelectedDayAfterOpeningAnEpisode() = runBlocking {
        val library = fixtureLibrary()
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(library)
                login("admin@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Calendar) }
            val initial = viewer.idle()
            val today = assertNotNull(initial.calendar.asOf)
            assertEquals(CalendarView.Seasons, initial.calendar.selection.view)
            assertEquals(today.year, initial.calendar.selection.year)
            assertNotNull(initial.calendar.feed)
            val month = CalendarSelection(view = CalendarView.Month, year = 2024, month = 1, day = 2)
            withContext(Dispatchers.Main) { viewer.changeCalendar(month) }
            val selected = viewer.idle()
            assertNull(selected.error)
            assertEquals(listOf(6, 3, 3), assertNotNull(selected.calendar.overview).days.map { it.count })
            val episode = assertNotNull(selected.calendar.feed).items.first { it.workTitle == "Moon Journey" }
            assertTrue(episode.isEpisode)
            assertNotNull(episode.viewing)
            withContext(Dispatchers.Main) { viewer.openCalendarEntry(episode) }
            assertEquals(episode.id, viewer.idle().work?.episode?.id)
            withContext(Dispatchers.Main) { viewer.back() }
            assertEquals(month, viewer.idle().calendar.selection)
            assertEquals(episode.id, viewer.state.value.calendar.feed?.items?.first { it.id == episode.id }?.id)
            withContext(Dispatchers.Main) {
                viewer.changeCalendar(month.copy(view = CalendarView.Agenda, year = 2023, day = null, kind = CalendarKind.Episodes))
            }
            val agenda = assertNotNull(viewer.idle().calendar.feed)
            assertEquals(32, agenda.total)
            assertEquals(24, agenda.items.size)
            assertTrue(agenda.items.all { it.viewing?.episodeId == it.id })
            withContext(Dispatchers.Main) { viewer.moreCalendar() }
            assertEquals(32, viewer.idle().calendar.feed?.items?.size)
            withContext(Dispatchers.Main) { viewer.openUpcomingCalendar() }
            val upcoming = viewer.idle()
            assertNull(upcoming.error)
            assertEquals(CalendarView.Upcoming, upcoming.calendar.selection.view)
            val release = assertNotNull(upcoming.calendar.feed).items.single()
            assertNotNull(release.releaseDate)
            assertNotNull(release.work)
            assertNotNull(release.installment)
            assertNull(assertNotNull(upcoming.calendar.undated).items.single().releaseDate)
            withContext(Dispatchers.Main) { viewer.openCalendarEntry(release) }
            assertEquals(release.installmentId, viewer.idle().work?.installmentId)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
        }
    }

    @Test
    fun opensPlanetsAndReadsOnlyTheirCreditedWorks() = runBlocking {
        val library = fixtureLibrary()
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(library)
                login("admin@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            // Work cards can enter a planet before its directory has been visited.
            withContext(Dispatchers.Main) { viewer.openWork("97100000-0000-4000-8000-000000000001") }
            val work = assertNotNull(viewer.idle().work?.detail)
            val reference = work.planets.single { it.slug == "fixture-orbit" }
            val route = assertNotNull(ViewerRoute.Detail.of(ViewerDetail.Planet, reference.id, reference.nameAr))
            withContext(Dispatchers.Main) { viewer.navigate(route) }
            val detail = viewer.idle()
            assertNull(detail.error)
            val planet = assertNotNull(detail.planets).matchingPlanets("Orbit المدار").single()
            assertEquals(1, planet.count)
            assertEquals(work.id, detail.entityWorks?.results?.items?.single()?.work?.id)
            assertNotNull(planet.artworkId)
            assertEquals(planet.artworkId, reference.artworkId)
            withContext(Dispatchers.Main) { viewer.updateEntityWorks(BrowseSort.Title, includeHidden = true) }
            assertEquals(2, viewer.idle().entityWorks?.results?.total)
            withContext(Dispatchers.Main) { viewer.back() }
            assertEquals(work.id, viewer.idle().work?.detail?.id)
            withContext(Dispatchers.Main) {
                viewer.navigate(ViewerDestination.Planets)
                viewer.searchPlanets("Silent")
            }
            val index = viewer.idle()
            val empty = index.planets.orEmpty().matchingPlanets(index.planetQuery).single()
            assertEquals(0, empty.count)
            assertNull(empty.artworkId)
            withContext(Dispatchers.Main) {
                viewer.navigate(assertNotNull(ViewerRoute.Detail.of(ViewerDetail.Planet, empty.id, empty.nameAr)))
            }
            assertEquals(0, viewer.idle().entityWorks?.results?.total)
            withContext(Dispatchers.Main) { viewer.back() }
            assertEquals("Silent", viewer.idle().planetQuery)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
        }
    }

    @Test
    fun opensDiscoveryDirectoriesAndPreservesFiltersOnBack() = runBlocking {
        val library = fixtureLibrary()
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(library)
                login("admin@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            for (directory in EntityDirectory.entries) {
                withContext(Dispatchers.Main) { viewer.navigate(directory.destination) }
                val index = viewer.idle()
                assertNull(index.error)
                val options = index.directory(directory).copy(query = if (directory == EntityDirectory.People) "salim reem" else "مدار")
                val entity = index.entities(directory, false).matchingEntities(options).single()
                assertTrue(entity.hasDirectoryArtwork())
                val artwork = assertNotNull(entity.artworkId)
                assertNotNull(withContext(Dispatchers.Main) { viewer.artwork(artwork, entityArtworkWidth) })
                val destination = assertNotNull(ViewerRoute.Detail.of(directory.detail, entity.value, entity.label))
                withContext(Dispatchers.Main) {
                    viewer.updateDirectory(directory, options)
                    viewer.navigate(destination)
                }
                val detail = viewer.idle()
                assertNull(detail.error)
                val entry = assertNotNull(detail.entityWorks?.results).items.single()
                assertTrue(entry.contributionRoles.orEmpty().any { it.entityId == entity.value })
                withContext(Dispatchers.Main) { viewer.openWork(entry.work.id) }
                assertEquals(entry.work.id, viewer.idle().work?.detail?.id)
                withContext(Dispatchers.Main) { viewer.back() }
                assertEquals(destination, viewer.idle().route)
                withContext(Dispatchers.Main) { viewer.back() }
                assertEquals(options, viewer.idle().directory(directory))
            }

            val studios = EntityDirectory.Studios
            withContext(Dispatchers.Main) {
                viewer.navigate(studios.destination)
                viewer.updateDirectory(studios, studios.options().copy(includeHidden = true))
            }
            val hiddenStudio = viewer.idle().entities(studios, true).single { it.value.endsWith("0004") }
            assertTrue(viewer.state.value.entities(studios, false).none { it.value == hiddenStudio.value })
            withContext(Dispatchers.Main) {
                viewer.navigate(assertNotNull(ViewerRoute.Detail.of(studios.detail, hiddenStudio.value, hiddenStudio.label)))
            }
            assertEquals(1, viewer.idle().entityWorks?.results?.total)
            withContext(Dispatchers.Main) { viewer.updateEntityWorks(BrowseSort.Latest, includeHidden = false) }
            assertEquals(0, viewer.idle().entityWorks?.results?.total)

            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Episodes) }
            val first = assertNotNull(viewer.idle().episodes.results)
            assertEquals(36, first.items.size)
            assertEquals(2, first.nextPage)
            withContext(Dispatchers.Main) { viewer.loadMoreEpisodes() }
            val all = assertNotNull(viewer.idle().episodes.results)
            assertEquals(41, all.items.map { it.unitId }.distinct().size)
            assertNull(all.nextPage)
            withContext(Dispatchers.Main) {
                viewer.updateEpisodes(EpisodeQuery(text = "يوميات الكهرمان"))
                viewer.updateEpisodes(EpisodeQuery(text = "رحلة القمر"))
            }
            val selected = viewer.idle().episodes
            assertEquals(3, assertNotNull(selected.results).total)
            val item = selected.results.items.first()
            withContext(Dispatchers.Main) { viewer.openViewingItem(item, resume = false) }
            assertEquals(item.episodeId, viewer.idle().work?.episode?.id)
            withContext(Dispatchers.Main) { viewer.back() }
            val returned = viewer.idle()
            assertNull(returned.work)
            assertEquals(selected, returned.episodes)
            withContext(Dispatchers.Main) { viewer.setEpisodeDirectoryWatched(item) }
            val changed = assertNotNull(viewer.idle().episodes.results).items.single { it.unitId == item.unitId }
            assertEquals(!item.isPlayed, changed.isPlayed)
            withContext(Dispatchers.Main) { viewer.setEpisodeDirectoryWatched(changed) }
            assertNull(viewer.idle().error)
            withContext(Dispatchers.Main) { viewer.updateEpisodes(EpisodeQuery(kind = EpisodeKind.Movies)) }
            val film = assertNotNull(viewer.idle().episodes.results).items.single()
            assertNull(film.episodeId)
            withContext(Dispatchers.Main) { viewer.openViewingItem(film, resume = false) }
            assertEquals(film.installmentId, viewer.idle().work?.installmentId)
            withContext(Dispatchers.Main) {
                viewer.back()
                viewer.updateEpisodes(EpisodeQuery(kind = EpisodeKind.Movies, visibility = EpisodeVisibility.Private))
            }
            assertEquals("الفيلم المخفي", viewer.idle().episodes.results?.items?.single()?.installmentTitle)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
        }
    }

    @Test
    fun serverDeniesHiddenDiscoveryToNonAdmins() = runBlocking {
        val api = ViewerApi(fixtureLibrary(), desktopHttpClient())
        try {
            assertTrue(!api.login("friend@demo.local", "demo12345").isAdmin)
            assertEquals(ViewerError.Forbidden, assertFailsWith<ViewerException> {
                api.episodes(EpisodeQuery(visibility = EpisodeVisibility.All), 1)
            }.reason)
            assertEquals(ViewerError.Forbidden, assertFailsWith<ViewerException> {
                api.facets(BrowseOptions(), includeHidden = true)
            }.reason)
            api.logout()
        } finally {
            api.close()
        }
    }

    @Test
    fun distinguishesDisabledTorrentPlaybackFromDiscoveryAndSupportsOlderServers() = runBlocking {
        val library = fixtureLibrary()
        val fixture = ViewerApi(library, desktopHttpClient())
        val target = try {
            fixture.login("admin@demo.local", "demo12345")
            val work = fixture.work("97100000-0000-4000-8000-000000000001")
            val part = work.installments.single()
            assertNotNull(LinkedTarget.from(work, part.id, part.episodes[1].id))
        } finally {
            try {
                fixture.logout()
            } finally {
                fixture.close()
            }
        }
        for (capability in listOf(false, null)) {
            var starts = 0
            val api = ViewerApi(library, HttpClient(MockEngine { request ->
                when (request.url.encodedPath) {
                    "/api/v1/server/info" -> {
                        assertEquals("include=torrent-playback", request.headers["Prefer"])
                        val capabilities = if (capability == false) ""","capabilities":{"torrentPlayback":false}""" else ""
                        respond("""{"product":"nahhasio","name":"Fixture","version":"0.2.0","apiVersion":1,
                            "serverId":"${library.serverId}"$capabilities}""")
                    }
                    "/api/v1/auth/login" -> respond("""{"token":"fixture-token","expiresAt":"2026-12-06T00:00:00Z",
                        "user":{"id":"fixture","name":"Fixture","email":"fixture@example.test","role":"admin",
                        "accountId":"${library.serverId}","kind":"admin","avatarKey":"","bio":"","isAdmin":true,
                        "updatedAt":"2026-12-06T00:00:00Z"}}""")
                    "/api/v1/works/${target.workId}/torrent-sources" -> {
                        val body = if (capability == null) "" else """{"code":"target_not_found"}"""
                        respond(body, HttpStatusCode.NotFound)
                    }
                    "/api/v1/works/${target.workId}/torrent-playback" -> {
                        starts++
                        respond("""{"code":"source_unavailable"}""", HttpStatusCode.ServiceUnavailable)
                    }
                    else -> error("Unexpected request: ${request.url.encodedPath}")
                }
            }))
            try {
                api.login("fixture@example.test", "fixture-password")
                val discovery = assertFailsWith<ViewerException> { api.torrentSources(target) }
                assertEquals(if (capability == null) ViewerError.TorrentServerUnsupported else ViewerError.NotFound,
                    discovery.reason)
                val failure = assertFailsWith<ViewerException> { api.startTorrent(target, "a".repeat(48)) }
                assertEquals(if (capability == false) ViewerError.TorrentPlaybackDisabled else ViewerError.TransferUnavailable,
                    failure.reason)
                assertEquals(if (capability == false) 0 else 1, starts)
            } finally {
                api.close()
            }
        }
    }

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
                viewer.selectWorkPlaybackSources(part.id, episode.id)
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
                assertEquals("mov_text", subtitle.codec)
                assertTrue(subtitle.active)
                assertTrue(NativeProof.videoInfo(native)?.contains("480 x 270") == true)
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
            withContext(Dispatchers.Main) { viewer.retryPlayerSource() }
            val retried = withTimeout(24_000) { viewer.state.first { !it.busy } }
            assertNull(retried.error)
            val sameSource = assertNotNull(retried.playback)
            assertEquals(choice.id, retried.torrent?.selectedId)
            assertTrue(retried.playbackStart >= 11.0)
            sameSource.keepAlive()
            withContext(Dispatchers.Main) { viewer.selectPlayerSource(alternate.id) }
            val reopened = withTimeout(24_000) { viewer.state.first { !it.busy } }
            assertNull(reopened.error)
            assertNotNull(reopened.playback)
            assertTrue(reopened.playbackStart >= 11.0)
            assertEquals(alternate.id, reopened.torrent?.selectedId)
            assertTrue(assertFailsWith<ViewerException> { sameSource.keepAlive() }.reason in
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
    fun downloadsVerifiedTorrentRangesFromTheSourcePickerAndReopensTheLocalCopy() = runBlocking {
        val root = Files.createTempDirectory("compose-torrent-download-")
        val store = DesktopDeviceDownloads(root)
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient, rememberedSessions = null, installationId = null, deviceDownloadStore = store).apply {
                openLibrary(fixtureLibrary())
                login("admin@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            withContext(Dispatchers.Main) { viewer.openWork("97100000-0000-4000-8000-000000000001") }
            val work = assertNotNull(viewer.idle().work?.detail)
            val part = work.installments.single()
            val target = assertNotNull(LinkedTarget.from(work, part.id, part.episodes[1].id))
            withContext(Dispatchers.Main) { viewer.openTorrentDownloadSources(target) }
            val picker = assertNotNull(viewer.idle().torrent)
            assertTrue(picker.downloading)
            val source = assertNotNull(picker.choices).sources.first()
            withContext(Dispatchers.Main) { viewer.downloadTorrent(source.id) }
            val finished = withTimeout(60_000) { viewer.state.first { it.transfer?.running != true } }
            assertNull(finished.transfer?.error, "Source-picker download: ${finished.transfer}")
            assertNull(finished.playback)
            val record = assertNotNull(finished.deviceDownloads).single()
            assertTrue(record.fromTorrent && record.isValid())
            assertEquals(target.episodeId, record.episodeId)
            val path = assertNotNull(viewer.downloadStoragePath(record))
            assertEquals(record.size, Files.size(java.nio.file.Path.of(path)))

            withContext(Dispatchers.Main) { viewer.openEpisode(checkNotNull(target.episodeId)) }
            assertEquals(target.episodeId, viewer.idle().work?.episode?.id)
            withContext(Dispatchers.Main) { viewer.playWork(part.id, target.episodeId) }
            val episodePlayback = viewer.idle()
            assertTrue(episodePlayback.playback?.isDevice == true)
            assertNull(episodePlayback.torrent)
            withContext(Dispatchers.Main) { viewer.back() }
            viewer.idle()

            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.DeviceDownloads) }
            assertEquals(listOf(record), viewer.idle().deviceDownloads)
            withContext(Dispatchers.Main) { viewer.openDeviceDownload(record) }
            val opened = viewer.idle()
            assertNull(opened.error)
            val playback = assertNotNull(opened.playback)
            assertTrue(playback.isDevice)
            assertEquals(record.size, playback.size)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
            root.toFile().deleteRecursively()
        }
        Unit
    }

    @Test
    fun seasonPlanSelectsMissingEpisodesAndDownloadsIndexedPackFiles() = runBlocking {
        val root = Files.createTempDirectory("compose-season-download-")
        val store = DesktopDeviceDownloads(root)
        val library = fixtureLibrary()
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient, rememberedSessions = null, installationId = null, deviceDownloadStore = store).apply {
                openLibrary(library)
                login("admin@demo.local", "demo12345")
            }
        }
        try {
            val identity = viewer.idle()
            assertNull(identity.error)
            val scope = ViewerAccountScope(checkNotNull(library.serverId), checkNotNull(identity.viewerAccountId))
            withContext(Dispatchers.Main) { viewer.openWork("97100000-0000-4000-8000-000000000001") }
            val work = assertNotNull(viewer.idle().work?.detail)
            val part = work.installments.single()
            val (first, second, third) = part.episodes
            val existing = DeviceDownload(UUID.randomUUID().toString(), work.id, part.id, first.id,
                first.displayTitle(), 1, null, offlineTime() + 60, fromTorrent = true)
            store.install(scope, existing) { _, receive -> receive(byteArrayOf(42)) }

            withContext(Dispatchers.Main) { viewer.openSeasonDownload(work, part) }
            val planned = assertNotNull(viewer.idle().seasonDownload)
            assertNotNull(planned.episodes.first().completed)
            assertTrue(first.id !in planned.selected)
            assertTrue(second.id in planned.selected && third.id in planned.selected)
            withContext(Dispatchers.Main) { viewer.findSeasonSources() }
            val discovered = assertNotNull(viewer.idle().seasonDownload)
            val pack = discovered.packs.single()
            assertEquals(2, pack.episodes)
            withContext(Dispatchers.Main) {
                for (id in discovered.selected - third.id) viewer.toggleSeasonEpisode(id)
                viewer.chooseSeasonPack(pack.key)
                viewer.startSeasonDownload()
            }
            val finished = withTimeout(60_000) {
                viewer.state.first { state -> state.transfer?.running == false || state.transfer == null && state.offlineNotice != null }
            }
            assertNull(finished.transfer?.error, "Selected pack download: ${finished.transfer}")
            val installed = assertNotNull(finished.deviceDownloads)
            assertEquals(setOf(first.id, third.id), installed.map { it.episodeId }.toSet())
            val fetched = installed.single { it.episodeId == third.id }
            assertEquals(32768L, fetched.size)
            assertTrue(store.open(scope, fetched).read(0, 64).all { it == 17.toByte() })
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
            root.toFile().deleteRecursively()
        }
        Unit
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
        withContext(Dispatchers.Main) { viewer.watchFeatured(featured.id) }
        val started = viewer.idle()
        assertNull(started.error)
        val part = assertNotNull(started.work?.detail).installments.single()
        assertEquals(part.episodes.first().id, started.work.episode?.id)
        assertNotNull(started.playback)
        val episode = part.episodes[1]
        withContext(Dispatchers.Main) {
            repeat(3) { viewer.back() }
            viewer.navigate(ViewerDestination.Browse)
            viewer.browse("رحلة القمر")
        }
        val browse = viewer.idle().browse
        val work = assertNotNull(browse.page).items.single().work
        withContext(Dispatchers.Main) { viewer.openWork(work.id) }
        assertNull(viewer.idle().error)
        withContext(Dispatchers.Main) { viewer.loadWorkViewing(work.id) }
        val viewing = assertNotNull(viewer.state.value.work?.viewing)
        assertEquals(work.id, viewing.workId)
        assertTrue(viewing.summary.releasedUnits >= 2)
        withContext(Dispatchers.Main) {
            viewer.showWorkInfo(WorkInfoSheet.Guide)
            assertEquals(WorkInfoSheet.Guide, viewer.state.value.workInfo)
            viewer.back()
            assertNull(viewer.state.value.workInfo)
            assertEquals(work.id, viewer.state.value.work?.id)
        }
        withContext(Dispatchers.Main) {
            viewer.showWorkReleases()
            viewer.selectWorkRelease(part.id)
            viewer.openEpisode(episode.id)
            viewer.playWork(part.id, episode.id)
        }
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
            val subtitle = playerTracks(native).single { it.subtitle && it.language == "ara" }
            NativeProof.selectTrack(native, true, subtitle.id)
            assertTrue(NativeProof.addSubtitle(native,
                "1\n00:00:00,000 --> 00:00:14,000\nترجمة محلية · Local subtitle\n\n".encodeToByteArray()))
            withTimeout(6_000) {
                var result = 0
                while (result == 0) {
                    pollFrame(native, source)
                    result = NativeProof.takeSubtitleResult(native)
                    if (result == 0) delay(16)
                }
                assertEquals(1, result)
            }
            assertTrue(playerTracks(native).any { it.subtitle && it.external && it.active })
            NativeProof.seek(native, 4.0)
            awaitStatus { it.position in 3.9..4.2 && it.paused }
            val resized = assertNotNull(pollFrame(native, source, 1280, 720))
            assertEquals(1280 * 720 * 4, resized.size)
            assertEquals(1280, frameImage(resized, 1280, 720).width)
            assertTrue(playerStatus(native).paused)
            NativeProof.setCaptionStyle(native, 72, 0, true, 0xFFFF80, 100, 0x000000, 0, 100, 3)
            withTimeout(6_000) {
                var recolored = false
                while (!recolored) {
                    pollFrame(native, source, 1280, 720)?.let { frame ->
                        var yellowPixels = 0
                        // Compare RGB only; rgb0's fourth byte is padding.
                        for (y in 480 until 710) for (x in 320 until 960) {
                            val i = (y * 1280 + x) * 4
                            val red = frame[i].toInt() and 255
                            val green = frame[i + 1].toInt() and 255
                            val blue = frame[i + 2].toInt() and 255
                            if (red > 200 && green > 200 && blue < 165 && (resized[i + 2].toInt() and 255) > blue + 28) {
                                yellowPixels++
                            }
                        }
                        recolored = yellowPixels >= 24
                    }
                    delay(16)
                }
            }
            NativeProof.seek(native, 12.0)
            awaitStatus { it.position in 11.9..12.2 && it.paused }
            NativeProof.control(native, 0)
            awaitStatus { it.position > 12.2 && !it.paused }
            val sample = playerStatus(native)
            withContext(Dispatchers.Main) { viewer.reportPlayback(playback, sample.position, sample.duration) }
            NativeProof.seek(native, sample.duration - 1)
            awaitStatus { it.ended }
        }
        withContext(Dispatchers.Main) { viewer.back() }
        assertNull(viewer.state.value.playback)
        assertEquals(episode.id, viewer.state.value.work?.episode?.id)
        withTimeout(5_000) {
            viewer.state.first { state ->
                state.work?.viewing?.units?.any { it.episodeId == episode.id && it.positionSeconds >= 12 } == true
            }
        }
        withContext(Dispatchers.Main) { viewer.back() }
        assertTrue(viewer.state.value.work?.showReleases == true)
        assertEquals(part.id, viewer.state.value.work?.installmentId)
        withContext(Dispatchers.Main) { viewer.back() }
        assertEquals(false, viewer.state.value.work?.showReleases)
        withContext(Dispatchers.Main) { viewer.back() }
        assertNull(viewer.state.value.work)
        val refreshed = viewer.idle().browse
        assertEquals(browse.query, refreshed.query)
        assertEquals(browse.options, refreshed.options)
        assertEquals(work.id, refreshed.page?.items?.single()?.work?.id)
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
    fun savesLinkedEpisodeProgressWithoutOverwritingAnotherRevision() = runBlocking {
        val api = ViewerApi(fixtureLibrary(), desktopHttpClient())
        try {
            api.login("admin@demo.local", "demo12345")
            val work = api.work("97100000-0000-4000-8000-000000000001")
            val part = work.installments.single()
            val target = assertNotNull(LinkedTarget.from(work, part.id, part.episodes[2].id))
            val original = assertNotNull(api.workViewerState(work.id).unit(target))
            val position = if (original.positionSeconds == 11) 12 else 11
            val sample = assertNotNull(PlaybackProgress.from(position.toDouble(), 300.0))
            val saved = assertNotNull(api.savePlaybackProgress(target, original, sample).unit(target))
            assertEquals(position, saved.positionSeconds)
            assertEquals(300, saved.durationSeconds)
            assertEquals(original.isPlayed, saved.isPlayed)
            assertEquals(ViewerError.ProgressConflict, assertFailsWith<ViewerException> {
                api.savePlaybackProgress(target, original, assertNotNull(PlaybackProgress.from(24.0, 300.0)))
            }.reason)
            assertEquals(position, api.workViewerState(work.id).unit(target)?.positionSeconds)
            val marked = assertNotNull(api.savePlaybackProgress(target, saved, null, watched = true).unit(target))
            assertTrue(marked.isPlayed)
            assertEquals(position, marked.positionSeconds)
            val reset = PlaybackProgress.reset(marked.durationSeconds)
            assertEquals(ViewerError.ProgressConflict, assertFailsWith<ViewerException> {
                api.savePlaybackProgress(target, saved, reset, watched = false)
            }.reason)
            val cleared = assertNotNull(api.savePlaybackProgress(target, marked, reset, watched = false).unit(target))
            assertEquals(0, cleared.positionSeconds)
            assertEquals(300, cleared.durationSeconds)
            assertTrue(!cleared.isPlayed)
            api.logout()
        } finally {
            api.close()
        }
    }

    @Test
    fun appliesAndClearsPlayableFacetsInBothBrowseViews() = runBlocking {
        val api = ViewerApi(fixtureLibrary(), desktopHttpClient())
        try {
            api.login("admin@demo.local", "demo12345")
            for (view in BrowseView.entries) {
                val options = BrowseOptions(view = view)
                val facet = api.facets(options).groups.single { it.key == "playableStates" }
                assertTrue(facet.options.any { it.value == "available" })
                val all = api.browse("", 1, options)
                val include = options.filters.withFacet(facet.key, "available", excluded = false)
                val exclude = include.withFacet(facet.key, "available", excluded = true)
                val cleared = exclude.withFacet(facet.key, "available", excluded = true)
                val available = api.browse("", 1, options.copy(filters = include))
                val unavailable = api.browse("", 1, options.copy(filters = exclude))
                assertTrue(available.total > 0)
                assertTrue(unavailable.total > 0)
                assertEquals(all.total, available.total + unavailable.total)
                assertEquals(all, api.browse("", 1, options.copy(filters = cleared)))
                val privateOnly = options.copy(filters = BrowseFilters(privacy = BrowsePrivacy.Private))
                assertEquals(1, api.browse("", 1, privateOnly, pageSize = 1).total)
                val impossibleYear = options.copy(filters = BrowseFilters(yearFrom = 1, yearTo = 1))
                assertEquals(0, api.browse("", 1, impossibleYear, pageSize = 1).total)
            }
            api.logout()
        } finally {
            api.close()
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
        val facets = assertNotNull(withContext(Dispatchers.Main) { viewer.browseFacets(BrowseOptions()) })
        assertTrue(facets.groups.any { it.key == "playableStates" && it.options.any { option -> option.value == "available" } })
        val hasFile = BrowseFilters().withFacet("playableStates", "available", excluded = false)
        withContext(Dispatchers.Main) { viewer.browse("", options = BrowseOptions(filters = hasFile)) }
        val withFiles = viewer.idle()
        assertNull(withFiles.error)
        assertEquals(1, assertNotNull(withFiles.browse.page).total)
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
        val award = assertNotNull(ViewerRoute.Detail.of(ViewerDetail.Award, "test-award", "جائزة اختبار"))
        withContext(Dispatchers.Main) {
            viewer.navigate(award)
            viewer.navigate(ViewerDestination.Awards)
        }
        assertEquals(ViewerRoute.Page(ViewerDestination.Awards), viewer.idle().route)
        assertNull(viewer.state.value.work)
        withContext(Dispatchers.Main) { viewer.back() }
        assertEquals(award, viewer.idle().route)
        withContext(Dispatchers.Main) { viewer.back() }
        assertEquals(opened.work, viewer.idle().work)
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
        withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Calendar) }
        assertEquals(ViewerDestination.Calendar, viewer.idle().destination)
        withContext(Dispatchers.Main) { viewer.back() }
        assertEquals(released.browse, viewer.idle().browse)
        withContext(Dispatchers.Main) {
            viewer.back()
            viewer.browseHomePicks()
        }
        val picks = viewer.idle()
        assertNull(picks.error)
        assertNotNull(picks.browse.page)
        assertEquals(
            BrowseOptions(sort = BrowseSort.TopRated, watch = BrowseWatch.Unwatched, releasedOnly = true, publicOnly = true),
            picks.browse.options,
        )
        withContext(Dispatchers.Main) {
            viewer.browse("", options = BrowseOptions(BrowseSort.Title, BrowseWatch.Watched))
        }
        val watched = viewer.idle()
        assertNull(watched.error)
        assertEquals(0, assertNotNull(watched.browse.page).total)

        val watchFilters = BrowseFilters()
            .withFacet("watchStates", "unwatched", excluded = false)
            .withFacet("watchStates", "in-progress", excluded = true)
        val advanced = watched.browse.options.withAdvancedFilters(watchFilters)
        assertEquals(BrowseWatch.All, advanced.watch)
        withContext(Dispatchers.Main) { viewer.browse("", options = advanced) }
        val advancedResults = viewer.idle()
        assertNull(advancedResults.error)
        assertTrue(assertNotNull(advancedResults.browse.page).total > 0)

        val quick = advanced.withWatch(BrowseWatch.All)
        assertTrue(quick.filters.facets.isEmpty())
        withContext(Dispatchers.Main) { viewer.browse("", options = quick) }
        assertNull(viewer.idle().error)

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
        assertEquals(installment.id, workState.work.installmentId)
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
        // Marking watched and undoing it must not erase the position saved by another playback test.
        assertEquals(entry.watchState, assertNotNull(unmarked.browse.page).items.single().watchState)
        withContext(Dispatchers.Main) { viewer.logout() }
        val signedOut = viewer.idle()
        assertNull(signedOut.error)
        assertNull(signedOut.viewerName)
        assertNull(signedOut.browse.page)
        assertTrue(signedOut.history.isEmpty())
        assertNull(signedOut.viewerAccountId)
        assertNull(withContext(Dispatchers.Main) { viewer.artwork(poster.id, 320) })

        withContext(Dispatchers.Main) { viewer.login("friend@demo.local", "demo12345") }
        val restricted = viewer.idle()
        assertEquals(ViewerError.Forbidden, restricted.error)
        assertNull(restricted.browse.page)
        withContext(Dispatchers.Main) { viewer.logout() }
        assertNull(viewer.idle().viewerName)
    }

    @Test
    fun signsOutWithoutCarryingPlaybackPositionIntoAnotherAccount() = runBlocking {
        val library = fixtureLibrary()
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply { openLibrary(library) }
        }
        suspend fun signIn(email: String): String {
            withContext(Dispatchers.Main) { viewer.login(email, "demo12345") }
            val signedIn = viewer.idle()
            assertNull(signedIn.error)
            return assertNotNull(signedIn.viewerAccountId)
        }
        val workId = "97100000-0000-4000-8000-000000000001"
        suspend fun openLinkedEpisode(restart: Boolean): ServerPlayback {
            withContext(Dispatchers.Main) { viewer.openWork(workId) }
            val work = assertNotNull(viewer.idle().work?.detail)
            val part = work.installments.single()
            val episode = part.episodes.first()
            withContext(Dispatchers.Main) { viewer.playWork(part.id, episode.id, restart = restart) }
            val playing = viewer.idle()
            assertNull(playing.error)
            return assertNotNull(playing.playback)
        }
        try {
            val first = signIn("admin@demo.local")
            val previousPlayback = openLinkedEpisode(restart = true)
            withContext(Dispatchers.Main) {
                viewer.reportPosition(7.0)
                viewer.logout()
            }
            val signedOut = viewer.idle()
            assertNull(signedOut.error)
            assertNull(signedOut.viewerAccountId)
            val second = signIn("resume@demo.local")
            assertTrue(first != second)
            openLinkedEpisode(restart = false)
            assertEquals(0.0, viewer.state.value.playbackStart)
            withContext(Dispatchers.Main) {
                viewer.reportPlayback(previousPlayback, 9.0, 100.0)
                viewer.back()
            }
            openLinkedEpisode(restart = false)
            assertEquals(0.0, viewer.state.value.playbackStart)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
        }
    }

    @Test
    fun navigationDoesNotCancelAWatchMutationOrRestoreTheOldPage() = runBlocking {
        val library = fixtureLibrary()
        val writing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holdWatched = createClientPlugin("HoldWatchedFixture") {
            onRequest { request, _ ->
                if (request.method == HttpMethod.Patch && request.url.encodedPath.endsWith("/watched")) {
                    writing.complete(Unit)
                    release.await()
                }
            }
        }
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel { _, _ ->
                HttpClient(Java) {
                    followRedirects = false
                    install(HttpTimeout) { requestTimeoutMillis = 10_000 }
                    install(holdWatched)
                }
            }.apply {
                openLibrary(library)
                login("resume@demo.local", "demo12345")
            }
        }
        try {
            val signedIn = viewer.idle()
            assertNull(signedIn.error)
            val original = assertNotNull(signedIn.browse.page).items.first { it.work.titleAr == "رسائل الغابة" }
            withContext(Dispatchers.Main) { viewer.setBrowseWatched(original) }
            withTimeout(5_000) { writing.await() }
            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Home) }
            withTimeout(10_000) { viewer.state.first { it.home != null && !it.reading } }
            assertTrue(viewer.state.value.mutating)
            release.complete(Unit)
            assertEquals(ViewerDestination.Home, viewer.idle().destination)
            withContext(Dispatchers.Main) { viewer.navigate(ViewerDestination.Browse) }
            val refreshed = viewer.idle()
            assertNull(refreshed.error)
            val updated = assertNotNull(refreshed.browse.page).items.first { it.work.id == original.work.id }
            assertEquals("watched", updated.watchState)
        } finally {
            release.complete(Unit)
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
        }
    }

    @Test
    fun playsAnExactEpisodeFromWorkAndReturnsToTheReleaseList() = runBlocking {
        val library = fixtureLibrary()
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(library)
                login("resume@demo.local", "demo12345")
            }
        }
        try {
            assertNull(viewer.idle().error)
            withContext(Dispatchers.Main) {
                viewer.openWork("97100000-0000-4000-8000-000000000001", showReleases = true)
            }
            val part = assertNotNull(viewer.idle().work?.detail).installments.single()
            val linked = part.episodes[1]
            withContext(Dispatchers.Main) { viewer.playEpisodeFromWork(part.id, linked.id, restart = true) }
            val playing = viewer.idle()
            assertEquals(linked.id, playing.work?.episode?.id)
            assertEquals(true, playing.work?.inlineEpisode)
            assertEquals(false, assertNotNull(playing.playback).isTorrent)
            withContext(Dispatchers.Main) {
                viewer.reportPosition(6.0)
                viewer.back()
            }
            assertEquals(true, viewer.state.value.work?.showReleases)
            assertNull(viewer.state.value.work?.episode)
            withContext(Dispatchers.Main) { viewer.playEpisodeFromWork(part.id, linked.id) }
            assertEquals(6.0, viewer.idle().playbackStart)
            withContext(Dispatchers.Main) { viewer.back() }

            val withoutFile = part.episodes[2]
            withContext(Dispatchers.Main) { viewer.playEpisodeFromWork(part.id, withoutFile.id) }
            val choosing = viewer.idle()
            assertEquals(withoutFile.id, choosing.torrent?.target?.episodeId)
            assertEquals(true, choosing.torrent?.visible)
            assertNull(choosing.playback)
            withContext(Dispatchers.Main) { viewer.back() }
            assertNull(viewer.state.value.work?.episode)
            assertEquals(true, viewer.state.value.work?.showReleases)

            withContext(Dispatchers.Main) { viewer.openEpisode(linked.id) }
            assertEquals(false, viewer.state.value.work?.inlineEpisode)
            assertEquals(linked.id, viewer.state.value.work?.episode?.id)

            withContext(Dispatchers.Main) { viewer.playWork(part.id, part.episodes.first().id, restart = true) }
            assertNotNull(viewer.idle().playback)
            withContext(Dispatchers.Main) { viewer.nextEpisode() }
            val next = viewer.idle()
            assertNotNull(next.playback)
            assertEquals(linked.id, next.work?.episode?.id)
            withContext(Dispatchers.Main) { viewer.backToSeries() }
            assertNull(viewer.state.value.playback)
            assertNull(viewer.state.value.work?.episode)
            assertEquals(false, viewer.state.value.work?.showReleases)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            viewer.idle()
        }
    }

    private suspend fun ViewerViewModel.idle(): ViewerState = withTimeout(20_000) {
        state.first { !it.busy }
    }

    private fun fixtureLibrary(): SavedLibrary {
        val primaryOrigin = System.getenv("NAHHASIO_COMPOSE_VIEWER_TEST_ORIGIN")
        assumeTrue(primaryOrigin != null)
        val origin = if (useSecondOrigin) System.getenv("NAHHASIO_COMPOSE_VIEWER_SECOND_ORIGIN") ?: primaryOrigin
            else primaryOrigin
        require(origin != null && origin.startsWith("http://127.0.0.1:") && serverOrigin(origin) == origin)
        return SavedLibrary(origin, "مكتبة الاختبار", "97900000-0000-4000-8000-000000000001")
    }
}
