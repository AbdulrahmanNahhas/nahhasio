package io.nahhasio.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.HexFormat
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManagerFactory

internal suspend fun openDesktopHttpClient(origin: String, trust: HomeCertificate?): HttpClient {
    val context = try {
        require(trust == null || origin.startsWith("https://"))
        withContext(Dispatchers.IO) { trust?.let(::homeSslContext) }
    } catch (_: GeneralSecurityException) {
        throw ViewerException(ViewerError.Identity)
    } catch (_: IllegalArgumentException) {
        throw ViewerException(ViewerError.Identity)
    }
    return desktopHttpClient(context)
}

internal suspend fun probeDesktopServer(origin: String, trust: HomeCertificate?): ProbeResult {
    return try {
        openDesktopHttpClient(origin, trust).use { client -> ServerProbe(client).check(origin) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: ViewerException) {
        ProbeResult.CertificateRejected
    } catch (error: Exception) {
        if (generateSequence<Throwable>(error) { it.cause }.take(16).any { it is SSLException }) {
            ProbeResult.CertificateRejected
        } else {
            ProbeResult.Unavailable
        }
    }
}

private fun homeSslContext(trust: HomeCertificate): SSLContext {
    require(trust.certificate.length <= 8192 && trust.fingerprint.length <= 128)
    val pem = trust.certificate.trim()
    val header = "-----BEGIN CERTIFICATE-----"
    val footer = "-----END CERTIFICATE-----"
    require(pem.startsWith(header) && pem.endsWith(footer))
    val encoded = pem.substring(header.length, pem.length - footer.length).filterNot { it.isWhitespace() }
    val der = Base64.getDecoder().decode(encoded)
    val fingerprint = trust.fingerprint.filterNot { it.isWhitespace() || it == ':' }
    val digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(der))
    require(fingerprint.equals(digest, ignoreCase = true))
    val certificate = ByteArrayInputStream(der).use { input ->
        val parsed = CertificateFactory.getInstance("X.509").generateCertificate(input) as X509Certificate
        require(input.available() == 0 && parsed.encoded.contentEquals(der) && parsed.basicConstraints >= 0)
        parsed.checkValidity()
        parsed
    }
    val roots = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null, null)
        setCertificateEntry("home", certificate)
    }
    val managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(roots) }
    return SSLContext.getInstance("TLS").apply { init(null, managers.trustManagers, null) }
}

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
