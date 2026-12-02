package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
import java.util.Locale

internal sealed interface DesktopPlayback {
    class Linked(val playback: LinkedPlayback) : DesktopPlayback
    class Local(val path: Path) : DesktopPlayback
    class TorrentFixture(val video: Path) : DesktopPlayback

    fun open(): DesktopMediaSource = when (this) {
        is Linked -> DesktopMediaSource(playback.file.size, playback.read)
        is TorrentFixture -> openTorrentFixture(video)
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
) {
    init { require(size > 0) }
    private val job = Job()
    private var start = -1L
    private var chunk = ByteArray(0)
    @Volatile var error: ViewerError? = null
        private set

    @Synchronized
    fun read(offset: Long, length: Int): ByteArray? {
        if (!job.isActive || offset < 0 || length !in 1..256 * 1024 || size - length < offset) return null
        return try {
            if (start < 0 || offset < start || offset - start > chunk.size.toLong() - length) {
                chunk = runBlocking(job + Dispatchers.IO) {
                    val count = minOf(256L * 1024, size - offset).toInt()
                    readRange(offset, count).also { check(it.size == count) }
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
internal fun DesktopPlayer(playback: DesktopPlayback, close: () -> Unit, toggleFullscreen: () -> Unit) {
    var bitmap by remember(playback) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(playback) { mutableStateOf<String?>(null) }
    var handle by remember(playback) { mutableStateOf(0L) }
    var status by remember(playback) { mutableStateOf(PlayerStatus()) }
    LaunchedEffect(playback) {
        try {
            withDesktopPlayer(playback) { native, source ->
                handle = native
                try {
                    while (isActive) {
                        val (next, sample) = withContext(Dispatchers.IO) {
                            val image = pollFrame(native, source)?.let(::frameImage)
                            image to playerStatus(native)
                        }
                        status = sample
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
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            if (error != null || bitmap == null) {
                Text(
                    error ?: "جارٍ فتح الفيديو…",
                    Modifier.padding(16.dp),
                    color = if (error == null) Color.White else MaterialTheme.colorScheme.error,
                )
            }
        }
        if (handle != 0L && status.duration > 0) {
            PlaybackTimeline(status) { seconds -> NativeProof.seek(handle, seconds) }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            TextButton(onClick = close) { Text("العودة") }
            TextButton(onClick = { NativeProof.control(handle, 1) }, enabled = handle != 0L) { Text("−10 ث") }
            TextButton(onClick = { NativeProof.control(handle, 0) }, enabled = handle != 0L) {
                Text(if (status.paused) "متابعة" else "إيقاف مؤقت")
            }
            TextButton(onClick = { NativeProof.control(handle, 2) }, enabled = handle != 0L) { Text("+10 ث") }
            TextButton(onClick = toggleFullscreen) { Text("ملء الشاشة") }
        }
    }
}

internal data class PlayerStatus(val position: Double = 0.0, val duration: Double = 0.0, val paused: Boolean = false)

internal fun playerStatus(handle: Long): PlayerStatus = NativeProof.status(handle).let {
    PlayerStatus(it[0].toFiniteTime(), it[1].toFiniteTime(), it[2] != 0.0)
}

private fun Double.toFiniteTime(): Double = if (isFinite() && this >= 0) this else 0.0

@Composable
private fun PlaybackTimeline(status: PlayerStatus, seek: (Double) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val elapsed = drag?.toDouble()?.times(status.duration) ?: status.position
    // Keep media time and the scrub direction chronological in an RTL window.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(playbackTime(elapsed), style = MaterialTheme.typography.labelMedium)
            Slider(
                value = drag ?: (status.position / status.duration).toFloat().coerceIn(0f, 1f),
                onValueChange = { drag = it },
                onValueChangeFinished = {
                    drag?.let { seek(it.toDouble() * status.duration) }
                    drag = null
                },
                modifier = Modifier.weight(1f).semantics { contentDescription = "موضع التشغيل" },
            )
            Text(playbackTime(status.duration), style = MaterialTheme.typography.labelMedium)
        }
    }
}

private fun playbackTime(seconds: Double): String {
    val total = seconds.toLong()
    val hours = total / 3600
    val minutes = total / 60 % 60
    val remainder = total % 60
    return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, remainder)
    else String.format(Locale.ROOT, "%d:%02d", minutes, remainder)
}

internal fun pollFrame(handle: Long, source: DesktopMediaSource): ByteArray? {
    try {
        return NativeProof.frame(handle).also {
            source.error?.let { reason -> throw ViewerException(reason) }
        }
    } catch (failure: Exception) {
        throw source.error?.let(::ViewerException) ?: failure
    }
}
