package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.READ

internal sealed interface DesktopPlayback {
    class Remote(val playback: ServerPlayback) : DesktopPlayback
    class Local(val path: Path) : DesktopPlayback

    fun open(): DesktopMediaSource = when (this) {
        is Remote -> DesktopMediaSource(playback.size, playback.read, retryConnection = true)
        is Local -> {
            require(Files.isRegularFile(path))
            val channel = FileChannel.open(path, READ)
            try {
                DesktopMediaSource(channel.size(), readRange = { offset, length ->
                    val buffer = ByteBuffer.allocate(length)
                    while (buffer.hasRemaining()) {
                        check(channel.read(buffer, offset + buffer.position()) > 0) { "Local file changed during playback" }
                    }
                    buffer.array()
                }, closeInput = channel::close)
            } catch (error: Exception) {
                channel.close()
                throw error
            }
        }
    }
}

/** One callback source per player. JNI sees bytes and offsets, not credentials or URLs. */
internal class DesktopMediaSource(
    val size: Long,
    private val readRange: suspend (Long, Int) -> ByteArray,
    private val cancelInput: () -> Unit = {},
    private val closeInput: () -> Unit = {},
    private val retryConnection: Boolean = false,
) {
    init { require(size > 0) }
    private val job = Job()
    private var start = -1L
    private var chunk = ByteArray(0)
    @Volatile var error: ViewerError? = null
        private set
    @Volatile var reconnecting = false
        private set
    @Volatile var waitingForPieces = false
        private set

    @Synchronized
    fun read(offset: Long, length: Int): ByteArray? {
        if (!job.isActive || offset < 0 || length !in 1..256 * 1024 || size - length < offset) return null
        return try {
            if (start < 0 || offset < start || offset - start > chunk.size.toLong() - length) {
                chunk = runBlocking(job + Dispatchers.IO) {
                    val count = minOf(256L * 1024, size - offset).toInt()
                    val bytes = try {
                        readRange(offset, count)
                    } catch (failure: ViewerException) {
                        val waiting = failure.reason == ViewerError.TorrentBufferTimeout
                        if (!retryConnection || (!waiting && failure.reason != ViewerError.Connection)) throw failure
                        waitingForPieces = waiting
                        reconnecting = !waiting
                        try {
                            delay(450)
                            readRange(offset, count)
                        } finally {
                            reconnecting = false
                            waitingForPieces = false
                        }
                    }
                    bytes.also { check(it.size == count) }
                }
                start = offset
            }
            val index = (offset - start).toInt()
            chunk.copyOfRange(index, index + length)
        } catch (_: CancellationException) {
            null
        } catch (failure: Exception) {
            error = (failure as? ViewerException)?.reason ?: ViewerError.Connection
            null
        }
    }

    fun cancel() {
        job.cancel()
        cancelInput()
    }
    fun close() { closeInput() }
}

internal val desktopPlayerAvailable: Boolean by lazy {
    val library = System.getenv("NAHHASIO_COMPOSE_PROOF_LIBRARY") ?: return@lazy false
    try {
        System.load(library)
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }
}

/** Cancel native range waits before destroying mpv, then release the input/lease. */
internal suspend fun withDesktopPlayer(
    playback: DesktopPlayback,
    play: suspend (Long, DesktopMediaSource) -> Unit,
) {
    var source: DesktopMediaSource? = null
    var native = 0L
    try {
        withContext(Dispatchers.IO) {
            val input = playback.open()
            source = input
            native = NativeProof.openMedia(input, input.size)
        }
        play(native, checkNotNull(source))
    } finally {
        try {
            source?.cancel()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                try {
                    if (native != 0L) NativeProof.close(native)
                } finally {
                    source?.close()
                }
            }
        }
    }
}

@Composable
internal fun DesktopPlayer(
    playback: DesktopPlayback,
    close: () -> Unit,
    initialPosition: Double = 0.0,
    reportPosition: (Double, Double) -> Unit = { _, _ -> },
    title: String = "فيديو محلي",
    detail: String? = null,
    fullscreen: Boolean = false,
    sourceLabel: String = "ملف محلي",
    sources: PlayerSources? = null,
    nextEpisode: (() -> Unit)? = null,
    episodes: PlayerEpisodes? = null,
    progressNotice: String? = null,
    workLogo: ImageBitmap? = null,
    episodeContext: String? = null,
    summary: String? = null,
    openingArtwork: (@Composable (Modifier) -> Unit)? = null,
    toggleFullscreen: () -> Unit,
) {
    var bitmap by remember(playback) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(playback) { mutableStateOf<String?>(null) }
    var handle by remember(playback) { mutableStateOf(0L) }
    var status by remember(playback) { mutableStateOf(PlayerStatus()) }
    var reconnecting by remember(playback) { mutableStateOf(false) }
    var tracks by remember(playback) { mutableStateOf(emptyList<PlayerTrack>()) }
    var volume by remember { mutableStateOf(1f) }
    var speed by remember { mutableStateOf(1.0) }
    LaunchedEffect(handle, volume, speed) {
        if (handle != 0L) {
            NativeProof.setPlaybackOption(handle, false, volume.toDouble() * 100)
            NativeProof.setPlaybackOption(handle, true, speed)
        }
    }
    LaunchedEffect(playback) {
        try {
            withDesktopPlayer(playback) { native, source ->
                handle = native
                try {
                    var pendingResume = initialPosition > 0
                    var resumePosition = 0.0
                    var lastReported = Double.NaN
                    var trackSampleAt = System.nanoTime()
                    while (isActive) {
                        val (next, sample) = withContext(Dispatchers.IO) {
                            val image = pollFrame(native, source)?.let(::frameImage)
                            image to playerStatus(native)
                        }
                        status = sample.copy(buffering = sample.buffering || source.waitingForPieces)
                        reconnecting = source.reconnecting
                        if (sample.duration > 0 && System.nanoTime() >= trackSampleAt) {
                            tracks = withContext(Dispatchers.IO) { playerTracks(native) }
                            trackSampleAt = System.nanoTime() + 750_000_000L
                        }
                        if (pendingResume && sample.duration > 0) {
                            resumePosition = initialPosition.coerceIn(0.0, (sample.duration - 1).coerceAtLeast(0.0))
                            if (resumePosition > 0) NativeProof.seek(native, resumePosition)
                            pendingResume = false
                        }
                        if (!pendingResume && sample.duration > 0 && sample.position >= resumePosition - 0.5) {
                            resumePosition = 0.0
                            if (lastReported.isNaN() || kotlin.math.abs(lastReported - sample.position) >= 1.0) {
                                lastReported = sample.position
                                reportPosition(sample.position, sample.duration)
                            }
                        }
                        if (next != null) bitmap = next
                        delay(12)
                    }
                } finally {
                    handle = 0L
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = (failure as? ViewerException)?.reason?.message ?: "تعذّر تشغيل الفيديو."
        }
    }
    PlayerChrome(
        title, detail, sourceLabel, status, tracks, bitmap != null && handle != 0L, reconnecting, fullscreen, error,
        back = close, fullscreenToggle = toggleFullscreen,
        pause = { if (handle != 0L) NativeProof.control(handle, 0) },
        skip = { if (handle != 0L) NativeProof.control(handle, if (it) 2 else 1) },
        seek = { if (handle != 0L) NativeProof.seek(handle, it) },
        selectTrack = { subtitle, id -> if (handle != 0L) NativeProof.selectTrack(handle, subtitle, id) },
        sources = sources,
        nextEpisode = nextEpisode,
        episodes = episodes, progressNotice = progressNotice,
        workLogo = workLogo, episodeContext = episodeContext, summary = summary, openingArtwork = openingArtwork,
        volume = volume, changeVolume = { volume = it },
        speed = speed, changeSpeed = { speed = it },
        controlsVisible = { if (handle != 0L) NativeProof.raiseSubtitles(handle, it) },
    ) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

internal fun playerTracks(handle: Long): List<PlayerTrack> = NativeProof.tracks(handle).orEmpty().mapNotNull { track ->
    val parts = track?.split(":") ?: return@mapNotNull null
    val id = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
    if (parts.size != 4) return@mapNotNull null
    PlayerTrack(parts[0] == "s", id, parts[2], parts[3] == "1")
}

internal fun playerStatus(handle: Long): PlayerStatus = NativeProof.status(handle).let {
    PlayerStatus(it[0].toFiniteTime(), it[1].toFiniteTime(), it[2] != 0.0, it[3].toFiniteTime(), it[4] != 0.0)
}

private fun Double.toFiniteTime(): Double = if (isFinite() && this >= 0) this else 0.0

internal fun pollFrame(handle: Long, source: DesktopMediaSource): ByteArray? {
    try {
        return NativeProof.frame(handle).also {
            source.error?.let { reason -> throw ViewerException(reason) }
        }
    } catch (failure: Exception) {
        throw source.error?.let(::ViewerException) ?: failure
    }
}
