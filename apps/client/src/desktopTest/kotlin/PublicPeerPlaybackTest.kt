package io.nahhasio.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.TimeSource

class PublicPeerPlaybackTest {
    @Test
    fun decodesPublicPeerBytesAndRecoversAfterDistantSeek() = runBlocking {
        val origin = System.getenv("NAHHASIO_PUBLIC_PEER_TEST_ORIGIN")
        assumeTrue(origin != null)
        val url = checkNotNull(origin)
        require(url.matches(Regex("http://127[.]0[.]0[.]1:[0-9]+")))
        assertTrue(desktopPlayerAvailable)
        val viewer = withContext(Dispatchers.Main) {
            ViewerViewModel(::openDesktopHttpClient).apply {
                openLibrary(SavedLibrary(url, "Fixture", "97900000-0000-4000-8000-000000000001"))
                login("admin@demo.local", "demo12345")
            }
        }
        suspend fun idle(timeout: Long = 15_000) = withTimeout(timeout) { viewer.state.first { !it.busy } }
        try {
            assertNull(idle().error)
            withContext(Dispatchers.Main) { viewer.openWork("97100000-0000-4000-8000-000000000001") }
            val part = assertNotNull(idle().work?.detail).installments.single()
            val episode = part.episodes[1]
            val lookup = TimeSource.Monotonic.markNow()
            withContext(Dispatchers.Main) {
                viewer.openEpisode(episode.id)
                viewer.selectWorkPlaybackSources(part.id, episode.id)
            }
            val choice = assertNotNull(idle().torrent?.choices).sources.single()
            println("Public peer: source lookup ${lookup.elapsedNow()}")
            val startup = TimeSource.Monotonic.markNow()
            withContext(Dispatchers.Main) { viewer.playTorrent(choice.id) }
            val started = idle(35_000)
            println("Public peer: lease result ${startup.elapsedNow()} (error=${started.error})")
            assertNull(started.error, "Public-peer lease did not prepare")
            val playback = assertNotNull(started.playback)
            assertTrue(playback.isTorrent)
            val reads = ConcurrentLinkedQueue<Pair<Duration, Int>>()
            val measured = object : ServerPlayback by playback {
                override val read: suspend (Long, Int) -> ByteArray = { offset, length ->
                    val tick = TimeSource.Monotonic.markNow()
                    val bytes = playback.read(offset, length)
                    reads.add(tick.elapsedNow() to bytes.size)
                    bytes
                }
            }
            fun measureReads(label: String) {
                val samples = generateSequence { reads.poll() }.toList()
                println("Public peer: $label reads=${samples.size} bytes=${samples.sumOf { it.second }}" +
                    " first=${samples.firstOrNull()?.first} longest=${samples.maxOfOrNull { it.first }}")
            }
            withDesktopPlayer(DesktopPlayback.Remote(measured)) { native, source ->
                suspend fun movingFrames(minimumPosition: Double) = withTimeout(36_000) {
                    val samples = mutableSetOf<Int>()
                    while (samples.size < 3) {
                        val frame = pollFrame(native, source)
                        if (frame != null && playerStatus(native).position >= minimumPosition) {
                            var hash = 0
                            for (i in frame.indices step 68) {
                                for (rgb in 0..2) hash = 31 * hash + frame[i + rgb]
                            }
                            samples += hash
                        }
                        delay(16)
                    }
                }
                movingFrames(0.0)
                println("Public peer: moving decoded frames ${startup.elapsedNow()} after selection")
                measureReads("startup")
                val seek = TimeSource.Monotonic.markNow()
                NativeProof.seek(native, 240.0)
                movingFrames(239.5)
                println("Public peer: moving decoded frames ${seek.elapsedNow()} after seek to 240s")
                measureReads("seek")
            }
            withContext(Dispatchers.Main) { viewer.back() }
            assertNull(idle().playback)
        } finally {
            withContext(Dispatchers.Main) { viewer.logout() }
            idle()
        }
    }
}
