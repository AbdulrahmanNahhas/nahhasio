package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.ImageInfo
import java.nio.file.Files
import java.nio.file.Path

internal object NativeProof {
    external fun openMedia(source: DesktopMediaSource, size: Long): Long
    external fun frameSized(handle: Long, width: Int, height: Int): ByteArray?
    external fun videoInfo(handle: Long): String?
    // Sample on the same thread of execution as frame(), which drains mpv events.
    external fun status(handle: Long): DoubleArray
    external fun control(handle: Long, action: Int)
    external fun setPlaybackOption(handle: Long, speed: Boolean, value: Double)
    external fun setCaptionStyle(
        handle: Long, size: Int, delayMs: Int, bold: Boolean, rgb: Int, opacity: Int,
        backgroundRgb: Int, backgroundOpacity: Int, position: Int, outline: Int,
    )
    external fun addSubtitle(handle: Long, contents: ByteArray): Boolean
    external fun takeSubtitleResult(handle: Long): Int
    external fun seek(handle: Long, seconds: Double)
    external fun tracks(handle: Long): Array<String?>?
    external fun selectTrack(handle: Long, subtitle: Boolean, id: Int)
    external fun close(handle: Long)
}

internal fun frameImage(pixels: ByteArray, width: Int = 640, height: Int = 360): ImageBitmap =
    SkiaImage.makeRaster(ImageInfo(width, height, ColorType.RGB_888X, ColorAlphaType.OPAQUE), pixels, width * 4)
        .use { it.toComposeImageBitmap() }

private data class ProofFrame(val image: ImageBitmap, val signature: Int)

private class DrawnFrames {
    var changed = 0
        private set
    private var lastSignature: Int? = null

    fun record(signature: Int) {
        if (signature == lastSignature) return
        lastSignature = signature
        changed++
    }
}

internal fun runPlaybackProof() {
    val fixture = Path.of(checkNotNull(System.getenv("NAHHASIO_COMPOSE_PROOF_VIDEO"))).toRealPath()
    require(Files.isRegularFile(fixture)) { "Playback proof requires a generated regular file" }
    check(desktopPlayerAvailable) { "Playback proof requires the libmpv adapter" }
    val playback = DesktopPlayback.Local(fixture)
    var passed = false
    var failure: String? = null
    application(exitProcessOnExit = false) {
        val windowState = rememberWindowState(width = 820.dp, height = 560.dp)
        var proofWindow by remember { mutableStateOf<ComposeWindow?>(null) }
        var frame by remember { mutableStateOf<ProofFrame?>(null) }
        var failed by remember { mutableStateOf(false) }
        var playbackJob by remember { mutableStateOf<Job?>(null) }
        val drawn = remember { DrawnFrames() }
        LaunchedEffect(playback) {
            playbackJob = currentCoroutineContext()[Job]
            try {
                withDesktopPlayer(playback) { native, source ->
                    while (isActive) {
                        val next = withContext(Dispatchers.IO) {
                            pollFrame(native, source)?.let { pixels ->
                                // mpv's fourth RGB0 byte is padding, not image information.
                                var signature = 0
                                for (offset in pixels.indices step 68) {
                                    for (channel in 0..2) {
                                        signature = 31 * signature + pixels[offset + channel]
                                    }
                                }
                                ProofFrame(frameImage(pixels), signature)
                            }
                        }
                        if (next != null) frame = next
                        delay(8)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failure = error.message ?: "Native player error"
                failed = true
                System.err.println("compose-playback-proof: $failure")
                exitApplication()
            }
        }
        Window(
            onCloseRequest = ::exitApplication,
            state = windowState,
            title = "نحاسيو · اختبار المشغّل",
            onPreviewKeyEvent = { event ->
                val activeWindow = proofWindow
                if (activeWindow == null || event.type != KeyEventType.KeyDown) false
                else when (event.key) {
                    Key.F11 -> {
                        activeWindow.placement = if (activeWindow.placement == WindowPlacement.Fullscreen) {
                            WindowPlacement.Floating
                        } else WindowPlacement.Fullscreen
                        true
                    }
                    Key.Escape -> {
                        if (activeWindow.placement == WindowPlacement.Fullscreen) {
                            activeWindow.placement = WindowPlacement.Floating
                        } else exitApplication()
                        true
                    }
                    else -> false
                }
            },
        ) {
            SideEffect { proofWindow = window }
            LaunchedEffect(Unit) {
                println("compose-playback-proof: toolkit=" + java.awt.Toolkit.getDefaultToolkit().javaClass.name)
                try {
                    withTimeout(15_000) {
                        for (fullscreen in listOf(false, true, false)) {
                            window.placement = if (fullscreen) WindowPlacement.Fullscreen else WindowPlacement.Floating
                            while ((window.placement == WindowPlacement.Fullscreen) != fullscreen) delay(25)
                            val before = drawn.changed
                            while (drawn.changed < before + 3) delay(25)
                            println("compose-playback-proof: ${window.placement} drew at least 3 distinct frames")
                        }
                        checkNotNull(playbackJob).cancelAndJoin()
                        check(failure == null) { failure ?: "Playback cleanup failed" }
                        println("compose-playback-proof: player and input closed")
                    }
                    passed = true
                } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
                    failure = "Window reported ${window.placement} with ${drawn.changed} RGB frame changes before timeout"
                } finally {
                    exitApplication()
                }
            }
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                val current = frame
                if (current != null) {
                    Image(
                        bitmap = current.image,
                        contentDescription = "فيديو اختبار المشغّل",
                        modifier = Modifier.fillMaxSize().drawWithContent {
                            drawContent()
                            drawn.record(current.signature)
                        },
                    )
                } else {
                    Text(if (failed) "تعذّر فتح فيديو الاختبار." else "جارٍ فتح فيديو الاختبار…", color = Color.White)
                }
            }
        }
    }
    check(passed) { failure ?: "Playback proof stopped before it completed" }
}
