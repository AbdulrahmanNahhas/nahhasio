package io.nahhasio.client

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.lifecycle.viewmodel.compose.viewModel
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import java.awt.FileDialog
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

fun main(args: Array<String>) {
    when (args.singleOrNull()) {
        "--playback-proof-smoke" -> runPlaybackProof()
        else -> runClient()
    }
}

private fun runClient() = application {
    var windowViewer by remember { mutableStateOf<ViewerViewModel?>(null) }
    var local by remember { mutableStateOf<DesktopPlayback.Local?>(null) }
    val placement = rememberWindowState(width = 820.dp, height = 560.dp)
    Window(
        onCloseRequest = ::exitApplication,
        title = "نحاسيو",
        state = placement,
        onPreviewKeyEvent = {
            val viewer = windowViewer
            if (it.key == Key.Escape && it.type == KeyEventType.KeyDown && local != null) {
                local = null
                true
            } else if (it.key == Key.Escape && it.type == KeyEventType.KeyDown && viewer?.state?.value?.work != null) {
                viewer.back()
                true
            } else {
                false
            }
        },
    ) {
        val viewer = viewModel { ViewerViewModel(::openDesktopHttpClient) }
        val state by viewer.state.collectAsState()
        SideEffect { windowViewer = viewer }
        val connection = viewModel {
            ConnectionViewModel(::serverOrigin, ::probeDesktopServer, DesktopLibraryStore(desktopLibraryDirectory()))
        }
        val typography = remember { desktopTypography() }
        val brand = remember {
            ViewerViewModel::class.java.getResourceAsStream("/brand/nahhasio.png")?.use {
                decodeDesktopImage(it.readAllBytes())
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            MaterialTheme(colorScheme = viewerColors, typography = typography) {
                Surface(color = viewerColors.background, contentColor = viewerColors.onBackground) {
                    Box(Modifier.fillMaxSize()) {
                        val localPlayback = local
                        if (localPlayback != null) {
                            PlayerWithFullscreen(localPlayback, { local = null }, placement)
                        } else if (state.library == null) {
                            ConnectionScreen(connection) { viewer.openLibrary(it) }
                            if (desktopPlayerAvailable) {
                                TextButton(
                                    modifier = Modifier.align(Alignment.TopEnd),
                                    onClick = {
                                        val dialog = FileDialog(window, "فتح فيديو", FileDialog.LOAD)
                                        try {
                                            dialog.isVisible = true
                                            dialog.files.firstOrNull()?.let { local = DesktopPlayback.Local(it.toPath()) }
                                        } finally {
                                            dialog.dispose()
                                        }
                                    },
                                ) { Text("فتح فيديو") }
                            }
                        } else {
                            ViewerScreen(
                                state, viewer, brand, ::decodeDesktopImage,
                                player = if (desktopPlayerAvailable) {
                                    { remote, initialPosition, reportPosition, close ->
                                        val playback = remember(remote) { DesktopPlayback.Remote(remote) }
                                        PlayerWithFullscreen(
                                            playback, close, placement, initialPosition, reportPosition,
                                            retry = if (remote.isTorrent) viewer::reopenTorrentPicker else null,
                                        )
                                    }
                                } else null,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerWithFullscreen(
    playback: DesktopPlayback,
    close: () -> Unit,
    window: WindowState,
    initialPosition: Double = 0.0,
    reportPosition: (Double) -> Unit = {},
    retry: (() -> Unit)? = null,
) {
    val original = remember { window.placement }
    DisposableEffect(window) { onDispose { window.placement = original } }
    DesktopPlayer(playback, close, initialPosition, reportPosition, retry) {
        window.placement = when {
            window.placement != WindowPlacement.Fullscreen -> WindowPlacement.Fullscreen
            original != WindowPlacement.Fullscreen -> original
            else -> WindowPlacement.Floating
        }
    }
}

private val viewerColors = darkColorScheme(
    background = Color(0xFF0A0A0A),
    surface = Color(0xFF171717),
    surfaceVariant = Color(0xFF262626),
    onBackground = Color(0xFFFAFAFA),
    onSurface = Color(0xFFFAFAFA),
    onSurfaceVariant = Color(0xFFA1A1A1),
    primary = Color(0xFFFAFAFA),
    error = Color(0xFFFF6467),
)

private fun desktopTypography(): Typography {
    val family = FontFamily(
        Font("fonts/IBMPlexSansArabic-Regular.ttf", FontWeight.Normal),
        Font("fonts/IBMPlexSansArabic-SemiBold.ttf", FontWeight.SemiBold),
    )
    val defaults = Typography()
    return defaults.copy(
        headlineLarge = defaults.headlineLarge.copy(fontFamily = family, fontWeight = FontWeight.SemiBold),
        headlineMedium = defaults.headlineMedium.copy(fontFamily = family, fontWeight = FontWeight.SemiBold),
        headlineSmall = defaults.headlineSmall.copy(fontFamily = family, fontWeight = FontWeight.SemiBold),
        titleLarge = defaults.titleLarge.copy(fontFamily = family),
        bodyLarge = defaults.bodyLarge.copy(fontFamily = family),
        bodyMedium = defaults.bodyMedium.copy(fontFamily = family),
        bodySmall = defaults.bodySmall.copy(fontFamily = family),
        labelLarge = defaults.labelLarge.copy(fontFamily = family),
    )
}

private fun decodeDesktopImage(bytes: ByteArray): ImageBitmap? = runCatching {
    Data.makeFromBytes(bytes).use { data ->
        Codec.makeFromData(data).use { codec ->
            val info = codec.imageInfo
            require(info.width in 1..2048 && info.height in 1..2048)
        }
    }
    Image.makeFromEncoded(bytes).use { it.toComposeImageBitmap() }
}.getOrNull()

internal fun serverOrigin(value: String): String? {
    val address = value.trim()
    if (address.isEmpty() || address.encodeToByteArray().size > 2048) return null
    val uri = try {
        URI(if ("://" in address) address else "https://$address")
    } catch (_: URISyntaxException) {
        return null
    }
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    val loopback = host in setOf("localhost", "127.0.0.1", "[::1]")
    if (scheme != "https" && !(scheme == "http" && loopback)) return null
    if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
        (uri.rawPath.isNotEmpty() && uri.rawPath != "/") ||
        (uri.port != -1 && uri.port !in 1..65535)
    ) return null

    val defaultPort = if (scheme == "https") 443 else 80
    val port = if (uri.port == -1 || uri.port == defaultPort) "" else ":${uri.port}"
    return "$scheme://$host$port"
}
