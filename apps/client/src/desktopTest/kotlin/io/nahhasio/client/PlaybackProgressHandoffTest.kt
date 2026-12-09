package io.nahhasio.client

import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class PlaybackProgressHandoffTest {
    @Test
    fun serializesReopenButDoesNotRebaseAcrossAnotherClientsWrite() = runBlocking {
        val origin = System.getenv("NAHHASIO_COMPOSE_VIEWER_TEST_ORIGIN")
        assumeTrue(origin != null)
        val library = SavedLibrary(checkNotNull(origin), "Fixture", "97900000-0000-4000-8000-000000000001")
        val client = desktopHttpClient()
        val api = ViewerApi(library, client)
        val other = ViewerApi(library, desktopHttpClient())
        val player = ViewerPlaybackLifetime()
        val attempts = Channel<CompletableDeferred<Unit>>(Channel.UNLIMITED)
        val successes = Channel<Int>(Channel.UNLIMITED)
        val failures = Channel<ViewerError>(Channel.UNLIMITED)
        client.plugin(HttpSend).intercept { request ->
            if (request.method == HttpMethod.Patch && request.url.pathSegments.last() == "tracking") {
                val proceed = CompletableDeferred<Unit>()
                attempts.send(proceed)
                proceed.await()
            }
            execute(request)
        }
        try {
            withTimeout(15_000) {
                api.login("admin@demo.local", "demo12345")
                other.login("admin@demo.local", "demo12345")
                val work = api.work("97100000-0000-4000-8000-000000000002")
                val part = work.installments.first { it.episodes.isNotEmpty() }
                val target = assertNotNull(LinkedTarget.from(work, part.id, part.episodes.first().id))
                val initial = assertNotNull(api.workViewerState(work.id).unit(target))
                fun start(baseline: io.nahhasio.client.api.model.ViewerUnitState) {
                    player.startProgress(ViewerTrackingRepository(api), target, baseline, this,
                        publish = { successes.trySend(assertNotNull(it.unit(target)).positionSeconds) },
                        error = { if (it != null) failures.trySend(it) })
                }
                fun report(position: Int) = assertNotNull(player.progress).report(
                    assertNotNull(PlaybackProgress.from(position.toDouble(), 500.0)),
                )

                start(initial)
                val writer = assertNotNull(player.progress)
                report(11)
                player.end(keepProgress = true)
                assertSame(writer, player.progress) // A source switch is not a new tracking lifetime.
                report(12)
                player.end()
                val old = attempts.receive()
                start(initial) // The previous writer has not received its acknowledgment yet.
                report(22)
                player.end()
                old.complete(Unit)
                assertEquals(12, successes.receive())
                attempts.receive().complete(Unit)
                assertEquals(22, successes.receive())

                val latest = assertNotNull(api.workViewerState(work.id).unit(target))
                start(latest)
                report(33)
                player.end()
                val stale = attempts.receive()
                other.savePlaybackProgress(target, latest, assertNotNull(PlaybackProgress.from(44.0, 500.0)))
                stale.complete(Unit)
                assertEquals(ViewerError.ProgressConflict, failures.receive())
                assertEquals(44, api.workViewerState(work.id).unit(target)?.positionSeconds)

                start(assertNotNull(api.workViewerState(work.id).unit(target)))
                report(55)
                player.end()
                val detached = attempts.receive()
                player.clear()
                detached.complete(Unit)
                assertNull(player.progress)
                // There is no request beyond HttpSend's gate after the detached writer is cancelled.
                assertEquals(44, api.workViewerState(work.id).unit(target)?.positionSeconds)
            }
        } finally {
            player.clear()
            api.close()
            other.close()
        }
    }
}
