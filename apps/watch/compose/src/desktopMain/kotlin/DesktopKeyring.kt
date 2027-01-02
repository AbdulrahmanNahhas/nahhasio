package io.nahhasio.client

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import java.nio.file.Files
import java.nio.file.Path
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.TimeUnit

/** An optional desktop Secret Service binding. Never falls back to a credential file. */
internal class DesktopKeyring private constructor(private val executable: Path) : RememberedSessions {
    override suspend fun list(library: SavedLibrary): List<RememberedSession> =
        keyringLock.withLock { read(library) }

    override suspend fun write(library: SavedLibrary, credential: RememberedSession) {
        require(credential.isValid())
        keyringLock.withLock {
            val accounts = read(library).toMutableList()
            val index = accounts.indexOfFirst { it.accountId.equals(credential.accountId, ignoreCase = true) }
            if (index >= 0) accounts[index] = credential
            else {
                if (accounts.size >= maxSavedAccounts) throw ViewerException(ViewerError.RememberedAccountsFull)
                accounts.add(credential)
            }
            save(library, accounts)
        }
    }

    override suspend fun remove(library: SavedLibrary, accountId: String) {
        keyringLock.withLock {
            val current = read(library)
            val remaining = current.filterNot { it.accountId.equals(accountId, ignoreCase = true) }
            if (remaining.size != current.size) save(library, remaining)
        }
    }

    private suspend fun read(library: SavedLibrary): List<RememberedSession> =
        run("lookup", library)?.let(::decodeDesktopRememberedSessions).orEmpty()

    private suspend fun save(library: SavedLibrary, credentials: List<RememberedSession>) {
        if (credentials.isEmpty()) run("clear", library)
        else {
            val payload = Json.encodeToString(credentials)
            if (payload.encodeToByteArray().size > keyringLimit) throw ViewerException(ViewerError.SecureStoreUnavailable)
            run("store", library, payload)
        }
    }

    private suspend fun run(operation: String, library: SavedLibrary, secret: String? = null): String? =
        withContext(Dispatchers.IO) {
            val server = library.serverId?.takeIf(::isServerId) ?: throw ViewerException(ViewerError.Identity)
            val arguments = buildList {
                add(executable.toString())
                add(operation)
                if (operation == "store") add("--label=Nahhasio Compose")
                addAll(listOf("application", "io.nahhasio.Compose", "server", server.lowercase(), "origin", library.origin))
            }
            try {
                val process = ProcessBuilder(arguments).redirectError(ProcessBuilder.Redirect.DISCARD).start()
                try {
                    process.outputStream.use { input -> secret?.let { input.write(it.encodeToByteArray()) } }
                    if (!process.waitFor(8, TimeUnit.SECONDS)) throw ViewerException(ViewerError.SecureStoreUnavailable)
                    when {
                        process.exitValue() == 0 -> process.inputStream.use {
                            val data = it.readNBytes(keyringLimit + 2)
                            if (data.size > keyringLimit + 1) throw ViewerException(ViewerError.SecureStoreUnavailable)
                            data.decodeToString(throwOnInvalidSequence = true).trimEnd('\n', '\r')
                        }
                        operation == "lookup" || operation == "clear" -> null
                        else -> throw ViewerException(ViewerError.SecureStoreUnavailable)
                    }
                } finally {
                    process.destroyForcibly()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw ViewerException(ViewerError.SecureStoreUnavailable)
            }
        }

    companion object {
        private val keyringLock = Mutex()

        fun available(): DesktopKeyring? {
            val command = System.getenv("PATH").orEmpty().split(':').asSequence()
                .filter { it.startsWith("/") }
                .map { Path.of(it, "secret-tool") }
                .firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) }
            return command?.let(::DesktopKeyring)
        }
    }
}

private const val maxSavedAccounts = 8
private const val keyringLimit = 4000

internal fun decodeDesktopRememberedSessions(secret: String): List<RememberedSession> = try {
    val value = Json.parseToJsonElement(secret)
    val entries = if (value is JsonArray) Json.decodeFromJsonElement<List<RememberedSession>>(value)
        else listOf(Json.decodeFromJsonElement<RememberedSession>(value))
    require(entries.size <= maxSavedAccounts && entries.all { it.isValid() })
    require(entries.map { it.accountId.lowercase() }.distinct().size == entries.size)
    entries
} catch (_: IllegalArgumentException) {
    throw ViewerException(ViewerError.SecureStoreUnavailable)
}

internal suspend fun desktopInstallationId(): String = withContext(Dispatchers.IO) {
    val directory = desktopLibraryDirectory()
    val privateDirectory = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    val privateFile = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
    Files.createDirectories(directory, privateDirectory)
    val file = directory.resolve("installation-id")
    FileChannel.open(directory.resolve("installation.lock"), setOf(CREATE, WRITE), privateFile).use { lock ->
        lock.lock().use {
            if (Files.exists(file)) {
                Files.newInputStream(file).use { it.readNBytes(37).decodeToString() }.also { require(isServerId(it)) }
            } else {
                val id = UUID.randomUUID().toString()
                val temporary = Files.createTempFile(directory, "installation-", ".tmp", privateFile)
                try {
                    Files.writeString(temporary, id)
                    Files.move(temporary, file, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                } finally {
                    Files.deleteIfExists(temporary)
                }
                id
            }
        }
    }
}
