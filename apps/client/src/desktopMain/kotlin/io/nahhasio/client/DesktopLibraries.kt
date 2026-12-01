package io.nahhasio.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions

private const val maximumLibraryBytes = 96 * 1024

internal class DesktopLibraryStore(private val directory: Path) : LibraryStore {
    private val file = directory.resolve("libraries-v1.json")

    override suspend fun load(): Libraries = withContext(Dispatchers.IO) { read() }

    override suspend fun save(previous: Libraries, next: Libraries): Unit = withContext(Dispatchers.IO) {
        val bytes = Json.encodeToString(next).encodeToByteArray()
        require(bytes.size <= maximumLibraryBytes)
        Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(
            PosixFilePermissions.fromString("rwx------"),
        ))
        val privateFile = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
        FileChannel.open(directory.resolve("libraries.lock"), setOf(CREATE, WRITE), privateFile).use { channel ->
            channel.lock().use {
                if (read() != previous) throw IOException("Saved libraries changed in another window")
                val temporary = Files.createTempFile(directory, "libraries-", ".tmp", privateFile)
                try {
                    Files.write(temporary, bytes)
                    Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING)
                } finally {
                    Files.deleteIfExists(temporary)
                }
            }
        }
    }

    private fun read(): Libraries {
        val bytes = try {
            Files.newInputStream(file).use { it.readNBytes(maximumLibraryBytes + 1) }
        } catch (_: NoSuchFileException) {
            return Libraries()
        }
        require(bytes.size <= maximumLibraryBytes)
        val saved = Json.decodeFromString<Libraries>(bytes.decodeToString(throwOnInvalidSequence = true))
        require(saved.servers.size <= Libraries.limit && saved.servers.distinctBy { it.origin }.size == saved.servers.size)
        require(saved.selected == null || saved.servers.any { it.origin == saved.selected })
        require(saved.servers.all {
            serverOrigin(it.origin) == it.origin && it.name.isNotBlank() && it.name.length <= 100 &&
                (it.serverId == null || isServerId(it.serverId)) &&
                (it.trust == null || it.origin.startsWith("https://"))
        })
        return saved
    }
}

internal fun desktopLibraryDirectory(): Path {
    val config = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.startsWith("/") }
        ?: Path.of(System.getProperty("user.home"), ".config").toString()
    return Path.of(config, "nahhasio-compose")
}
