package io.nahhasio.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermissions

internal class FileDevicePreferences(private val directory: Path, private val maximumBytes: Int = 32 * 1024) : DevicePreferencesStore {
    override suspend fun read(key: String): String? = withContext(Dispatchers.IO) {
        try {
            val bytes = Files.newInputStream(file(key)).use { input ->
                val buffer = ByteArray(maximumBytes + 1)
                var used = 0
                while (used < buffer.size) {
                    val count = input.read(buffer, used, buffer.size - used)
                    if (count < 0) break
                    used += count
                }
                buffer.copyOf(used)
            }
            require(bytes.size <= maximumBytes)
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: NoSuchFileException) {
            null
        }
    }

    override suspend fun write(key: String, value: String): Unit = withContext(Dispatchers.IO) {
        val bytes = value.encodeToByteArray()
        require(bytes.size <= maximumBytes)
        val target = file(key)
        Files.createDirectories(directory, permissions("rwx------"))
        val temporary = Files.createTempFile(directory, "prefs-", ".tmp", permissions("rw-------"))
        try {
            Files.write(temporary, bytes)
            Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun file(key: String): Path {
        require(keyPattern.matches(key))
        return directory.resolve("$key.json")
    }

    private fun permissions(mode: String) = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(mode))

    private companion object {
        val keyPattern = Regex("[a-z0-9-]{1,190}")
    }
}
