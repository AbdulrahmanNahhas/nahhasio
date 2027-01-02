package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.DesignPanel
import io.nahhasio.client.ui.ViewerGlyph
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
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
import kotlin.math.sqrt
import kotlin.io.encoding.Base64

internal sealed interface DesktopPlayback {
    class Remote(val playback: ServerPlayback) : DesktopPlayback
    class Local(val path: Path) : DesktopPlayback

    fun open(): DesktopMediaSource = when (this) {
        is Remote -> DesktopMediaSource(
            playback.size, playback.read, retryConnection = true, torrent = playback.isTorrent,
        )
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
    private val torrent: Boolean = false,
) {
    init { require(size > 0) }
    private val job = Job()
    private var start = -1L
    private var nextOffset = -1L
    private var chunk = ByteArray(0)
    private var readAhead = true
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
                    // A small decoder probe or seek should not block on extra verified pieces.
                    // Keep the larger read-ahead once the decoder is reading sequentially.
                    val wanted = if (torrent && (!readAhead || offset != nextOffset)) length.toLong() else 256L * 1024
                    var count = minOf(wanted, size - offset).toInt()
                    val bytes = try {
                        readRange(offset, count)
                    } catch (failure: ViewerException) {
                        val waiting = failure.reason == ViewerError.TorrentBufferTimeout
                        if (!retryConnection || (!waiting && failure.reason != ViewerError.Connection)) throw failure
                        // A speculative range can span an extra piece even if the decoder's
                        // required bytes are ready. Retry demand only and stop speculating on this lease.
                        if (torrent && waiting && count > length) {
                            readAhead = false
                            count = length
                        }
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
            chunk.copyOfRange(index, index + length).also { nextOffset = offset + length }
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
    nextEpisodeLabel: String = "الحلقة التالية",
    backToSeries: (() -> Unit)? = null,
    episodes: PlayerEpisodes? = null,
    progressNotice: String? = null,
    workLogo: ImageBitmap? = null,
    episodeContext: String? = null,
    summary: String? = null,
    openingArtwork: (@Composable (Modifier) -> Unit)? = null,
    toggleFullscreen: () -> Unit,
) {
    var bitmap by remember(playback) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(playback) { mutableStateOf<ViewerError?>(null) }
    var handle by remember(playback) { mutableStateOf(0L) }
    var status by remember(playback) { mutableStateOf(PlayerStatus()) }
    var reconnecting by remember(playback) { mutableStateOf(false) }
    var tracks by remember(playback) { mutableStateOf(emptyList<PlayerTrack>()) }
    var videoInfo by remember(playback) { mutableStateOf<String?>(null) }
    val subtitleContext = LocalPlayerSubtitleContext.current
    val subtitleStore = remember { FileDevicePreferences(desktopDeviceDirectory().resolve("subtitles-v1"), subtitleLimit * 2) }
    var pendingSubtitle by remember(playback) { mutableStateOf<ByteArray?>(null) }
    var subtitleNotice by remember(playback) { mutableStateOf<ViewerError?>(null) }
    val ready = bitmap != null && handle != 0L
    fun applySubtitle(bytes: ByteArray) {
        if (handle == 0L || pendingSubtitle != null) return
        subtitleNotice = null
        if (NativeProof.addSubtitle(handle, bytes)) pendingSubtitle = bytes
        else subtitleNotice = ViewerError.SubtitleInvalid
    }
    LaunchedEffect(playback, ready, subtitleContext?.storageKey) {
        val key = subtitleContext?.storageKey ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        try {
            val saved = subtitleStore.read(key)?.let(Base64::decode) ?: return@LaunchedEffect
            applySubtitle(saved)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            subtitleNotice = ViewerError.SubtitleInvalid
        }
    }
    val (preferences, changePreferences) = LocalPlaybackPreferences.current
    val volume = preferences.volume
    val speed = preferences.speed
    var captionDelay by remember { mutableStateOf(0) }
    val captions = PlayerCaptionStyle(
        size = preferences.captionSize, delayMs = captionDelay, bold = preferences.boldCaptions,
        color = preferences.captionColor ?: if (preferences.yellowCaptions) CaptionColor.Yellow else CaptionColor.White,
        textOpacity = preferences.captionTextOpacity, background = preferences.captionBackground,
        backgroundOpacity = preferences.captionBackgroundOpacity, position = preferences.captionPosition,
        outline = preferences.captionOutline,
    )
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(handle, volume, speed) {
        if (handle != 0L) {
            NativeProof.setPlaybackOption(handle, false, volume.toDouble() * 100)
            NativeProof.setPlaybackOption(handle, true, speed)
        }
    }
    LaunchedEffect(handle, captions) {
        if (handle != 0L) NativeProof.setCaptionStyle(handle, captions.size, captions.delayMs, captions.bold,
            captions.color.rgb, captions.textOpacity, captions.background.rgb, captions.backgroundOpacity,
            captions.position, captions.outline)
    }
    LaunchedEffect(playback) {
        try {
            withDesktopPlayer(playback) { native, source ->
                handle = native
                try {
                    var pendingResume = initialPosition > 0
                    var resumePosition = 0.0
                    var lastReported = Double.NaN
                    var reportedEnd = false
                    var trackSampleAt = System.nanoTime()
                    var lastPosition = 0.0
                    var timeWithoutVideo = 0.0
                    while (isActive) {
                        val size = desktopSoftwareFrameSize(viewport)
                        val (next, sample) = withContext(Dispatchers.IO) {
                            val image = pollFrame(native, source, size.width, size.height)?.let {
                                frameImage(it, size.width, size.height)
                            }
                            image to playerStatus(native)
                        }
                        status = sample.copy(buffering = sample.buffering || source.waitingForPieces,
                            waitingForPeers = source.waitingForPieces)
                        reconnecting = source.reconnecting
                        val subtitle = pendingSubtitle
                        if (subtitle != null) {
                            when (NativeProof.takeSubtitleResult(native)) {
                                1 -> {
                                    pendingSubtitle = null
                                    try {
                                        subtitleContext?.storageKey?.let { subtitleStore.write(it, Base64.encode(subtitle)) }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        subtitleNotice = ViewerError.SubtitleInvalid
                                    }
                                }
                                -1 -> {
                                    pendingSubtitle = null
                                    subtitleNotice = ViewerError.SubtitleInvalid
                                }
                            }
                        }
                        if (sample.duration > 0 && System.nanoTime() >= trackSampleAt) {
                            val needVideoInfo = videoInfo == null
                            val (currentTracks, currentVideo) = withContext(Dispatchers.IO) {
                                playerTracks(native) to if (needVideoInfo) NativeProof.videoInfo(native) else null
                            }
                            tracks = currentTracks
                            if (currentVideo != null) videoInfo = currentVideo
                            trackSampleAt = System.nanoTime() + 750_000_000L
                        }
                        if (pendingResume && sample.duration > 0) {
                            resumePosition = initialPosition.coerceIn(0.0, (sample.duration - 1).coerceAtLeast(0.0))
                            if (resumePosition > 0) NativeProof.seek(native, resumePosition)
                            pendingResume = false
                        }
                        if (next != null) bitmap = next
                        if (bitmap == null) {
                            val step = sample.position - lastPosition
                            if (!sample.buffering && step in 0.0..2.0) timeWithoutVideo += step
                            if (timeWithoutVideo >= 6.0 || sample.ended) throw ViewerException(ViewerError.VideoFrameMissing)
                        }
                        lastPosition = sample.position
                        if (bitmap != null && sample.ended && !reportedEnd && sample.duration > 0) {
                            reportPosition(sample.duration, sample.duration)
                            reportedEnd = true
                        } else if (bitmap != null && !sample.ended && !pendingResume && sample.duration > 0 && sample.position >= resumePosition - 0.5) {
                            reportedEnd = false
                            resumePosition = 0.0
                            if (lastReported.isNaN() || kotlin.math.abs(lastReported - sample.position) >= 1.0) {
                                lastReported = sample.position
                                reportPosition(sample.position, sample.duration)
                            }
                        }
                        delay(12)
                    }
                } finally {
                    handle = 0L
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = (failure as? ViewerException)?.reason ?: ViewerError.DecoderFailed
        }
    }
    if (status.ended && error == null && backToSeries != null) {
        PlaybackEndScreen(bitmap, nextEpisode, nextEpisodeLabel, backToSeries, toggleFullscreen)
        return
    }
    PlayerChrome(
        title, detail, sourceLabel, status, tracks, ready, reconnecting, fullscreen, error,
        back = close, fullscreenToggle = toggleFullscreen,
        pause = { if (handle != 0L) NativeProof.control(handle, 0) },
        skip = { if (handle != 0L) NativeProof.control(handle, if (it) 2 else 1) },
        seek = { if (handle != 0L) NativeProof.seek(handle, it) },
        selectTrack = { subtitle, id -> if (handle != 0L) NativeProof.selectTrack(handle, subtitle, id) },
        sources = sources,
        nextEpisode = nextEpisode, nextEpisodeLabel = nextEpisodeLabel,
        episodes = episodes, progressNotice = progressNotice,
        workLogo = workLogo, episodeContext = episodeContext, summary = summary, openingArtwork = openingArtwork,
        volume = volume, changeVolume = { changePreferences(preferences.copy(volume = it)) },
        speed = speed, changeSpeed = { changePreferences(preferences.copy(speed = it)) },
        captionStyle = captions, changeCaptionStyle = {
            captionDelay = it.delayMs
            changePreferences(preferences.copy(captionSize = it.size, yellowCaptions = false, boldCaptions = it.bold,
                captionColor = it.color.takeUnless { color -> color == CaptionColor.White }, captionTextOpacity = it.textOpacity,
                captionBackground = it.background, captionBackgroundOpacity = it.backgroundOpacity,
                captionPosition = it.position, captionOutline = it.outline))
        },
        videoInfo = videoInfo?.let { "⁦$it⁩" },
        subtitleSources = {
            DesktopSubtitleSources(subtitleContext, ready, pendingSubtitle != null, ::applySubtitle)
            subtitleNotice?.let { Status(it.message, error = true) }
        },
        // Chrome visibility must not change authored cue geometry.
        controlsVisible = {},
    ) {
        Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }) {
            bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        }
    }
}

@Composable
private fun PlaybackEndScreen(
    frame: ImageBitmap?, nextEpisode: (() -> Unit)?, nextLabel: String, backToSeries: () -> Unit, toggleFullscreen: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.Escape -> backToSeries()
            Key.F11 -> toggleFullscreen()
            else -> return@onPreviewKeyEvent false
        }
        true
    }, contentAlignment = Alignment.Center) {
        frame?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .7f)))
        DesignPanel(Modifier.padding(16.dp).widthIn(max = 440.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("انتهت الحلقة", style = MaterialTheme.typography.headlineSmall)
                if (nextEpisode != null) Text(nextLabel, style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (nextEpisode != null) DesignAction("شغّل التالية", nextEpisode, Modifier.focusRequester(focus),
                        icon = ViewerGlyph.Play)
                    DesignAction("العودة إلى المسلسل", backToSeries,
                        modifier = if (nextEpisode == null) Modifier.focusRequester(focus) else Modifier,
                        tone = ActionTone.Secondary, icon = ViewerGlyph.Back)
                }
            }
        }
    }
    LaunchedEffect(nextEpisode != null) { focus.requestFocus() }
}

internal fun playerTracks(handle: Long): List<PlayerTrack> = NativeProof.tracks(handle).orEmpty().mapNotNull { track ->
    val parts = track?.split(":", limit = 6) ?: return@mapNotNull null
    val id = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
    if (parts.size !in 4..6) return@mapNotNull null
    PlayerTrack(parts[0] == "s", id, parts[2], parts[3] == "1", parts.getOrElse(4) { "" }, parts.getOrNull(5) == "1")
}

internal fun playerStatus(handle: Long): PlayerStatus = NativeProof.status(handle).let {
    PlayerStatus(it[0].toFiniteTime(), it[1].toFiniteTime(), it[2] != 0.0, it[3].toFiniteTime(), it[4] != 0.0,
        ended = it.getOrElse(5) { 0.0 } != 0.0)
}

private fun Double.toFiniteTime(): Double = if (isFinite() && this >= 0) this else 0.0

internal fun desktopSoftwareFrameSize(viewport: IntSize): IntSize {
    val (width, height) = viewport
    if (width < 16 || height <= 0) return IntSize(640, 360)
    // Bound the CPU copy path to at most 1080p worth of pixels, including tall and ultrawide displays.
    val scale = minOf(1.0, 1920.0 / width, 1920.0 / height, sqrt(1920.0 * 1080 / (width.toDouble() * height)))
    return IntSize(((width * scale).toInt() / 16 * 16).coerceAtLeast(16), (height * scale).toInt().coerceAtLeast(1))
}

internal fun pollFrame(handle: Long, source: DesktopMediaSource, width: Int = 640, height: Int = 360): ByteArray? {
    try {
        return NativeProof.frameSized(handle, width, height).also {
            source.error?.let { reason -> throw ViewerException(reason) }
        }
    } catch (failure: Exception) {
        throw source.error?.let(::ViewerException) ?: failure
    }
}
