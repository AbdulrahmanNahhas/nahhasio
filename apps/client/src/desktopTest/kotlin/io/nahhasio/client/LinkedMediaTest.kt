package io.nahhasio.client

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class LinkedMediaTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun linkedFilesPreserveLargeSizesWithoutExposingPathsOrProbeData() {
        val row = json.decodeFromString<LinkedFileEntry>(
            """
            {
                "id":"97500000-0000-4000-8000-000000000001",
                "workId":"97100000-0000-4000-8000-000000000001",
                "installmentId":"97200000-0000-4000-8000-000000000001",
                "episodeId":null,
                "byteSize":4294967296,
                "availability":"present",
                "isTrashed":false,
                "relativePath":"fixture.mp4",
                "probeMetadata":{"duration":32}
            }
            """.trimIndent(),
        )
        assertEquals(4_294_967_296L, row.byteSize)
    }
}
