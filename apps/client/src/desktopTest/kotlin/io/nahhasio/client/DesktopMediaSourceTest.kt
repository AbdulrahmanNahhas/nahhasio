package io.nahhasio.client

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopMediaSourceTest {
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
