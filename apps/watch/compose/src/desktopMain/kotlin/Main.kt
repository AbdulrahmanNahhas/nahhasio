@file:JvmName("Nahhasio")

package io.nahhasio.client

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import io.nahhasio.client.ui.rememberDesktopTypography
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
import java.awt.Dialog
import java.awt.KeyboardFocusManager
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    if (args.firstOrNull() == "--import-legacy-connections") {
        if (args.size != 2) {
            System.err.println("Usage: --import-legacy-connections PATH_TO_CONNECTIONS_JSON")
            exitProcess(2)
        }
        try {
            val result = runBlocking {
                importLegacyConnections(Path.of(args[1]), DesktopLibraryStore(desktopLibraryDirectory()))
            }
            println("Connections: ${result.added} imported, ${result.existing} already enrolled, ${result.unverified} without a verified server ID.")
        } catch (_: Exception) {
            // JSON/SSL exceptions may include file contents. Never print those details.
            System.err.println("Could not import legacy connections; the existing enrollment was kept.")
            exitProcess(1)
        }
        return
    }
    when (args.singleOrNull()) {
        "--playback-proof-smoke" -> runPlaybackProof()
        "--component-preview", "--review-catalog" ->
            error("Synthetic visual previews were removed; use nahhasio-compose-local.")
        "--local-catalog" -> runClient(SavedLibrary(
            "http://127.0.0.1:23103", "مكتبة التطوير المحلية", "97900000-0000-4000-8000-000000000001",
        ))
        else -> runClient()
    }
}

private fun runClient(reviewLibrary: SavedLibrary? = null) = application {
    var windowViewer by remember { mutableStateOf<ViewerViewModel?>(null) }
    var windowConnection by remember { mutableStateOf<ConnectionViewModel?>(null) }
    var studioVisible by remember { mutableStateOf(false) }
    var local by remember { mutableStateOf<DesktopPlayback.Local?>(null) }
    val brand = remember {
        ViewerViewModel::class.java.getResourceAsStream("/brand/nahhasio.png")?.use {
            decodeDesktopImage(it.readAllBytes())
        }
    }
    val windowIcon = remember(brand) { brand?.let { BitmapPainter(it) } }
    val placement = rememberWindowState(
        width = if (reviewLibrary == null) 820.dp else 1100.dp,
        height = if (reviewLibrary == null) 560.dp else 720.dp,
    )
    var windowed by remember { mutableStateOf(WindowPlacement.Floating) }
    val currentPlacement = placement.placement
    SideEffect { if (currentPlacement != WindowPlacement.Fullscreen) windowed = currentPlacement }
    Window(
        onCloseRequest = ::exitApplication,
        title = "نحاسيو",
        icon = windowIcon,
        state = placement,
        onKeyEvent = {
            val viewer = windowViewer
            if (it.key == Key.Escape && it.type == KeyEventType.KeyDown && placement.placement == WindowPlacement.Fullscreen) {
                placement.placement = windowed
                true
            } else if (it.key == Key.Escape && it.type == KeyEventType.KeyDown && local != null) {
                local = null
                true
            } else if (it.key == Key.Escape && it.type == KeyEventType.KeyDown &&
                (viewer?.state?.value?.library == null || viewer.state.value.choosingLibrary)
            ) {
                windowConnection?.navigateBack(
                    viewer?.takeIf { it.state.value.choosingLibrary }?.let { it::cancelLibraryChange },
                ) ?: false
            } else if (!studioVisible && it.key == Key.Escape && it.type == KeyEventType.KeyDown && viewer?.state?.value?.canGoBack == true) {
                viewer.back()
                true
            } else {
                false
            }
        },
    ) {
        val viewer = viewModel {
            ViewerViewModel(::openDesktopHttpClient,
                rememberedSessions = DesktopKeyring.available().takeIf { reviewLibrary == null },
                installationId = if (reviewLibrary == null) ::desktopInstallationId else null,
                offlineLibrary = DesktopOfflineLibrary(desktopDeviceDirectory().resolve("saved-v1")),
                deviceDownloadStore = DesktopDeviceDownloads(desktopDeviceDirectory().resolve("downloads-v1")),
            ).apply { reviewLibrary?.let(::openLibrary) }
        }
        val state by viewer.state.collectAsState()
        val connection = viewModel {
            ConnectionViewModel(::serverOrigin, ::probeDesktopServer, DesktopLibraryStore(desktopLibraryDirectory()))
        }
        val enrollment by connection.state.collectAsState()
        var checkedStartupAccount by remember { mutableStateOf(false) }
        LaunchedEffect(enrollment, state.library, local) {
            if (checkedStartupAccount || state.library != null || local != null || enrollment.busy) return@LaunchedEffect
            val libraries = enrollment.libraries ?: return@LaunchedEffect
            if (enrollment.adding || enrollment.storageError) return@LaunchedEffect
            val selected = libraries.servers.firstOrNull { it.origin == libraries.selected }
            if (selected != null && enrollment.result !is ProbeResult.IdentityChanged) {
                viewer.openRememberedLibrary(selected)
            }
            checkedStartupAccount = true
        }
        SideEffect {
            windowViewer = viewer
            windowConnection = connection
        }
        val preferences = remember { FileDevicePreferences(desktopLibraryDirectory().resolve("preferences-v1")) }
        DeviceAppTheme(rememberDesktopTypography(), state, preferences, desktopScale = true) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxSize()) {
                    val localPlayback = local
                    if (localPlayback != null) {
                        PlayerWithFullscreen(localPlayback, { local = null }, placement,
                            title = localPlayback.path.fileName.toString())
                    } else if (state.library == null || state.choosingLibrary) {
                        ConnectionScreen(
                            connection,
                            onReturnToLogin = (viewer::cancelLibraryChange).takeIf { state.choosingLibrary },
                            onOpenVideo = if (desktopPlayerAvailable && !state.choosingLibrary) {
                                {
                                    val dialog = FileDialog(window, "فتح فيديو", FileDialog.LOAD)
                                    try {
                                        dialog.isVisible = true
                                        dialog.files.firstOrNull()?.let { local = DesktopPlayback.Local(it.toPath()) }
                                    } finally {
                                        dialog.dispose()
                                    }
                                }
                            } else null,
                            onContinue = viewer::openLibrary,
                        )
                    } else {
                        val scope = rememberCoroutineScope()
                        ViewerScreen(
                            state, viewer, brand, ::decodeDesktopImage,
                            onStudioVisibility = { studioVisible = it },
                            pickVideo = { complete ->
                                val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                                val dialog = if (owner is Dialog) FileDialog(owner, "اختر ملف فيديو", FileDialog.LOAD)
                                    else FileDialog(window, "اختر ملف فيديو", FileDialog.LOAD)
                                val file = try { dialog.isVisible = true; dialog.files.firstOrNull() }
                                finally { dialog.dispose() }
                                complete(file?.toPath()?.let(::desktopVideoSource))
                            },
                            pickArtwork = { complete ->
                                val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                                val picker = if (owner is Dialog) FileDialog(owner, "اختر صورة", FileDialog.LOAD)
                                    else FileDialog(window, "اختر صورة", FileDialog.LOAD)
                                val file = try { picker.isVisible = true; picker.files.firstOrNull() }
                                    finally { picker.dispose() }
                                if (file == null) complete(Result.success(null))
                                else scope.launch {
                                    complete(withContext(Dispatchers.IO) {
                                        try {
                                            val upload = file.inputStream().use { readStudioUpload(file.name, it) }
                                            Result.success(StudioDraft.Upload(upload, decodeStudioDesktopImage(upload.bytes)
                                                ?: error("تعذّرت معاينة الصورة، أو أن أبعادها تتجاوز الحد المدعوم.")))
                                        }
                                        catch (error: IllegalStateException) { Result.failure(error) }
                                        catch (_: IOException) { Result.failure(IllegalStateException("تعذّرت قراءة الملف.")) }
                                    })
                                }
                            },
                            player = if (desktopPlayerAvailable) {
                                { remote, initialPosition, reportPosition, close ->
                                    val playback = remember(remote) { DesktopPlayback.Remote(remote) }
                                    val picker = state.torrent
                                    val sourceLabel = if (remote.isDevice) "تنزيلات الجهاز" else if (remote.isTorrent) {
                                        val choice = picker?.choices?.sources?.firstOrNull { it.id == picker.selectedId }
                                        listOfNotNull(state.playbackProvider ?: "تورنت",
                                            choice?.resolution?.let { "${it}p" }, "HDR".takeIf { choice?.hdr == true })
                                            .joinToString(" · ")
                                    } else "مكتبة المنزل"
                                    val detail = state.work?.detail
                                    val workLogo by rememberCatalogBitmap(detail?.logo, 640, viewer, ::decodeDesktopImage)
                                    val next = state.work?.nextPlaybackEpisode(state.deviceDownloads.orEmpty())
                                    PlayerWithFullscreen(
                                        playback, close, placement, initialPosition, reportPosition,
                                        title = state.work?.detail?.let {
                                            it.titleAr?.takeIf(String::isNotBlank) ?: it.canonicalTitle
                                        } ?: state.activeDeviceDownload?.title ?: "نحاسيو",
                                        detail = state.work?.episode?.let {
                                            it.title?.takeIf(String::isNotBlank)
                                        },
                                        sourceLabel = sourceLabel,
                                        sources = if (detail != null && detail.playbackPolicy?.value != "files-only") PlayerSources(
                                            label = sourceLabel,
                                            choices = picker?.choices?.sources.orEmpty(),
                                            selectedId = picker?.selectedId?.takeIf { remote.isTorrent },
                                            busy = state.busy,
                                            error = state.error?.message,
                                            partial = picker?.choices?.partial == true,
                                            load = viewer::loadPlayerSources,
                                            play = viewer::selectPlayerSource,
                                            retry = if (remote.isTorrent && picker?.selectedId != null) viewer::retryPlayerSource else null,
                                            playLinked = state.work?.let { route ->
                                                val part = route.detail?.installments?.firstOrNull { it.id == route.installmentId }
                                                if ((remote.isTorrent || remote.isDevice) && (route.episode?.hasMediaFile ?: part?.hasMediaFile) == true) {
                                                    viewer::selectLinkedPlayerSource
                                                } else null
                                            },
                                        ) else null,
                                        episodes = playerEpisodes(state.work, viewer, ::decodeDesktopImage),
                                        progressNotice = state.progressNotice?.message,
                                        workLogo = workLogo,
                                        episodeContext = state.work?.episode?.let { episodeLabel(it.number) },
                                        summary = state.work?.episode?.summary?.takeIf(String::isNotBlank),
                                        openingArtwork = { modifier ->
                                            val art = state.work?.episode?.still ?: state.work?.detail?.banner
                                            if (art != null) CatalogArtwork(art, 1280, modifier, viewer, ::decodeDesktopImage)
                                        },
                                        nextEpisode = next?.let { viewer::nextEpisode },
                                        backToSeries = state.work?.episode?.let { viewer::backToSeries },
                                        nextEpisodeLabel = watchLabel(
                                            if (next != null && next.first != state.work?.installmentId) WatchIntent.NewSeason else WatchIntent.NextEpisode,
                                            next?.second?.number, hasFile = true,
                                        ) + (next?.second?.title?.takeIf(String::isNotBlank)?.let { " · ⁨$it⁩" } ?: ""),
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

@Composable
private fun PlayerWithFullscreen(
    playback: DesktopPlayback,
    close: () -> Unit,
    window: WindowState,
    initialPosition: Double = 0.0,
    reportPosition: (Double, Double) -> Unit = { _, _ -> },
    title: String = "نحاسيو",
    detail: String? = null,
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
) {
    val original = remember { window.placement }
    DisposableEffect(window) { onDispose { window.placement = original } }
    DesktopPlayer(
        playback, close, initialPosition, reportPosition, title, detail,
        fullscreen = window.placement == WindowPlacement.Fullscreen,
        sourceLabel = sourceLabel, sources = sources, nextEpisode = nextEpisode, nextEpisodeLabel = nextEpisodeLabel,
        episodes = episodes, progressNotice = progressNotice, backToSeries = backToSeries,
        workLogo = workLogo, episodeContext = episodeContext, summary = summary, openingArtwork = openingArtwork,
    ) {
        window.placement = when {
            window.placement != WindowPlacement.Fullscreen -> WindowPlacement.Fullscreen
            original != WindowPlacement.Fullscreen -> original
            else -> WindowPlacement.Floating
        }
    }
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

private fun decodeStudioDesktopImage(bytes: ByteArray): ImageBitmap? = runCatching {
    val (width, height) = Data.makeFromBytes(bytes).use { data ->
        Codec.makeFromData(data).use { codec -> codec.imageInfo.let { it.width to it.height } }
    }
    require(width > 0 && height > 0 && width.toLong() * height <= 24_000_000)
    val scale = minOf(1f, 960f / maxOf(width, height))
    val w = (width * scale).toInt().coerceAtLeast(1)
    val h = (height * scale).toInt().coerceAtLeast(1)
    Image.makeFromEncoded(bytes).use { image ->
        org.jetbrains.skia.Surface.makeRasterN32Premul(w, h).use { surface ->
            surface.canvas.scale(w.toFloat() / width, h.toFloat() / height)
            surface.canvas.drawImage(image, 0f, 0f)
            surface.makeImageSnapshot().use { it.toComposeImageBitmap() }
        }
    }
}.getOrNull()

private fun desktopVideoSource(path: Path): DesktopVideoSource {
    val size = runCatching { Files.size(path) }.getOrDefault(0)
    return DesktopVideoSource(path.fileName.toString(), size, {
        withContext(Dispatchers.IO) {
            if (!Files.isRegularFile(path) || size !in 1..(100L * 1024 * 1024 * 1024)) error("اختر ملف فيديو صالحًا بحجم لا يتجاوز 100 GiB.")
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                Files.newInputStream(path).use { stream ->
                    val buffer = ByteArray(1024 * 1024)
                    while (true) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val count = stream.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                }
                if (Files.size(path) != size) error("تغيّر الملف بعد اختياره.")
                HexFormat.of().formatHex(digest.digest())
            } catch (_: IOException) {
                error("تعذّرت قراءة الملف المختار.")
            }
        }
    }, { offset, count ->
        withContext(Dispatchers.IO) {
            try {
                RandomAccessFile(path.toFile(), "r").use { file ->
                    if (file.length() != size) error("تغيّر الملف بعد اختياره.")
                    file.seek(offset)
                    ByteArray(count).also { file.readFully(it) }
                }
            } catch (_: IOException) {
                error("تعذّرت قراءة الملف المختار.")
            }
        }
    })
}
