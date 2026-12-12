package io.nahhasio.client

import kotlinx.serialization.Serializable

private val downloadHash = Regex("[a-f0-9]{64}")

@Serializable
internal data class DeviceDownload(
    val fileId: String,
    val workId: String,
    val installmentId: String,
    val episodeId: String?,
    val title: String,
    val size: Long,
    val sha256: String,
    val authorizedUntil: Long,
) {
    fun isValid(): Boolean = isServerId(fileId) && isServerId(workId) && isServerId(installmentId) &&
        episodeId?.let(::isServerId) != false && size in 1..maximumDeviceVideo && downloadHash.matches(sha256)

    val availableOffline get() = authorizedUntil > offlineTime()

}

internal const val maximumDeviceVideo = 25L * 1024 * 1024 * 1024
internal val youtubeVideoId = Regex("[A-Za-z0-9_-]{11}")

internal data class ServerDownloadPreview(val target: LinkedTarget, val videoId: String, val jobId: String)

internal data class DeviceDownloadStatus(
    val workId: String, val installmentId: String, val episodeId: String?, val bytes: Long = 0,
    val total: Long = 0, val running: Boolean = true, val error: ViewerError? = null,
)

internal interface DeviceDownloadStore {
    suspend fun list(scope: ViewerAccountScope): List<DeviceDownload>
    suspend fun install(scope: ViewerAccountScope, record: DeviceDownload, transfer: suspend ((ByteArray) -> Unit) -> Unit)
    suspend fun open(scope: ViewerAccountScope, record: DeviceDownload): ServerPlayback
    suspend fun position(scope: ViewerAccountScope, record: DeviceDownload): Double
    suspend fun checkpoint(scope: ViewerAccountScope, record: DeviceDownload, sample: PlaybackProgress)
    suspend fun remove(scope: ViewerAccountScope, record: DeviceDownload)
}
