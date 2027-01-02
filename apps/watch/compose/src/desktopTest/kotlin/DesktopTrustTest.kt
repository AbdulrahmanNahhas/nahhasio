package io.nahhasio.client

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.util.HexFormat
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DesktopTrustTest {
    @Test
    fun requiresTheEnrolledAuthorityAndKeepsHostnameVerification() = runBlocking {
        val directory = createTempDirectory("nahhasio-https-")
        try {
            val (trust, context) = fixture(directory)
            val server = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.httpsConfigurator = HttpsConfigurator(context)
            server.createContext("/api/v1/server/info") { exchange ->
                exchange.use {
                    val body = """
                        {"product":"nahhasio","name":"Fixture","version":"0.2.0","apiVersion":1,
                         "serverId":"00000000-0000-4000-8000-000000000001"}
                        """.trimIndent()
                        .encodeToByteArray()
                    exchange.sendResponseHeaders(200, body.size.toLong())
                    exchange.responseBody.write(body)
                }
            }
            server.start()
            try {
                val origin = "https://localhost:${server.address.port}"
                assertEquals(ProbeResult.CertificateRejected, probeDesktopServer(origin, null))
                assertEquals(ProbeResult.CertificateRejected, probeDesktopServer(origin, trust.copy(fingerprint = "0".repeat(64))))
                assertEquals(ProbeResult.CertificateRejected, probeDesktopServer(origin, trust.copy(certificate = trust.certificate.repeat(2))))
                assertEquals(ProbeResult.CertificateRejected, probeDesktopServer("https://127.0.0.1:${server.address.port}", trust))
                assertEquals("Fixture", assertIs<ProbeResult.Found>(probeDesktopServer(origin, trust)).server.name)
                val store = DesktopLibraryStore(directory.resolve("client"))
                val model = withContext(Dispatchers.Main) {
                    ConnectionViewModel(::serverOrigin, ::probeDesktopServer, store)
                }
                model.awaitIdle()
                withContext(Dispatchers.Main) {
                    model.add()
                    model.changeAddress(origin)
                    model.changeCertificate(trust)
                    model.check()
                }
                assertIs<ProbeResult.Found>(model.awaitIdle().result)
                withContext(Dispatchers.Main) { model.save() }
                assertEquals(origin, model.awaitIdle().libraries?.selected)
                val reopened = withContext(Dispatchers.Main) {
                    ConnectionViewModel(::serverOrigin, ::probeDesktopServer, store)
                }
                assertIs<ProbeResult.Found>(reopened.awaitIdle().result)
                assertEquals(ProbeResult.CertificateRejected, probeDesktopServer(origin, null))
            } finally {
                server.stop(0)
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private fun fixture(directory: Path): Pair<HomeCertificate, SSLContext> {
        val password = "fixture-only"
        fun keytool(vararg args: String) {
            val command = Path.of(System.getProperty("java.home"), "bin", "keytool").toString()
            val process = ProcessBuilder(command, *args, "-storepass", password)
                .directory(directory.toFile()).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            check(process.waitFor() == 0) { output }
        }

        keytool("-genkeypair", "-alias", "root", "-keystore", "root.p12", "-dname", "CN=Nahhasio Test CA",
            "-keyalg", "EC", "-validity", "2", "-ext", "bc=ca:true", "-ext", "ku=keyCertSign")
        keytool("-exportcert", "-rfc", "-alias", "root", "-keystore", "root.p12", "-file", "root.pem")
        keytool("-genkeypair", "-alias", "server", "-keystore", "server.p12", "-dname", "CN=localhost",
            "-keyalg", "EC", "-validity", "2")
        keytool("-certreq", "-alias", "server", "-keystore", "server.p12", "-file", "server.csr")
        keytool("-gencert", "-rfc", "-alias", "root", "-keystore", "root.p12", "-infile", "server.csr",
            "-outfile", "server.pem", "-validity", "2", "-ext", "san=dns:localhost", "-ext", "eku=serverAuth")
        keytool("-importcert", "-noprompt", "-alias", "root", "-keystore", "server.p12", "-file", "root.pem")
        keytool("-importcert", "-alias", "server", "-keystore", "server.p12", "-file", "server.pem")

        val pem = directory.resolve("root.pem")
        val certificate = Files.newInputStream(pem).use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        val fingerprint = HexFormat.ofDelimiter(":").formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.encoded))
        val keys = KeyStore.getInstance("PKCS12").apply {
            Files.newInputStream(directory.resolve("server.p12")).use { load(it, password.toCharArray()) }
        }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keys, password.toCharArray())
        }
        val context = SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) }
        return HomeCertificate(Files.readString(pem), fingerprint) to context
    }
}
