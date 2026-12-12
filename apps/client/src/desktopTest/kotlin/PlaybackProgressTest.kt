package io.nahhasio.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaybackProgressTest {
    @Test
    fun nativeSamplesAreBoundedForTheServerContract() {
        assertNull(PlaybackProgress.from(0.0, 0.0))
        assertNull(PlaybackProgress.from(Double.NaN, 20.0))
        assertNull(PlaybackProgress.from(-1.0, 20.0))
        assertNull(PlaybackProgress.from(1.0, 31_536_001.0))
        assertEquals(19, PlaybackProgress.from(19.99, 20.0)?.position)
        assertEquals(20, PlaybackProgress.from(21.0, 20.0)?.position)
    }
}
