package io.nahhasio.client

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.viewmodel.compose.viewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Entry point of the Android app host. The server session is memory-only, as on Linux. */
@Composable
fun NahhasioAndroidApp() {
    val context = LocalContext.current.applicationContext
    val viewer = viewModel { ViewerViewModel(::openAndroidClient) }
    val connection = viewModel {
        ConnectionViewModel(::serverOrigin, ::probeAndroidServer, AndroidLibraryStore(context))
    }
    val state by viewer.state.collectAsState()
    val brand = remember(context) {
        context.assets.open("brand/nahhasio.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
    }
    val family = remember(context) {
        FontFamily(Typeface.createFromAsset(context.assets, "fonts/IBMPlexSansArabic-Regular.ttf"))
    }
    BackHandler(enabled = state.work != null, onBack = viewer::back)
    NahhasioTheme(family) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = MaterialTheme.colorScheme.background) {
            if (state.library == null) {
                ConnectionScreen(connection) { viewer.openLibrary(it) }
            } else {
                ViewerScreen(state, viewer, brand, ::androidImage, player = null)
            }
        }
    }
}

private suspend fun openAndroidClient(origin: String, trust: HomeCertificate?): HttpClient {
    val context = requireJvmTrust(origin, trust)
    return HttpClient(Android) {
        followRedirects = false
        engine {
            if (context != null) sslManager = { it.sslSocketFactory = context.socketFactory }
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 10_000
        }
    }
}

private suspend fun probeAndroidServer(origin: String, trust: HomeCertificate?) =
    probeJvmServer(origin, trust, ::openAndroidClient)

private fun androidImage(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..2048 || bounds.outHeight !in 1..2048) return null
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}

private class AndroidLibraryStore(context: Context) : LibraryStore {
    // Server addresses and verified CA material only; do not put account tokens here.
    private val preferences = context.getSharedPreferences("libraries", Context.MODE_PRIVATE)

    override suspend fun load(): Libraries = withContext(Dispatchers.IO) { read() }

    override suspend fun save(previous: Libraries, next: Libraries) = withContext(Dispatchers.IO) {
        synchronized(preferences) {
            check(read() == previous)
            check(preferences.edit().putString("libraries-v1", encodeLibraries(next)).commit())
        }
    }

    private fun read(): Libraries = preferences.getString("libraries-v1", null)?.let(::decodeLibraries) ?: Libraries()
}
