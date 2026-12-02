package io.nahhasio.client

import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** libtorrent owns signal handlers; run it outside the JVM, with no network listener for IPC. */
internal fun openTorrentFixture(video: Path): DesktopMediaSource {
    val helper = checkNotNull(System.getenv("NAHHASIO_COMPOSE_TORRENT_HELPER"))
    val scratch = checkNotNull(System.getenv("NAHHASIO_COMPOSE_TORRENT_SCRATCH"))
    val builder = ProcessBuilder(helper, video.toString()).redirectError(ProcessBuilder.Redirect.INHERIT)
    builder.environment()["TMPDIR"] = scratch
    val process = builder.start()
    val requests = DataOutputStream(process.outputStream)
    val replies = DataInputStream(process.inputStream)
    try {
        return DesktopMediaSource(
            replies.readLong(),
            readRange = { offset, length ->
                requests.writeLong(offset)
                requests.writeInt(length)
                requests.flush()
                check(replies.readInt() == length) { "Torrent helper did not return the requested range" }
                ByteArray(length).also(replies::readFully)
            },
            cancelInput = requests::close,
            closeInput = {
                try {
                    if (!process.waitFor(5, TimeUnit.SECONDS)) {
                        process.destroyForcibly()
                        error("Torrent helper did not shut down")
                    }
                    check(process.exitValue() == 0) { "Torrent helper exited unsuccessfully" }
                } finally {
                    replies.close()
                }
            },
        )
    } catch (failure: Exception) {
        process.destroyForcibly()
        try {
            requests.close()
        } finally {
            replies.close()
        }
        throw failure
    }
}
