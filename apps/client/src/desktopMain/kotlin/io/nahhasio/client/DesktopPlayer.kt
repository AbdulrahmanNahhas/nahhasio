package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

internal sealed interface DesktopPlayback {
    class Linked(val playback: LinkedPlayback) : DesktopPlayback
    class Local(val path: Path) : DesktopPlayback

    fun open(): DesktopMediaSource = when (this) {
        is Linked -> DesktopMediaSource(playback.file.size, playback.read)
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

    fun cancel() { job.cancel() }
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

@Composable
internal fun DesktopPlayer(playback: DesktopPlayback, close: () -> Unit, toggleFullscreen: () -> Unit) {
    var bitmap by remember(playback) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(playback) { mutableStateOf<String?>(null) }
    var handle by remember(playback) { mutableStateOf(0L) }
    LaunchedEffect(playback) {
        var source: DesktopMediaSource? = null
        var native = 0L
        try {
            withContext(Dispatchers.IO) {
                val input = playback.open()
                source = input
                native = NativeProof.openLinked(input, input.size)
            }
            handle = native
            while (isActive) {
                val next = withContext(Dispatchers.IO) { NativeProof.frame(native)?.let(::frameImage) }
                if (next != null) bitmap = next
                source?.error?.let { throw ViewerException(it) }
                delay(12)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = (source?.error ?: (failure as? ViewerException)?.reason)?.message
                ?: "تعذّر تشغيل الفيديو."
        } finally {
            handle = 0L
            source?.cancel()
            withContext(NonCancellable + Dispatchers.IO) {
                try {
                    if (native != 0L) NativeProof.close(native)
                } finally {
                    source?.close()
                }
            }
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
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            TextButton(onClick = close) { Text("العودة") }
            TextButton(onClick = { NativeProof.control(handle, 1) }, enabled = handle != 0L) { Text("−10 ث") }
            TextButton(onClick = { NativeProof.control(handle, 0) }, enabled = handle != 0L) { Text("تشغيل / إيقاف مؤقت") }
            TextButton(onClick = { NativeProof.control(handle, 2) }, enabled = handle != 0L) { Text("+10 ث") }
            TextButton(onClick = toggleFullscreen) { Text("ملء الشاشة") }
        }
    }
}
