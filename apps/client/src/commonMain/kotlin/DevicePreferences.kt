package io.nahhasio.client

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.FontFamily
import io.nahhasio.client.ui.NahhasioTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
internal data class PlaybackPreferences(
    val volume: Float = 1f,
    val speed: Double = 1.0,
    val captionSize: Int = 48,
    val yellowCaptions: Boolean = false,
    val boldCaptions: Boolean = false,
    val captionColor: CaptionColor? = null,
    val captionTextOpacity: Int = 100,
    val captionBackground: CaptionColor = CaptionColor.Black,
    val captionBackgroundOpacity: Int = 0,
    val captionPosition: Int = 100,
    val captionOutline: Int = 3,
) {
    fun validated() = copy(
        volume = if (volume.isFinite()) volume.coerceIn(0f, 1f) else 1f,
        speed = if (speed.isFinite()) speed.coerceIn(.25, 2.0) else 1.0,
        captionSize = captionSize.coerceIn(24, 80),
        captionTextOpacity = captionTextOpacity.coerceIn(10, 100),
        captionBackgroundOpacity = captionBackgroundOpacity.coerceIn(0, 100),
        captionPosition = captionPosition.coerceIn(0, 100),
        captionOutline = captionOutline.coerceIn(0, 8),
    )
}

internal interface DevicePreferencesStore {
    suspend fun read(key: String): String?
    suspend fun write(key: String, value: String)
}

internal val LocalDevicePreferences = staticCompositionLocalOf<DevicePreferencesStore?> { null }
internal val desktopUiScales = listOf(100, 125, 150, 175, 200)
internal val LocalUiScale = staticCompositionLocalOf<Pair<Int, (Int) -> Unit>?> { null }

internal val LocalPlaybackPreferences = staticCompositionLocalOf<Pair<PlaybackPreferences, (PlaybackPreferences) -> Unit>> {
    PlaybackPreferences() to {}
}

@Composable
internal fun DeviceAppTheme(
    family: FontFamily, state: ViewerState, store: DevicePreferencesStore,
    desktopScale: Boolean = false, content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalDevicePreferences provides store) {
        val scope = settingsKey(state.library, state.viewerAccountId) ?: "local"
        val (value, change) = rememberDevicePreference("playback-$scope", PlaybackPreferences(), PlaybackPreferences.serializer())
        CompositionLocalProvider(LocalPlaybackPreferences provides (value.validated() to change)) {
            if (desktopScale) {
                val (savedScale, setScale) = rememberDevicePreference("ui-scale", 0, Int.serializer())
                val scale = savedScale.takeIf { it in desktopUiScales } ?: 0
                val density = LocalDensity.current
                // Automatic follows the desktop density; window size only changes layout.
                val effectiveScale = if (scale == 0) 100 else scale
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density * (effectiveScale / 100f), density.fontScale),
                    LocalUiScale provides (scale to setScale),
                ) {
                    NahhasioTheme(family, content)
                }
            } else {
                NahhasioTheme(family, content)
            }
        }
    }
}

@Composable
internal fun <T> rememberDevicePreference(key: String?, default: T, serializer: KSerializer<T>): Pair<T, (T) -> Unit> {
    val store = LocalDevicePreferences.current
    var value by remember(store, key) { mutableStateOf(default) }
    val changes = remember(store, key) { Channel<T>(Channel.CONFLATED) }
    LaunchedEffect(store, key) {
        if (store == null || key == null) return@LaunchedEffect
        val saved = preferenceIo { store.read(key)?.let { Json.decodeFromString(serializer, it) } }
        val initialChange = changes.tryReceive()
        if (initialChange.isSuccess) {
            preferenceIo { store.write(key, Json.encodeToString(serializer, initialChange.getOrThrow())) }
        } else if (saved != null) {
            value = saved
        }
        for (next in changes) preferenceIo { store.write(key, Json.encodeToString(serializer, next)) }
    }
    return value to { next ->
        value = next
        if (store != null && key != null) changes.trySend(next)
    }
}

private suspend fun <T> preferenceIo(operation: suspend () -> T): T? = try {
    operation()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

internal fun settingsKey(library: SavedLibrary?, accountId: String?): String? {
    val server = library?.serverId?.takeIf(::isServerId) ?: return null
    val account = accountId?.takeIf(::isServerId) ?: return null
    return "${server.lowercase()}-${account.lowercase()}"
}
