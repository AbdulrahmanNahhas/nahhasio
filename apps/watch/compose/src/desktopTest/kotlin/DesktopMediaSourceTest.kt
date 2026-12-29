package io.nahhasio.client

import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopMediaSourceTest {
    @Test
    fun deviceStorePublishesOnlyCompleteVerifiedBytes() = runBlocking {
        val directory = Files.createTempDirectory("compose-download-fixture-")
        try {
            val store = DesktopDeviceDownloads(directory)
            val scope = ViewerAccountScope(UUID.randomUUID().toString(), UUID.randomUUID().toString())
            val bytes = byteArrayOf(1, 2, 3, 4)
            val hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
            val record = DeviceDownload(UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                null, "Fixture", bytes.size.toLong(), hash, offlineTime() + 60)
            assertFailsWith<CancellationException> {
                store.install(scope, record) { offset, receive ->
                    assertEquals(0L, offset)
                    receive(bytes.copyOf(2))
                    throw CancellationException("Simulated app shutdown")
                }
            }
            assertTrue(store.list(scope).isEmpty())
            val reopened = DesktopDeviceDownloads(directory)
            assertEquals(2L, reopened.partials(scope).single().bytes)
            reopened.install(scope, record) { offset, receive ->
                assertEquals(2L, offset)
                receive(bytes.copyOfRange(offset.toInt(), bytes.size))
            }
            assertTrue(reopened.partials(scope).isEmpty())
            assertEquals(listOf(record), reopened.list(scope))
            assertContentEquals(bytes, reopened.open(scope, record).read(0, bytes.size))
            store.remove(scope, record)
            assertTrue(store.list(scope).isEmpty())
        } finally {
            directory.toFile().deleteRecursively()
        }
        Unit
    }

    @Test
    fun rejectsACorruptTorrentPrefixBeforeResuming() = runBlocking {
        val directory = Files.createTempDirectory("compose-download-corrupt-")
        try {
            val store = DesktopDeviceDownloads(directory)
            val scope = ViewerAccountScope(UUID.randomUUID().toString(), UUID.randomUUID().toString())
            val record = DeviceDownload(UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                null, "Fixture", 4, null, offlineTime() + 60, fromTorrent = true)
            assertFailsWith<CancellationException> {
                store.install(scope, record) { _, receive ->
                    receive(byteArrayOf(1, 2))
                    receive(byteArrayOf(3))
                    throw CancellationException("Simulated app shutdown")
                }
            }
            val partialVideo = directory.resolve(scope.serverId).resolve(scope.accountId).resolve("${record.fileId}.partial/video")
            Files.write(partialVideo, byteArrayOf(1, 2, 9))
            val reopened = DesktopDeviceDownloads(directory)
            reopened.install(scope, record) { offset, receive ->
                assertEquals(2L, offset)
                receive(byteArrayOf(3, 4))
            }
            assertContentEquals(byteArrayOf(1, 2, 3, 4), reopened.open(scope, reopened.list(scope).single()).read(0, 4))
        } finally {
            directory.toFile().deleteRecursively()
        }
        Unit
    }

    @Test
    fun softwareTargetUsesTheViewportWithinTheCpuBudget() {
        assertEquals(IntSize(640, 360), desktopSoftwareFrameSize(IntSize.Zero))
        assertEquals(IntSize(1280, 720), desktopSoftwareFrameSize(IntSize(1280, 720)))
        assertEquals(IntSize(1920, 1080), desktopSoftwareFrameSize(IntSize(3840, 2160)))
        for (viewport in listOf(IntSize(1512, 982), IntSize(1600, 2560), IntSize(3440, 1440))) {
            val frame = desktopSoftwareFrameSize(viewport)
            assertEquals(0, frame.width % 16)
            assertTrue(frame.width <= viewport.width && frame.height <= viewport.height)
            assertTrue(frame.width * frame.height <= 1920 * 1080)
            assertTrue(kotlin.math.abs(frame.width - frame.height * viewport.width.toDouble() / viewport.height) < 20)
        }
    }

    @Test
    fun torrentProbesAndSeeksRequestOnlyDemandBeforeSequentialReadAhead() {
        val requests = mutableListOf<Pair<Long, Int>>()
        val source = DesktopMediaSource(900_000, readRange = { offset, length ->
            requests += offset to length
            ByteArray(length) { 42 }
        }, torrent = true)
        try {
            assertNotNull(source.read(0, 4096))
            assertNotNull(source.read(4096, 4096))
            assertNotNull(source.read(8192, 4096))
            assertNotNull(source.read(500_000, 8192))
            assertNotNull(source.read(508_192, 8192))
            assertEquals(
                listOf(0L to 4096, 4096L to 262144, 500_000L to 8192, 508_192L to 262144),
                requests,
            )
        } finally {
            source.cancel()
            source.close()
        }
    }

    @Test
    fun retriesOneTransientRangeFailureAtTheSameOffset() {
        val attempts = mutableListOf<Long>()
        val source = DesktopMediaSource(4, readRange = { offset, length ->
            attempts += offset
            if (attempts.size == 1) throw ViewerException(ViewerError.Connection)
            ByteArray(length) { 42 }
        }, retryConnection = true)
        try {
            assertContentEquals(byteArrayOf(42, 42), source.read(2, 2))
            assertEquals(listOf(2L, 2L), attempts)
            assertNull(source.error)
        } finally {
            source.cancel()
            source.close()
        }
    }

    @Test
    fun retriesPieceTimeoutOnceWithoutReportingAConnectionLoss() {
        val attempts = mutableListOf<Pair<Long, Int>>()
        lateinit var source: DesktopMediaSource
        source = DesktopMediaSource(4, readRange = { offset, length ->
            attempts += offset to length
            if (attempts.size == 2) {
                assertEquals(true, source.waitingForPieces)
                assertEquals(false, source.reconnecting)
            }
            throw ViewerException(ViewerError.TorrentBufferTimeout)
        }, retryConnection = true)
        try {
            assertNull(source.read(2, 2))
            assertEquals(2, attempts.size)
            assertEquals(attempts.first(), attempts.last())
            assertEquals(ViewerError.TorrentBufferTimeout, source.error)
            assertEquals(false, source.waitingForPieces)
        } finally {
            source.cancel()
            source.close()
        }
    }

    @Test
    fun torrentDropsSpeculativeReadsAfterAnExpandedRangeTimesOut() {
        val requests = mutableListOf<Pair<Long, Int>>()
        val source = DesktopMediaSource(900_000, readRange = { offset, length ->
            requests += offset to length
            if (length > 4096) throw ViewerException(ViewerError.TorrentBufferTimeout)
            ByteArray(length) { 42 }
        }, retryConnection = true, torrent = true)
        try {
            assertNotNull(source.read(0, 4096))
            assertContentEquals(ByteArray(4096) { 42 }, source.read(4096, 4096))
            assertNotNull(source.read(8192, 4096))
            assertEquals(listOf(0L to 4096, 4096L to 262144, 4096L to 4096, 8192L to 4096), requests)
            assertNull(source.error)
        } finally {
            source.cancel()
            source.close()
        }
    }

    @Test
    fun doesNotRetryAuthorizationFailure() {
        var attempts = 0
        val source = DesktopMediaSource(4, readRange = { _, _ ->
            attempts++
            throw ViewerException(ViewerError.Forbidden)
        }, retryConnection = true)
        try {
            assertNull(source.read(0, 4))
            assertEquals(1, attempts)
            assertEquals(ViewerError.Forbidden, source.error)
        } finally {
            source.cancel()
            source.close()
        }
    }
}
