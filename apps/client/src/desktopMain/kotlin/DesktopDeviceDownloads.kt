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
    override suspend fun list(scope: ViewerAccountScope): List<DeviceDownload> = withContext(Dispatchers.IO) {
        records(account(scope))
    }

    override suspend fun install(
        scope: ViewerAccountScope, record: DeviceDownload, transfer: suspend ((ByteArray) -> Unit) -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        require(record.isValid())
        val account = account(scope)
        Files.createDirectories(account, attributes("rwx------"))
        FileChannel.open(account.resolve("downloads.lock"), setOf(CREATE, WRITE), attributes("rw-------")).use { lockFile ->
            val lock = lockFile.tryLock() ?: throw ViewerException(ViewerError.PlaybackBusy)
            lock.use {
                val complete = account.resolve(record.fileId)
                val staging = account.resolve("${record.fileId}.partial")
                if (read(complete) == record) return@withContext
                if (Files.exists(complete)) throw ViewerException(ViewerError.DownloadFailed)
                val existing = records(account)
                if (existing.size >= maxRecords || existing.sumOf { it.size } + record.size > maximumDeviceVideo * 2 ||
                    Files.getFileStore(account).usableSpace < record.size + diskReserve
                ) throw ViewerException(ViewerError.OfflineLimit)
                Files.newDirectoryStream(account, "*.partial").use { pending ->
                    for (directory in pending) {
                        if (isServerId(directory.fileName.toString().removeSuffix(".partial"))) deleteRecord(directory)
                    }
                }
                Files.createDirectory(staging, attributes("rwx------"))
                try {
                    val video = Files.createFile(staging.resolve("video"), attributes("rw-------"))
                    val digest = MessageDigest.getInstance("SHA-256")
                    var written = 0L
                    Files.newOutputStream(video).buffered().use { output ->
                        transfer { bytes ->
                            ensureActive()
                            written += bytes.size
                            if (written > record.size) throw ViewerException(ViewerError.DownloadFailed)
                            output.write(bytes)
                            digest.update(bytes)
                        }
                    }
                    if (written != record.size || HexFormat.of().formatHex(digest.digest()) != record.sha256) {
                        throw ViewerException(ViewerError.DownloadUnverified)
                    }
                    FileChannel.open(video, WRITE).use { it.force(true) }
                    val info = Files.createFile(staging.resolve("record.json"), attributes("rw-------"))
                    Files.writeString(info, Json.encodeToString(record))
                    FileChannel.open(info, WRITE).use { it.force(true) }
                    ensureActive()
                    Files.move(staging, complete, ATOMIC_MOVE)
                } finally {
                    deleteRecord(staging)
                }
            }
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
        FileChannel.open(account.resolve("downloads.lock"), setOf(CREATE, WRITE), attributes("rw-------")).use { lockFile ->
            val lock = lockFile.tryLock() ?: throw ViewerException(ViewerError.PlaybackBusy)
            lock.use {
                if (read(directory) != record) throw ViewerException(ViewerError.DownloadFailed)
                val retiring = account.resolve("${record.fileId}.partial")
                deleteRecord(retiring)
                Files.move(directory, retiring, ATOMIC_MOVE)
                deleteRecord(retiring)
            }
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

    private fun read(directory: Path): DeviceDownload? = try {
        val bytes = Files.newInputStream(directory.resolve("record.json")).use { it.readNBytes(16 * 1024 + 1) }
        require(bytes.size <= 16 * 1024)
        Json.decodeFromString<DeviceDownload>(bytes.decodeToString(throwOnInvalidSequence = true)).also {
            require(it.isValid() && it.fileId == directory.fileName.toString())
        }
    } catch (_: NoSuchFileException) {
        null
    }

    private fun deleteRecord(directory: Path) {
        Files.deleteIfExists(directory.resolve("resume"))
        Files.deleteIfExists(directory.resolve("record.json"))
        Files.deleteIfExists(directory.resolve("video"))
        Files.deleteIfExists(directory)
    }

    private fun account(scope: ViewerAccountScope) = root.resolve(scope.serverId).resolve(scope.accountId)
    private fun attributes(value: String) = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(value))

    private companion object {
        const val maxRecords = 200
        const val diskReserve = 256L * 1024 * 1024
    }
}
