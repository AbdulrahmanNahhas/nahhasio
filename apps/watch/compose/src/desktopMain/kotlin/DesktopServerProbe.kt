package io.nahhasio.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.HttpTimeout
import javax.net.ssl.SSLContext

internal suspend fun openDesktopHttpClient(origin: String, trust: HomeCertificate?): HttpClient =
    desktopHttpClient(requireJvmTrust(origin, trust))

internal suspend fun probeDesktopServer(origin: String, trust: HomeCertificate?) =
    probeJvmServer(origin, trust, ::openDesktopHttpClient)

internal fun desktopHttpClient(context: SSLContext? = null) = HttpClient(Java) {
    followRedirects = false
    if (context != null) engine {
        config { sslContext(context) }
    }
    install(HttpTimeout) {
        connectTimeoutMillis = 5_000
        requestTimeoutMillis = 10_000
    }
}
