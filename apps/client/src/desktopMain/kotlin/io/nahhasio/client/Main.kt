package io.nahhasio.client

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.lifecycle.viewmodel.compose.viewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.HttpTimeout
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "نحاسيو",
        state = rememberWindowState(width = 820.dp, height = 560.dp),
    ) {
        val client = remember {
            HttpClient(Java) {
                followRedirects = false
                install(HttpTimeout) {
                    connectTimeoutMillis = 5_000
                    requestTimeoutMillis = 10_000
                }
            }
        }
        DisposableEffect(client) {
            onDispose { client.close() }
        }
        val connection = viewModel { ConnectionViewModel(::serverOrigin, ServerProbe(client)) }
        ConnectionScreen(connection)
    }
}

internal fun serverOrigin(value: String): String? {
    val uri = try {
        URI(value.trim())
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

    val port = if (uri.port == -1) "" else ":${uri.port}"
    return "$scheme://$host$port"
}
