package io.nahhasio.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions

internal class DesktopOfflineLibrary(private val root: Path) : OfflineLibraryStore {
    override suspend fun list(scope: ViewerAccountScope): List<SavedWorkEntry> = withContext(Dispatchers.IO) {
        entries(directory(scope))
    }

    override suspend fun load(scope: ViewerAccountScope, id: String): SavedWork? = withContext(Dispatchers.IO) {
        readWork(directory(scope), id)
    }

    override suspend fun write(scope: ViewerAccountScope, previous: SavedWork?, saved: SavedWork) {
        require(saved.work.id == saved.entry.id && saved.viewing.workId == saved.entry.id)
        transaction(scope) { directory ->
            if (readWork(directory, saved.entry.id) != previous) throw ViewerException(ViewerError.ProgressConflict)
            if (previous == null && entries(directory).size >= maxEntries) throw ViewerException(ViewerError.OfflineLimit)
            val index = entryFile(directory, saved.entry.id)
            // A new entry is listed only after its complete snapshot is durable. Existing entries
            // remain visible if the index refresh is interrupted.
            put(workFile(directory, saved.entry.id), Json.encodeToString(saved), maxWorkBytes)
            put(index, Json.encodeToString(saved.entry.copy(pendingCount = saved.pending.size)), maxEntryBytes)
        }
    }

    override suspend fun remove(scope: ViewerAccountScope, previous: SavedWork) {
        require(previous.pending.isEmpty())
        transaction(scope) { directory ->
            if (readWork(directory, previous.entry.id) != previous) throw ViewerException(ViewerError.ProgressConflict)
            Files.deleteIfExists(entryFile(directory, previous.entry.id))
            Files.deleteIfExists(workFile(directory, previous.entry.id))
        }
    }

    private fun entries(directory: Path): List<SavedWorkEntry> = try {
        Files.newDirectoryStream(directory, "*.entry.json").use { files ->
            files.asSequence().take(maxEntries + 1).mapNotNull { file ->
                read(file, maxEntryBytes)?.let { Json.decodeFromString<SavedWorkEntry>(it) }
                    ?.takeIf { isServerId(it.id) && file == entryFile(directory, it.id) }
            }.sortedBy { it.title }.toList().also { require(it.size <= maxEntries) }
        }
    } catch (_: NoSuchFileException) {
        emptyList()
    }

    private fun readWork(directory: Path, id: String): SavedWork? {
        return read(workFile(directory, id), maxWorkBytes)?.let { Json.decodeFromString<SavedWork>(it) }?.also {
            require(it.work.id == id && it.viewing.workId == id && it.entry.id == id && it.pending.size <= maxChanges)
        }
    }

    private fun directory(scope: ViewerAccountScope) = root.resolve(scope.serverId).resolve(scope.accountId)

    private fun workFile(directory: Path, id: String): Path {
        require(isServerId(id))
        return directory.resolve("$id.work.json")
    }

    private fun entryFile(directory: Path, id: String): Path {
        require(isServerId(id))
        return directory.resolve("$id.entry.json")
    }

    private suspend fun transaction(scope: ViewerAccountScope, update: (Path) -> Unit) = withContext(Dispatchers.IO) {
        writer.withLock {
            val directory = directory(scope)
            Files.createDirectories(directory, attributes("rwx------"))
            FileChannel.open(directory.resolve("offline.lock"), setOf(CREATE, WRITE), attributes("rw-------")).use { channel ->
                channel.lock().use { update(directory) }
            }
        }
    }

    private fun put(file: Path, value: String, limit: Int) {
        val bytes = value.encodeToByteArray()
        if (bytes.size > limit) throw ViewerException(ViewerError.OfflineLimit)
        val temporary = Files.createTempFile(file.parent, "offline-", ".tmp", attributes("rw-------"))
        try {
            Files.write(temporary, bytes)
            FileChannel.open(temporary, WRITE).use { it.force(true) }
            Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun read(file: Path, limit: Int): String? = try {
        val bytes = Files.newInputStream(file).use { it.readNBytes(limit + 1) }
        require(bytes.size <= limit)
        bytes.decodeToString(throwOnInvalidSequence = true)
    } catch (_: NoSuchFileException) {
        null
    }

    private fun attributes(mode: String) = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(mode))

    private companion object {
        const val maxEntries = 200
        const val maxChanges = 2000
        const val maxWorkBytes = 16 * 1024 * 1024
        const val maxEntryBytes = 16 * 1024
        val writer = Mutex()
    }
}
