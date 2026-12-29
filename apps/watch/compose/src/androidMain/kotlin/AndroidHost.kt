package io.nahhasio.client

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Entry point of the Android app host. The server session is memory-only, as on Linux. */
@Composable
fun NahhasioAndroidApp() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var pendingArtwork by remember { mutableStateOf<((Result<StudioDraft.Upload?>) -> Unit)?>(null) }
    val artworkPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val complete = pendingArtwork ?: return@rememberLauncherForActivityResult
        pendingArtwork = null
        if (uri == null) complete(Result.success(null))
        else scope.launch {
            complete(withContext(Dispatchers.IO) {
                try {
                    val resolver = context.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "artwork"
                    val upload = resolver.openInputStream(uri)?.use { readStudioUpload(name, it) }
                        ?: error("تعذّرت قراءة الملف.")
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(upload.bytes, 0, upload.bytes.size, bounds)
                    check(bounds.outWidth > 0 && bounds.outHeight > 0 &&
                        bounds.outWidth.toLong() * bounds.outHeight <= 24_000_000) {
                        "تعذّرت معاينة الصورة، أو أن أبعادها تتجاوز الحد المدعوم."
                    }
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1440) sample *= 2
                    val preview = BitmapFactory.decodeByteArray(upload.bytes, 0, upload.bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                        ?: error("تعذّرت معاينة الصورة.")
                    Result.success(StudioDraft.Upload(upload, preview))
                } catch (error: IllegalStateException) { Result.failure(error) }
                catch (_: IOException) { Result.failure(IllegalStateException("تعذّرت قراءة الملف.")) }
                catch (_: SecurityException) { Result.failure(IllegalStateException("تعذّر الوصول إلى الملف.")) }
            })
        }
    }
    val viewer = viewModel { ViewerViewModel(::openAndroidClient) }
    val connection = viewModel {
        ConnectionViewModel(::serverOrigin, ::probeAndroidServer, AndroidLibraryStore(context))
    }
    val state by viewer.state.collectAsState()
    val connectionState by connection.state.collectAsState()
    val brand = remember(context) {
        context.assets.open("brand/nahhasio.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
    }
    val family = remember(context) {
        FontFamily(Typeface.createFromAsset(context.assets, "fonts/IBMPlexSansArabic-Regular.ttf"))
    }
    BackHandler(enabled = state.canGoBack, onBack = viewer::back)
    val returnToLogin = (viewer::cancelLibraryChange).takeIf { state.choosingLibrary }
    BackHandler(enabled = state.choosingLibrary || (state.library == null && connectionState.adding)) {
        connection.navigateBack(returnToLogin)
    }
    val preferences = remember(context) { FileDevicePreferences(context.filesDir.toPath().resolve("preferences-v1")) }
    DeviceAppTheme(family, state, preferences) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = MaterialTheme.colorScheme.background) {
            if (state.library == null || state.choosingLibrary) {
                ConnectionScreen(connection, onReturnToLogin = returnToLogin, onContinue = viewer::openLibrary)
            } else {
                ViewerScreen(state, viewer, brand, ::androidImage, player = null, pickArtwork = { complete ->
                    pendingArtwork = complete
                    artworkPicker.launch("image/*")
                })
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
