package io.nahhasio.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.HexFormat

internal class DesktopDeviceDownloads(private val root: Path) : DeviceDownloadStore {
    override fun storagePath(scope: ViewerAccountScope, record: DeviceDownload): String? =
        if (record.isValid()) account(scope).resolve(record.fileId).resolve("video").toString() else null

    override suspend fun list(scope: ViewerAccountScope): List<DeviceDownload> = withContext(Dispatchers.IO) {
        records(account(scope))
    }

    override suspend fun partials(scope: ViewerAccountScope): List<PartialDeviceDownload> = withContext(Dispatchers.IO) {
        partialRecords(account(scope))
    }

    override suspend fun availableBytes(scope: ViewerAccountScope): Long = withContext(Dispatchers.IO) {
        val account = account(scope)
        Files.createDirectories(account, attributes("rwx------"))
        val occupied = records(account).sumOf { it.size } + partialRecords(account).sumOf { it.bytes }
        minOf(Files.getFileStore(account).usableSpace - diskReserve, maximumDeviceVideo * 2 - occupied).coerceAtLeast(0)
    }

    override suspend fun discard(scope: ViewerAccountScope, record: DeviceDownload): Unit = withContext(Dispatchers.IO) {
        require(record.isValid(staging = true))
        val account = account(scope)
        withDownloadLock(account) {
            val directory = account.resolve("${record.fileId}.partial")
            if (read(directory, staging = true)?.sameContent(record) == true) deleteRecord(directory)
        }
    }

    override suspend fun install(
        scope: ViewerAccountScope, record: DeviceDownload, transfer: suspend (Long, (ByteArray) -> Unit) -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        require(record.isValid(staging = true))
        val account = account(scope)
        withDownloadLock(account) {
            val complete = account.resolve(record.fileId)
            val staging = account.resolve("${record.fileId}.partial")
            val installed = read(complete)
            if (installed?.sameContent(record) == true) return@withDownloadLock
            if (Files.exists(complete)) throw ViewerException(ViewerError.DownloadFailed)
            val existing = records(account)
            val otherPartials = partialRecords(account).filterNot { it.record.fileId == record.fileId }
            if (existing.size + otherPartials.size >= maxRecords ||
                existing.sumOf { it.size } + otherPartials.sumOf { it.bytes } + record.size > maximumDeviceVideo * 2
            ) throw ViewerException(ViewerError.OfflineLimit)
            if (read(staging, staging = true)?.sameContent(record) != true) {
                deleteRecord(staging)
                Files.createDirectory(staging, attributes("rwx------"))
                writeRecord(staging, record)
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val video = staging.resolve("video")
            val journal = staging.resolve("verified")
            FileChannel.open(video, setOf(CREATE, READ, WRITE), attributes("rw-------")).use { file ->
                FileChannel.open(journal, setOf(CREATE, READ, WRITE), attributes("rw-------")).use { checks ->
                    var written = verifyPrefix(file, checks, record.size, digest)
                    val remaining = record.size - written
                    if (Files.getFileStore(account).usableSpace < remaining + diskReserve) {
                        throw ViewerException(ViewerError.OfflineLimit)
                    }
                    val pending = ByteBuffer.allocate((checkpointBytes / 1024 + 1) * journalEntryBytes)
                    val chunkHash = MessageDigest.getInstance("SHA-256")
                    var checkpoint = written
                    fun commit() {
                        if (pending.position() == 0) return
                        val committed = pending.duplicate().flip()
                        pending.clear()
                        file.force(true)
                        while (committed.hasRemaining()) checks.write(committed)
                        checks.force(true)
                        checkpoint = written
                    }
                    try {
                        transfer(written) { bytes ->
                            ensureActive()
                            if (bytes.size !in 1..256 * 1024 || bytes.size > record.size - written) {
                                throw ViewerException(ViewerError.DownloadFailed)
                            }
                            if (pending.remaining() < journalEntryBytes) commit()
                            val buffer = ByteBuffer.wrap(bytes)
                            while (buffer.hasRemaining()) file.write(buffer)
                            digest.update(bytes)
                            written += bytes.size
                            pending.putInt(bytes.size).put(chunkHash.digest(bytes))
                            if (written - checkpoint >= checkpointBytes) commit()
                        }
                    } finally {
                        commit()
                    }
                }
            }
            val hash = HexFormat.of().formatHex(digest.digest())
            if (Files.size(video) != record.size || record.sha256 != null && hash != record.sha256) {
                deleteRecord(staging)
                throw ViewerException(ViewerError.DownloadUnverified)
            }
            ensureActive()
            writeRecord(staging, record.copy(sha256 = hash), name = "complete.json")
            // Publish metadata and payload together. Keep the staging journal until the atomic rename.
            Files.move(staging.resolve("complete.json"), staging.resolve("record.json"), ATOMIC_MOVE, REPLACE_EXISTING)
            Files.move(staging, complete, ATOMIC_MOVE)
            Files.deleteIfExists(complete.resolve("verified"))
        }
    }

    private fun verifyPrefix(file: FileChannel, checks: FileChannel, size: Long, digest: MessageDigest): Long {
        val entry = ByteBuffer.allocate(journalEntryBytes)
        val buffer = ByteBuffer.allocate(256 * 1024)
        val chunkHash = MessageDigest.getInstance("SHA-256")
        var verified = 0L
        var entries = 0L
        while (verified < size) {
            entry.clear()
            while (entry.hasRemaining()) if (checks.read(entry) <= 0) break
            if (entry.hasRemaining()) break
            entry.flip()
            val length = entry.int
            if (length !in 1..buffer.capacity() || length > size - verified) break
            val expected = ByteArray(32).also { entry.get(it) }
            buffer.clear().limit(length)
            while (buffer.hasRemaining()) if (file.read(buffer) <= 0) break
            if (buffer.hasRemaining()) break
            chunkHash.update(buffer.array(), 0, length)
            if (!chunkHash.digest().contentEquals(expected)) break
            digest.update(buffer.array(), 0, length)
            verified += length
            entries += journalEntryBytes
        }
        file.truncate(verified).position(verified)
        checks.truncate(entries).position(entries)
        return verified
    }

    private fun writeRecord(directory: Path, record: DeviceDownload, name: String = "record.json") {
        val temporary = Files.createTempFile(directory, "record-", ".tmp", attributes("rw-------"))
        try {
            Files.writeString(temporary, Json.encodeToString(record))
            FileChannel.open(temporary, WRITE).use { it.force(true) }
            Files.move(temporary, directory.resolve(name), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun DeviceDownload.sameContent(record: DeviceDownload) =
        fileId == record.fileId && workId == record.workId && installmentId == record.installmentId &&
            episodeId == record.episodeId && size == record.size && fromTorrent == record.fromTorrent &&
            (record.fromTorrent || sha256 == record.sha256)

    private inline fun <T> withDownloadLock(account: Path, action: () -> T): T {
        Files.createDirectories(account, attributes("rwx------"))
        return FileChannel.open(account.resolve("downloads.lock"), setOf(CREATE, WRITE), attributes("rw-------")).use { lockFile ->
            val lock = try {
                lockFile.tryLock()
            } catch (_: java.nio.channels.OverlappingFileLockException) {
                null
            }
            if (lock == null) throw ViewerException(ViewerError.DownloadBusy)
            lock.use { action() }
        }
    }

    override suspend fun open(scope: ViewerAccountScope, record: DeviceDownload): ServerPlayback = withContext(Dispatchers.IO) {
        require(record.isValid())
        val directory = account(scope).resolve(record.fileId)
        if (read(directory) != record) throw ViewerException(ViewerError.DownloadFailed)
        val video = directory.resolve("video")
        val digest = MessageDigest.getInstance("SHA-256")
        var read = 0L
        Files.newInputStream(video).use { file ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                ensureActive()
                val count = file.read(buffer)
                if (count < 0) break
                read += count
                if (read > record.size) throw ViewerException(ViewerError.DownloadUnverified)
                digest.update(buffer, 0, count)
            }
        }
        if (read != record.size || HexFormat.of().formatHex(digest.digest()) != record.sha256) {
            throw ViewerException(ViewerError.DownloadUnverified)
        }
        object : ServerPlayback {
            override val size = record.size
            override val isDevice = true
            override val read: suspend (Long, Int) -> ByteArray = { offset, length ->
                require(length in 1..256 * 1024 && offset in 0..size - length)
                withContext(Dispatchers.IO) {
                    val chunk = ByteBuffer.allocate(length)
                    FileChannel.open(video, READ).use { file ->
                        var position = offset
                        while (chunk.hasRemaining()) {
                            val count = file.read(chunk, position)
                            if (count <= 0) throw ViewerException(ViewerError.DownloadUnverified)
                            position += count
                        }
                    }
                    chunk.array()
                }
            }
        }
    }

    override suspend fun remove(scope: ViewerAccountScope, record: DeviceDownload): Unit = withContext(Dispatchers.IO) {
        require(record.isValid())
        val account = account(scope)
        val directory = account.resolve(record.fileId)
        withDownloadLock(account) {
            if (read(directory) != record) throw ViewerException(ViewerError.DownloadFailed)
            val retiring = account.resolve("${record.fileId}.retiring")
            deleteRecord(retiring)
            Files.move(directory, retiring, ATOMIC_MOVE)
            deleteRecord(retiring)
        }
    }

    override suspend fun position(scope: ViewerAccountScope, record: DeviceDownload): Double = withContext(Dispatchers.IO) {
        require(record.isValid())
        val directory = account(scope).resolve(record.fileId)
        try {
            val saved = Files.newInputStream(directory.resolve("resume")).use { it.readNBytes(24).decodeToString() }
            saved.toIntOrNull()?.takeIf { it in 0..31_536_000 }?.toDouble() ?: 0.0
        } catch (_: NoSuchFileException) {
            0.0
        }
    }

    override suspend fun checkpoint(scope: ViewerAccountScope, record: DeviceDownload, sample: PlaybackProgress): Unit =
        withContext(Dispatchers.IO) {
            require(record.isValid())
            val directory = account(scope).resolve(record.fileId)
            if (read(directory) != record) return@withContext
            val temporary = Files.createTempFile(directory.parent, "resume-", ".tmp", attributes("rw-------"))
            try {
                val value = sample.position.takeIf { it < sample.duration - 1 } ?: 0
                Files.writeString(temporary, value.toString())
                Files.move(temporary, directory.resolve("resume"), ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temporary)
            }
        }

    private fun records(account: Path): List<DeviceDownload> = try {
        Files.newDirectoryStream(account).use { paths ->
            paths.asSequence().filter { isServerId(it.fileName.toString()) }.take(maxRecords + 1)
                .mapNotNull(::read).toList().also { require(it.size <= maxRecords) }.sortedBy { it.title }
        }
    } catch (_: NoSuchFileException) {
        emptyList()
    }

    private fun partialRecords(account: Path): List<PartialDeviceDownload> = try {
        Files.newDirectoryStream(account, "*.partial").use { paths ->
            paths.asSequence().filter { isServerId(it.fileName.toString().removeSuffix(".partial")) }
                .mapNotNull { path ->
                    val record = read(path, staging = true) ?: return@mapNotNull null
                    val bytes = try {
                        Files.size(path.resolve("video")).coerceAtMost(record.size)
                    } catch (_: NoSuchFileException) {
                        0L
                    }
                    PartialDeviceDownload(record, bytes)
                }.sortedBy { it.record.title }.toList()
        }
    } catch (_: NoSuchFileException) {
        emptyList()
    }

    private fun read(directory: Path, staging: Boolean = false): DeviceDownload? = try {
        val bytes = Files.newInputStream(directory.resolve("record.json")).use { it.readNBytes(16 * 1024 + 1) }
        require(bytes.size <= 16 * 1024)
        Json.decodeFromString<DeviceDownload>(bytes.decodeToString(throwOnInvalidSequence = true)).also {
            require(it.isValid(staging) && it.fileId == directory.fileName.toString().removeSuffix(".partial"))
        }
    } catch (_: NoSuchFileException) {
        null
    }

    private fun deleteRecord(directory: Path) {
        try {
            Files.newDirectoryStream(directory).use { paths -> paths.forEach { Files.deleteIfExists(it) } }
            Files.deleteIfExists(directory)
        } catch (_: NoSuchFileException) {
            // Includes an interrupted removal.
        }
    }

    private fun account(scope: ViewerAccountScope) = root.resolve(scope.serverId).resolve(scope.accountId)
    private fun attributes(value: String) = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(value))

    private companion object {
        const val journalEntryBytes = 4 + 32
        const val checkpointBytes = 4 * 1024 * 1024
        const val maxRecords = 200
        const val diskReserve = 256L * 1024 * 1024
    }
}
