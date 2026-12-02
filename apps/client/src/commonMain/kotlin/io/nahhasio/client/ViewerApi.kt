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
import io.nahhasio.client.api.model.LoginResponse
import io.nahhasio.client.api.model.WorkDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal enum class ViewerError(val message: String) {
    Connection("تعذّر الوصول إلى المكتبة. تحقّق من الاتصال ثم أعد المحاولة."),
    Identity("تعذّر التحقق من هوية المكتبة أو شهادة اتصالها."),
    InvalidCredentials("البريد الإلكتروني أو كلمة المرور غير صحيحة."),
    Expired("انتهت جلسة الاتصال. سجّل الدخول مرة أخرى."),
    Forbidden("لا يملك حسابك صلاحية الوصول هنا."),
    RateLimited("كثرت محاولات تسجيل الدخول. انتظر قليلًا ثم أعد المحاولة."),
    NotFound("لم يعد هذا العمل متاحًا في المكتبة."),
    NoLinkedFile("لا يوجد ملف متاح لهذا الإصدار في مكتبة المنزل."),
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

    suspend fun browse(query: String, page: Int): CatalogPage =
        request(HttpMethod.Get, "/api/v1/catalog/browse", configure = {
            parameter("view", "works")
            parameter("page", page)
            parameter("pageSize", browsePageSize)
            if (query.isNotBlank()) parameter("q", query)
        }) {
            val result = decode<CatalogPage>(2 * 1024 * 1024)
            if (result.items.size > browsePageSize || result.page != page ||
                result.total < 0 || result.items.any { !isServerId(it.work.id) }
            ) throw ViewerException(ViewerError.InvalidResponse)
            result
        }

    suspend fun work(id: String): WorkDetail {
        require(isServerId(id))
        return request(HttpMethod.Get, "/api/v1/works/$id") {
            val detail = decode<WorkDetail>(8 * 1024 * 1024)
            if (detail.id != id) throw ViewerException(ViewerError.InvalidResponse)
            detail
        }
    }

    suspend fun linkedFiles(target: LinkedTarget): List<LinkedFile> =
        request(HttpMethod.Get, "/api/v1/works/${target.workId}/media") {
            decode<List<LinkedFileEntry>>(2 * 1024 * 1024).forTarget(target)
        }

    suspend fun readLinkedRange(file: LinkedFile, offset: Long, length: Int): ByteArray {
        require(isServerId(file.id) && length in 1..256 * 1024 &&
            offset >= 0 && file.size >= length && offset <= file.size - length)
        val end = offset + length - 1
        return request(HttpMethod.Get, "/api/v1/media/${file.id}/content", expectedStatus = 206, configure = {
            header(HttpHeaders.Range, "bytes=$offset-$end")
            header(HttpHeaders.AcceptEncoding, "identity")
        }) {
            if (headers[HttpHeaders.ContentRange] != "bytes $offset-$end/${file.size}" ||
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
                throw ViewerException(when (it.status.value) {
                    400 -> if (authenticated) ViewerError.InvalidResponse else ViewerError.InvalidInput
                    401 -> if (authenticated) ViewerError.Expired else ViewerError.InvalidCredentials
                    403 -> ViewerError.Forbidden
                    404 -> if (authenticated) ViewerError.NotFound else ViewerError.InvalidResponse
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

internal const val browsePageSize = 24
