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

/** One callback source per player. JNI sees bytes and offsets, not credentials or URLs. */
internal class DesktopMediaSource(private val linked: LinkedPlayback) {
    private val job = Job()
    private var start = -1L
    private var chunk = ByteArray(0)
    @Volatile var error: ViewerError? = null
        private set

    @Synchronized
    fun read(offset: Long, length: Int): ByteArray? {
        if (!job.isActive || offset < 0 || length <= 0 || linked.file.size - length < offset) return null
        return try {
            if (start < 0 || offset < start || offset - start > chunk.size.toLong() - length) {
                chunk = runBlocking(job + Dispatchers.IO) {
                    linked.read(offset, minOf(256L * 1024, linked.file.size - offset).toInt())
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
internal fun DesktopLinkedPlayer(linked: LinkedPlayback, close: () -> Unit, toggleFullscreen: () -> Unit) {
    var bitmap by remember(linked) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(linked) { mutableStateOf<String?>(null) }
    var handle by remember(linked) { mutableStateOf(0L) }
    LaunchedEffect(linked) {
        val source = DesktopMediaSource(linked)
        var native = 0L
        try {
            withContext(Dispatchers.IO) { native = NativeProof.openLinked(source, linked.file.size) }
            handle = native
            while (isActive) {
                val next = withContext(Dispatchers.IO) { NativeProof.frame(native)?.let(::frameImage) }
                if (next != null) bitmap = next
                source.error?.let { throw ViewerException(it) }
                delay(12)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = (source.error ?: (failure as? ViewerException)?.reason)?.message
                ?: "تعذّر تشغيل ملف المكتبة."
        } finally {
            handle = 0L
            source.cancel()
            withContext(NonCancellable + Dispatchers.IO) {
                if (native != 0L) NativeProof.close(native)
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
                    error ?: "جارٍ فتح ملف المكتبة…",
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
