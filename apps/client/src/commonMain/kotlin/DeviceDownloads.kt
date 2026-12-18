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
    val sha256: String?,
    val authorizedUntil: Long,
    val fromTorrent: Boolean = false,
    val workTitle: String? = null,
) {
    fun isValid(staging: Boolean = false): Boolean = isServerId(fileId) && isServerId(workId) && isServerId(installmentId) &&
        episodeId?.let(::isServerId) != false && size in 1..maximumDeviceVideo &&
        (sha256?.let(downloadHash::matches) ?: (staging && fromTorrent))

    val availableOffline get() = authorizedUntil > offlineTime()

}

internal const val maximumDeviceVideo = 25L * 1024 * 1024 * 1024
internal val youtubeVideoId = Regex("[A-Za-z0-9_-]{11}")

internal data class ServerDownloadPreview(val target: LinkedTarget, val videoId: String, val jobId: String)

internal data class DeviceDownloadStatus(
    val workId: String, val installmentId: String, val episodeId: String?, val bytes: Long = 0,
    val total: Long = 0, val running: Boolean = true, val error: ViewerError? = null,
    val sourceId: String? = null, val title: String? = null, val downloadKey: String? = null,
    val linked: Boolean = true,
    val batchPosition: Int? = null, val batchSize: Int? = null,
) {
    val queuedCount get() = if (running) ((batchSize ?: 1) - (batchPosition ?: 1) + 1).coerceAtLeast(0) else 0
}

internal fun ViewerError.downloadMessage(): String = when (this) {
    ViewerError.Connection -> "انقطع الاتصال بخادم المنزل. تحقّق من الشبكة ثم أعد المحاولة."
    ViewerError.NoLinkedFile, ViewerError.NoTorrentSource -> "لا يوجد مصدر تنزيل متاح لهذا الفيديو. اختر مصدرًا آخر إن توفر."
    ViewerError.SourceChanged -> "لم يعد المصدر المحدّد متاحًا. افتح صفحة العمل واختر مصدرًا آخر."
    ViewerError.DownloadFailed -> "فشل نقل الملف أو حفظه على هذا الجهاز. تحقّق من مساحة التخزين ثم أعد المحاولة."
    else -> message
}

internal val ViewerError.canRetryDownload: Boolean
    get() = this !in setOf(ViewerError.NoLinkedFile, ViewerError.NoTorrentSource, ViewerError.SourceChanged,
        ViewerError.DownloadUnverified, ViewerError.Forbidden, ViewerError.TorrentServerUnsupported,
        ViewerError.TorrentPlaybackDisabled, ViewerError.NoSourceMapping)

internal data class PartialDeviceDownload(val record: DeviceDownload, val bytes: Long)

internal interface DeviceDownloadStore {
    fun storagePath(scope: ViewerAccountScope, record: DeviceDownload): String? = null
    suspend fun list(scope: ViewerAccountScope): List<DeviceDownload>
    suspend fun partials(scope: ViewerAccountScope): List<PartialDeviceDownload>
    suspend fun availableBytes(scope: ViewerAccountScope): Long?
    suspend fun discard(scope: ViewerAccountScope, record: DeviceDownload)
    suspend fun install(scope: ViewerAccountScope, record: DeviceDownload, transfer: suspend (Long, (ByteArray) -> Unit) -> Unit)
    suspend fun open(scope: ViewerAccountScope, record: DeviceDownload): ServerPlayback
    suspend fun position(scope: ViewerAccountScope, record: DeviceDownload): Double
    suspend fun checkpoint(scope: ViewerAccountScope, record: DeviceDownload, sample: PlaybackProgress)
    suspend fun remove(scope: ViewerAccountScope, record: DeviceDownload)
}

internal suspend fun ServerPlayback.transferTorrent(start: Long, receive: (ByteArray) -> Unit) {
    var offset = start
    var renewed = kotlin.time.TimeSource.Monotonic.markNow()
    while (offset < size) {
        if (renewed.elapsedNow().inWholeSeconds >= 8) {
            keepAlive()
            renewed = kotlin.time.TimeSource.Monotonic.markNow()
        }
        val length = minOf(256 * 1024L, size - offset).toInt()
        val bytes = try {
            read(offset, length)
        } catch (failure: ViewerException) {
            if (failure.reason != ViewerError.TorrentBufferTimeout) throw failure
            keepAlive()
            renewed = kotlin.time.TimeSource.Monotonic.markNow()
            read(offset, length)
        }
        if (bytes.size != length) throw ViewerException(ViewerError.InvalidResponse)
        receive(bytes)
        offset += bytes.size
    }
    keepAlive()
}
