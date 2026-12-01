package io.nahhasio.client

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.lifecycle.viewmodel.compose.viewModel
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

fun main(args: Array<String>) {
    when (args.singleOrNull()) {
        "--playback-proof" -> runPlaybackProof(smoke = false)
        "--playback-proof-smoke" -> runPlaybackProof(smoke = true)
        else -> runClient()
    }
}

private fun runClient() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "نحاسيو",
        state = rememberWindowState(width = 820.dp, height = 560.dp),
    ) {
        val connection = viewModel {
            ConnectionViewModel(::serverOrigin, ::probeDesktopServer, DesktopLibraryStore(desktopLibraryDirectory()))
        }
        ConnectionScreen(connection)
    }
}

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
