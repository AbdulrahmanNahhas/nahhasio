package io.nahhasio.client

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.utils.io.readBuffer
import io.nahhasio.client.api.model.CatalogPage
import io.nahhasio.client.api.model.EmailLogin
import io.nahhasio.client.api.model.HomeFeed
import io.nahhasio.client.api.model.LoginResponse
import io.nahhasio.client.api.model.TorrentPlaybackLease
import io.nahhasio.client.api.model.TorrentSourceSelection
import io.nahhasio.client.api.model.TorrentSources
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WatchedRequest
import io.nahhasio.client.api.model.WorkViewerState
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal enum class ViewerError(val message: String) {
    Connection("تعذّر الوصول إلى المكتبة. تحقّق من الاتصال ثم أعد المحاولة."),
    Identity("تعذّر التحقق من هوية المكتبة أو شهادة اتصالها."),
    InvalidCredentials("البريد الإلكتروني أو كلمة المرور غير صحيحة."),
    Expired("انتهت جلسة الاتصال. سجّل الدخول مرة أخرى."),
    Forbidden("لا يملك حسابك صلاحية الوصول هنا."),
    RateLimited("كثرت محاولات تسجيل الدخول. انتظر قليلًا ثم أعد المحاولة."),
    NotFound("لم يعد هذا العمل متاحًا في المكتبة."),
    NoLinkedFile("لا يوجد ملف متاح لهذا الإصدار في مكتبة المنزل."),
    NoTorrentSource("لم يجد المزوّد مصدر تورنت متاحًا لهذا الإصدار."),
    TorrentUnavailable("تعذّر الوصول إلى مصادر التورنت. أعد البحث بعد قليل."),
    SourceChanged("لم يعد هذا المصدر صالحًا. أعد البحث عن المصادر."),
    NoSourceMapping("لا يحمل هذا الإصدار معرّفًا صالحًا للبحث. جرّب التشغيل من المنزل."),
    PlaybackBusy("يشغّل الخادم فيديو آخر أو ينهي تشغيله. أعد المحاولة بعد قليل."),
    PlaybackExpired("انتهت صلاحية التشغيل. اختر المصدر مجددًا."),
    PeersUnavailable("لم يستجب أقران التورنت في الوقت المحدد. جرّب مصدرًا آخر."),
    TransferUnavailable("تعذّر فتح فيديو التورنت. جرّب مصدرًا آخر."),
    InvalidInput("تحقّق من البريد الإلكتروني وكلمة المرور."),
    InvalidResponse("أعاد الخادم بيانات غير متوافقة مع هذا الإصدار."),
    LogoutFailed("انتهت الجلسة على هذا الجهاز، وتعذّر تأكيد إنهائها على الخادم."),
}

internal class ViewerException(val reason: ViewerError) : Exception()

internal class ViewerApi(private val library: SavedLibrary, private val client: HttpClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val artworkRequests = Semaphore(4)
    private var accessToken: String? = null
    private var artworkVariants = false

    suspend fun login(email: String, password: String): String {
        val expected = library.serverId ?: throw ViewerException(ViewerError.Identity)
        val result = transport { ServerProbe(client).check(library.origin) }
        if (result == ProbeResult.Unavailable) throw ViewerException(ViewerError.Connection)
        if (result == ProbeResult.UnsupportedApi) throw ViewerException(ViewerError.InvalidResponse)
        if (result !is ProbeResult.Found || !expected.equals(result.server.serverId, ignoreCase = true)) {
            throw ViewerException(ViewerError.Identity)
        }
        artworkVariants = result.server.capabilities?.artworkVariants == true
        val reply = request(HttpMethod.Post, "/api/v1/auth/login", authenticated = false, configure = {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(EmailLogin(email = email, password = password)))
        }) { decode<LoginResponse>(64 * 1024) }
        if (reply.token.length !in 1..512 || reply.token.any { it !in '!'..'~' } || reply.user.name.isBlank()) {
            throw ViewerException(ViewerError.InvalidResponse)
        }
        accessToken = reply.token
        return reply.user.name
    }

    suspend fun browse(query: String, page: Int, options: BrowseOptions = BrowseOptions()): CatalogPage =
        request(HttpMethod.Get, "/api/v1/catalog/browse", configure = {
            parameter("view", options.view.value)
            options.group.value?.let { parameter("group", it) }
            parameter("page", page)
            parameter("pageSize", browsePageSize)
            if (query.isNotBlank()) parameter("q", query)
            parameter("sort", options.sort.value)
            val facets = options.library.facets.toList() +
                listOfNotNull(
                    options.watch.value?.let { BrowseFacet("watchStates", listOf(it)) },
                    BrowseFacet("releaseStates", listOf("released")).takeIf { options.releasedOnly },
                )
            if (facets.isNotEmpty()) parameter("filters", buildJsonObject {
                putJsonArray("facets") {
                    facets.forEach { facet ->
                        addJsonObject {
                            put("key", facet.key)
                            putJsonArray("include") { facet.include.forEach { add(it) } }
                            putJsonArray("exclude") { facet.exclude.forEach { add(it) } }
                        }
                    }
                }
            }.toString())
        }) {
            val result = decode<CatalogPage>(2 * 1024 * 1024)
            if (result.items.size > browsePageSize || result.page != page ||
                result.total < 0 || result.items.any { item ->
                    !isServerId(item.work.id) || when (options.view) {
                        BrowseView.Works -> item.installment != null
                        BrowseView.Installments -> item.installment?.let {
                            !isServerId(it.id) || it.workId != item.work.id
                        } ?: true
                    }
                }
            ) throw ViewerException(ViewerError.InvalidResponse)
            result
        }

    suspend fun home(): HomeFeed = request(HttpMethod.Get, "/api/v1/catalog/home") {
        decode<HomeFeed>(2 * 1024 * 1024)
    }

    suspend fun work(id: String): WorkDetail {
        require(isServerId(id))
        return request(HttpMethod.Get, "/api/v1/works/$id") {
            val detail = decode<WorkDetail>(8 * 1024 * 1024)
            if (detail.id != id) throw ViewerException(ViewerError.InvalidResponse)
            detail
        }
    }

    suspend fun setWatched(id: String, installmentId: String?, watched: Boolean, episodeId: String? = null) {
        require(isServerId(id) && (installmentId == null || isServerId(installmentId)))
        require(episodeId == null || (installmentId != null && isServerId(episodeId)))
        request(HttpMethod.Patch, "/api/v1/works/$id/watched", configure = {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(WatchedRequest(installmentId = installmentId, episodeId = episodeId, isPlayed = watched)))
        }) {
            val result = decode<WorkViewerState>(4 * 1024 * 1024)
            if (result.workId != id) throw ViewerException(ViewerError.InvalidResponse)
        }
    }

    suspend fun linkedFiles(target: LinkedTarget): List<LinkedFile> =
        request(HttpMethod.Get, "/api/v1/works/${target.workId}/media") {
            decode<List<LinkedFileEntry>>(2 * 1024 * 1024).forTarget(target)
        }

    suspend fun readLinkedRange(file: LinkedFile, offset: Long, length: Int): ByteArray {
        require(isServerId(file.id))
        return readRange("/api/v1/media/${file.id}/content", file.size, offset, length)
    }

    suspend fun torrentSources(target: LinkedTarget): TorrentSources =
        request(HttpMethod.Get, "/api/v1/works/${target.workId}/torrent-sources", torrent = true, configure = {
            parameter("installmentId", target.installmentId)
            target.episodeId?.let { parameter("episodeId", it) }
        }) {
            decode<TorrentSources>(64 * 1024).also {
                if (it.sources.size > 40 || it.sources.any { source -> !opaqueId(source.id) }) {
                    throw ViewerException(ViewerError.InvalidResponse)
                }
            }
        }

    suspend fun startTorrent(target: LinkedTarget, sourceId: String): TorrentPlaybackLease {
        require(opaqueId(sourceId))
        return request(HttpMethod.Post, "/api/v1/works/${target.workId}/torrent-playback", torrent = true, configure = {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(TorrentSourceSelection(
                installmentId = target.installmentId, sourceId = sourceId, episodeId = target.episodeId,
            )))
        }) { torrentLease() }
    }

    suspend fun torrentStatus(id: String, renew: Boolean = false): TorrentPlaybackLease {
        require(opaqueId(id))
        return request(if (renew) HttpMethod.Put else HttpMethod.Get, "/api/v1/torrent-playback/$id", torrent = true) {
            torrentLease(id)
        }
    }

    suspend fun closeTorrent(id: String) {
        require(opaqueId(id))
        request(HttpMethod.Delete, "/api/v1/torrent-playback/$id", expectedStatus = 204, torrent = true) {}
    }

    fun torrentPlayback(lease: TorrentPlaybackLease): ServerPlayback {
        val size = lease.sizeBytes?.takeIf { it > 0 } ?: throw ViewerException(ViewerError.InvalidResponse)
        return object : ServerPlayback {
            override val isTorrent = true
            override val size = size
            override val read: suspend (Long, Int) -> ByteArray = { offset, length ->
                readRange("/api/v1/torrent-playback/${lease.id}/content", size, offset, length, torrent = true)
            }
            override suspend fun keepAlive() {
                val current = torrentStatus(lease.id, renew = true)
                if (current.stage != TorrentPlaybackLease.Stage.ready || current.sizeBytes != size) {
                    throw ViewerException(ViewerError.PlaybackExpired)
                }
            }
            override suspend fun close() = closeTorrent(lease.id)
        }
    }

    private suspend fun HttpResponse.torrentLease(id: String? = null): TorrentPlaybackLease =
        decode<TorrentPlaybackLease>(8 * 1024).also {
            if (!opaqueId(it.id) || id != null && id != it.id) throw ViewerException(ViewerError.InvalidResponse)
        }

    private suspend fun readRange(path: String, size: Long, offset: Long, length: Int, torrent: Boolean = false): ByteArray {
        require(length in 1..256 * 1024 && offset >= 0 && size >= length && offset <= size - length)
        val end = offset + length - 1
        return request(HttpMethod.Get, path, expectedStatus = 206, torrent = torrent, configure = {
            header(HttpHeaders.Range, "bytes=$offset-$end")
            header(HttpHeaders.AcceptEncoding, "identity")
        }) {
            if (headers[HttpHeaders.ContentRange] != "bytes $offset-$end/$size" ||
                headers[HttpHeaders.ContentEncoding]?.equals("identity", ignoreCase = true) == false
            ) throw ViewerException(ViewerError.InvalidResponse)
            boundedBytes(length).also {
                if (it.size != length) throw ViewerException(ViewerError.InvalidResponse)
            }
        }
    }

    suspend fun artwork(id: String, width: Int): ByteArray? {
        if (!isServerId(id)) return null
        return try {
            artworkRequests.withPermit {
                request(HttpMethod.Get, "/api/v1/artwork/$id", configure = {
                    if (artworkVariants) parameter("width", width)
                }) { boundedBytes(2 * 1024 * 1024) }
            }
        } catch (_: ViewerException) {
            null
        }
    }

    suspend fun logout() {
        if (accessToken == null) return
        try {
            request(HttpMethod.Post, "/api/v1/auth/logout", expectedStatus = 204) {}
        } catch (error: ViewerException) {
            if (error.reason != ViewerError.Expired) throw error
        } finally {
            accessToken = null
        }
    }

    fun close() {
        accessToken = null
        client.close()
    }

    private suspend fun <T> request(
        method: HttpMethod,
        path: String,
        authenticated: Boolean = true,
        expectedStatus: Int = 200,
        torrent: Boolean = false,
        configure: HttpRequestBuilder.() -> Unit = {},
        consume: suspend HttpResponse.() -> T,
    ): T = transport {
        val token = if (authenticated) accessToken ?: throw ViewerException(ViewerError.Expired) else null
        client.prepareRequest("${library.origin}$path") {
            this.method = method
            if (token != null) bearerAuth(token)
            configure()
        }.execute {
            if (it.status.value != expectedStatus) {
                val reason = if (torrent && it.status.value in setOf(409, 410, 503)) {
                    val body = it.boundedBytes(8 * 1024)
                    val code = try {
                        val payload = json.parseToJsonElement(body.decodeToString()) as? JsonObject
                        (payload?.get("code") as? JsonPrimitive)?.content
                    } catch (_: SerializationException) {
                        null
                    }
                    when (code) {
                        "stale_source" -> ViewerError.SourceChanged
                        "playback_busy" -> ViewerError.PlaybackBusy
                        "playback_expired" -> ViewerError.PlaybackExpired
                        else -> ViewerError.TorrentUnavailable
                    }
                } else null
                throw ViewerException(reason ?: when (it.status.value) {
                    400 -> if (authenticated) ViewerError.InvalidResponse else ViewerError.InvalidInput
                    401 -> if (authenticated) ViewerError.Expired else ViewerError.InvalidCredentials
                    403 -> ViewerError.Forbidden
                    404 -> when {
                        torrent && path.startsWith("/api/v1/torrent-playback/") -> ViewerError.PlaybackExpired
                        authenticated -> ViewerError.NotFound
                        else -> ViewerError.InvalidResponse
                    }
                    422 -> if (torrent) ViewerError.NoSourceMapping else ViewerError.InvalidResponse
                    429 -> ViewerError.RateLimited
                    200, 409, 416 -> if (expectedStatus == 206) ViewerError.InvalidResponse else ViewerError.Connection
                    in 300..399 -> ViewerError.Identity
                    else -> ViewerError.Connection
                })
            }
            consume(it)
        }
    }

    private suspend fun HttpResponse.boundedBytes(maximum: Int): ByteArray {
        val bytes = bodyAsChannel().readBuffer(maximum + 1L).readByteArray()
        if (bytes.size > maximum) throw ViewerException(ViewerError.InvalidResponse)
        return bytes
    }

    private suspend inline fun <reified T> HttpResponse.decode(maximum: Int): T =
        json.decodeFromString(boundedBytes(maximum).decodeToString(throwOnInvalidSequence = true))

    private suspend fun <T> transport(operation: suspend () -> T): T = try {
        operation()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: ViewerException) {
        throw error
    } catch (_: SerializationException) {
        throw ViewerException(ViewerError.InvalidResponse)
    } catch (_: Exception) {
        throw ViewerException(ViewerError.Connection)
    }
}

private fun opaqueId(value: String): Boolean = value.length == 48 && value.all { it in '0'..'9' || it in 'a'..'f' }

internal const val browsePageSize = 24
