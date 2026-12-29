package io.nahhasio.client

import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.URISyntaxException
import java.security.KeyStore
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Locale
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManagerFactory

internal const val maximumLibraryBytes = 96 * 1024

internal fun encodeLibraries(libraries: Libraries): String =
    Json.encodeToString(libraries).also { require(it.encodeToByteArray().size <= maximumLibraryBytes) }

internal fun decodeLibraries(document: String): Libraries {
    require(document.encodeToByteArray().size <= maximumLibraryBytes)
    return validateLibraries(Json.decodeFromString<Libraries>(document))
}

internal fun validateLibraries(saved: Libraries): Libraries {
    require(saved.servers.size <= Libraries.limit && saved.servers.distinctBy { it.origin }.size == saved.servers.size)
    require(saved.selected == null || saved.servers.any { it.origin == saved.selected })
    require(saved.servers.all {
        serverOrigin(it.origin) == it.origin && it.name.isNotBlank() && it.name.length <= 100 &&
            (it.serverId == null || isServerId(it.serverId)) &&
            (it.trust == null || it.origin.startsWith("https://"))
    })
    return saved
}

internal suspend fun requireJvmTrust(origin: String, trust: HomeCertificate?): SSLContext? = try {
    require(trust == null || origin.startsWith("https://"))
    withContext(Dispatchers.IO) { trust?.let(::homeSslContext) }
} catch (_: GeneralSecurityException) {
    throw ViewerException(ViewerError.Identity)
} catch (_: IllegalArgumentException) {
    throw ViewerException(ViewerError.Identity)
}

internal suspend fun probeJvmServer(origin: String, trust: HomeCertificate?, open: suspend (String, HomeCertificate?) -> HttpClient): ProbeResult {
    return try {
        open(origin, trust).use { client -> ServerProbe(client).check(origin) }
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
    val digest = MessageDigest.getInstance("SHA-256").digest(der).joinToString("") { byte ->
        (byte.toInt() and 255).toString(16).padStart(2, '0')
    }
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
