package io.nahhasio.client

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineDispatcher
import org.jetbrains.skia.BackendRenderTarget
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceColorFormat
import org.jetbrains.skia.SurfaceOrigin
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext

internal object GlWindow {
    external fun run(source: DesktopMediaSource, size: Long, overlay: GlReviewOverlay, seconds: Int, hardware: Boolean): Int
    external fun fullscreen(token: Long)
}

internal fun runGlSurfaceReview() {
    // This process renders Compose through Skia into its native OpenGL window, not AWT.
    System.setProperty("java.awt.headless", "true")
    val path = Path.of(checkNotNull(System.getenv("NAHHASIO_RENDER_REVIEW_VIDEO")))
    val seconds = System.getenv("NAHHASIO_RENDER_REVIEW_SECONDS")?.toIntOrNull() ?: 0
    require(seconds in 0..60)
    check(desktopPlayerAvailable) { "Build and select the desktop native library with the OpenGL window enabled." }
    val source = DesktopPlayback.Local(path).open()
    try {
        check(GlWindow.run(source, source.size, GlReviewOverlay(path.fileName.toString()), seconds,
            System.getenv("NAHHASIO_RENDER_REVIEW_HWDEC") != "no") == 0) { "OpenGL window review failed." }
    } finally {
        source.cancel()
        source.close()
    }
}

/** Diagnostic host adapter. It paints the existing chrome, not a second UI design. */
@OptIn(InternalComposeUiApi::class)
internal class GlReviewOverlay(title: String) {
    private val tasks = ConcurrentLinkedQueue<Runnable>()
    private val dispatcher = object : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.add(block)
        }
    }
    private val frame = FrameRecomposer(dispatcher)
    private val scene = CanvasLayersComposeScene(frame)
    private var context: DirectContext? = null
    private var target: BackendRenderTarget? = null
    private var surface: Surface? = null
    private var framebuffer = 0
    private var dimensions = IntSize.Zero
    private var density = 1f
    private var player: Long = 0
    private var window: Long = 0
    private var sampleAt = 0L
    private var status by mutableStateOf(PlayerStatus())
    private var ready by mutableStateOf(false)
    private var pressed = false

    init {
        val font = FontFamily(
            Font("fonts/IBMPlexSansArabic-Regular.ttf", FontWeight.Normal),
            Font("fonts/IBMPlexSansArabic-SemiBold.ttf", FontWeight.SemiBold),
        )
        scene.setContent {
            NahhasioTheme(font) {
                PlayerChrome(
                    title = title, detail = null, sourceLabel = "فيديو محلي",
                    status = status, tracks = emptyList(), ready = ready,
                    reconnecting = false, fullscreen = false, error = null,
                    back = {}, fullscreenToggle = { GlWindow.fullscreen(window) },
                    pause = { NativeProof.control(player, 0) },
                    skip = { NativeProof.control(player, if (it) 2 else 1) },
                    seek = { NativeProof.seek(player, it) }, selectTrack = { _, _ -> },
                    sources = null, nextEpisode = null, controlsVisible = {},
                    video = {},
                )
            }
        }
    }

    @Suppress("unused") // Invoked by the GTK GL render callback on the window thread.
    fun draw(token: Long, activePlayer: Long, fbo: Int, width: Int, height: Int, scale: Float, time: Long) {
        window = token
        player = activePlayer
        if (time >= sampleAt) {
            status = playerStatus(activePlayer)
            ready = status.duration > 0
            sampleAt = time + 100_000_000L
        }
        val graphics = context ?: DirectContext.makeGL().also { context = it }
        // mpv and Skia share the current GL context, but neither owns the other's GL state.
        graphics.resetGLAll()
        if (surface == null || framebuffer != fbo || dimensions != IntSize(width, height)) {
            surface?.close()
            target?.close()
            framebuffer = fbo
            dimensions = IntSize(width, height)
            val backend = BackendRenderTarget.makeGL(width, height, 0, 8, fbo, 0x8058) // GL_RGBA8
            target = backend
            surface = checkNotNull(Surface.makeFromBackendRenderTarget(
                graphics, backend, SurfaceOrigin.BOTTOM_LEFT, SurfaceColorFormat.RGBA_8888, ColorSpace.sRGB,
            ))
            scene.size = dimensions
        }
        if (density != scale) {
            scene.density = Density(scale)
            density = scale
        }
        val canvas = checkNotNull(surface)
        // Coroutine delays may resume elsewhere, but scene and GL work stay on the host thread.
        for (i in 0 until 128) (tasks.poll() ?: break).run()
        frame.performFrame(time)
        scene.measureAndLayout()
        scene.draw(canvas.canvas.asComposeCanvas())
        graphics.flushAndSubmit(canvas)
    }

    @Suppress("unused") // Invoked by the GTK pointer controllers.
    fun pointer(kind: Int, x: Double, y: Double) {
        if (kind != 0) pressed = kind == 1
        scene.sendPointerEvent(
            eventType = when (kind) {
                1 -> PointerEventType.Press
                2 -> PointerEventType.Release
                else -> PointerEventType.Move
            },
            position = Offset(x.toFloat() * density, y.toFloat() * density),
            buttons = PointerButtons(isPrimaryPressed = pressed),
            button = PointerButton.Primary.takeIf { kind != 0 },
        )
    }

    @Suppress("unused") // Invoked before GTK releases its OpenGL context.
    fun close() {
        scene.close()
        frame.close()
        surface?.close()
        target?.close()
        context?.close()
    }
}
