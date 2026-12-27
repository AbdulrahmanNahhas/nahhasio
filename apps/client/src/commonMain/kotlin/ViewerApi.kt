package io.nahhasio.client

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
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
import io.nahhasio.client.api.model.CatalogFilters
import io.nahhasio.client.api.model.AwardsPage
import io.nahhasio.client.api.model.PasswordUpdate
import io.nahhasio.client.api.model.MediaJob
import io.nahhasio.client.api.model.ProfileOverview
import io.nahhasio.client.api.model.ProfileUpdate
import io.nahhasio.client.api.model.PublicProfile
import io.nahhasio.client.api.model.ServerInfo
import io.nahhasio.client.api.model.User
import io.nahhasio.client.api.model.FavoriteRequest
import io.nahhasio.client.api.model.ProfileEntries
import io.nahhasio.client.api.model.ProfileSection
import io.nahhasio.client.api.model.CatalogPlanet
import io.nahhasio.client.api.model.EmailLogin
import io.nahhasio.client.api.model.EpisodesPage
import io.nahhasio.client.api.model.ReleasesPage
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
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import io.nahhasio.client.api.model.RenewalRequest
import io.nahhasio.client.api.model.DeviceRegistration
import io.nahhasio.client.api.model.DeviceRegistered
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.Duration.Companion.minutes

internal enum class ViewerError(val message: String) {
    Connection("تعذّر الوصول إلى المكتبة. تحقّق من الاتصال ثم أعد المحاولة."),
    Identity("تعذّر التحقق من هوية المكتبة أو شهادة اتصالها."),
    InvalidCredentials("البريد الإلكتروني أو كلمة المرور غير صحيحة."),
    Expired("انتهت جلسة الاتصال. سجّل الدخول مرة أخرى."),
    Forbidden("لا يملك حسابك صلاحية الوصول هنا."),
    RateLimited("كثرت محاولات تسجيل الدخول. انتظر قليلًا ثم أعد المحاولة."),
    NotFound("لم يعد هذا العمل متاحًا في المكتبة."),
    MediaFileConflict("تغيّر الملف أو ربطه. أغلق هذه النافذة وحدّث قائمة الملفات قبل المحاولة."),
    ServerJobNotFound("لم تظهر العملية في سجل العمليات الأخيرة. يمكنك المحاولة مجددًا."),
    PlanetNotFound("لم يعد هذا الكوكب متاحًا في المكتبة."),
    NoLinkedFile("لا يوجد ملف متاح لهذا الإصدار في مكتبة المنزل."),
    NoTorrentSource("لم يجد المزوّد مصدر تورنت متاحًا لهذا الإصدار."),
    TorrentUnavailable("مصادر التورنت غير متاحة من خادم المنزل الآن. تحقّق من إعداد المزوّدين أو جرّب ملفًا من المنزل."),
    TorrentServerUnsupported("إصدار خادم المنزل لا يدعم مصادر التورنت. حدّث الخادم أو شغّل ملفًا من مكتبة المنزل."),
    TorrentPlaybackDisabled("خادم المنزل يعرض مصادر التورنت، لكن تشغيلها غير مفعّل عليه. جرّب ملفًا من المنزل."),
    SourceChanged("لم يعد هذا المصدر صالحًا. أعد البحث عن المصادر."),
    NoSourceMapping("لا يحمل هذا الإصدار معرّفًا صالحًا للبحث. جرّب التشغيل من المنزل."),
    DownloadBusy("خادم المنزل ينزّل ملف تورنت آخر. جرّب مجددًا بعد انتهائه."),
    VideoFrameMissing("تقدّم التشغيل دون ظهور صورة الفيديو. أعد محاولة المصدر أو اختر مصدرًا آخر."),
    DecoderFailed("وصل المصدر، لكن مشغّل الفيديو لم يتمكّن من فك ترميزه. جرّب مصدرًا آخر."),
    PlaybackBusy("يشغّل الخادم فيديو آخر أو ينهي تشغيله. أعد المحاولة بعد قليل."),
    PlaybackExpired("انتهت صلاحية التشغيل. اختر المصدر مجددًا."),
    PeersUnavailable("لم يستجب أقران التورنت في الوقت المحدد. جرّب مصدرًا آخر."),
    TorrentPreparationTimedOut("لم يُكمل الخادم تجهيز التورنت في الوقت المحدد. أعد المحاولة أو جرّب مصدرًا آخر."),
    TorrentBufferTimeout("لم تصل أجزاء الفيديو المطلوبة من أقران التورنت في الوقت المحدد. جرّب مصدرًا آخر."),
    TorrentFileUnavailable("لم يجد الخادم ملف فيديو مطابقًا لهذا المصدر. جرّب مصدرًا آخر."),
    TorrentStorageUnavailable("مساحة التشغيل المؤقتة غير متاحة أو غير كافية على خادم المنزل."),
    TransferUnavailable("تعذّر فتح فيديو التورنت. جرّب مصدرًا آخر."),
    InvalidInput("تحقّق من البريد الإلكتروني وكلمة المرور."),
    InvalidResponse("أعاد الخادم بيانات غير متوافقة مع هذا الإصدار."),
    ArtworkProviderNotConfigured("مفتاح TMDB غير مفعّل على الخادم. تحقّق من إعدادات المزوّدين."),
    ArtworkProviderRejected("رفض TMDB بيانات الاعتماد. تحقّق من مفتاح TMDB في إعدادات الخادم."),
    ArtworkProviderUnavailable("تعذّر جلب الصور من TMDB. اختبر اتصال المزوّد من إعدادات الخادم ثم أعد المحاولة."),
    ArtworkEpisodeGroupAmbiguous("لدى TMDB أكثر من مجموعة لترقيم حلقات هذا العمل، وتعذّر تحديد المجموعة المطابقة تلقائيًا."),
    ArtworkLookupRejected("رفض الخادم طلب صور الحلقات. تحقّق من معرّف TMDB وترقيم الموسم والحلقات."),
    LogoutFailed("انتهت الجلسة على هذا الجهاز، وتعذّر تأكيد إنهائها على الخادم."),
    SecureStoreUnavailable("تعذّر الوصول إلى مخزن بيانات الاعتماد. يمكنك تسجيل الدخول دون تذكّر الجلسة."),
    RememberedAccountsFull("بلغت الحد الأقصى للحسابات المحفوظة. أزل حسابًا أو سجّل الدخول دون حفظه."),
    RememberedExpired("هذه الجلسة المحفوظة لم تعد صالحة. سجّل الدخول مرة أخرى."),
    OfflineExpired("انتهت صلاحية النسخة المحفوظة. اتصل بالخادم للتحقّق من الوصول."),
    OfflineLimit("بلغ التخزين المحلي حدّه لهذا العمل أو الحساب."),
    OfflinePending("زامن تغييرات المشاهدة قبل إزالة النسخة المحفوظة."),
    DownloadUnverified("لم يقدّم الخادم بصمة قابلة للتحقّق لهذا الملف، أو تغيّر الملف."),
    DownloadFailed("تعذّر تنزيل الملف أو التحقّق منه على هذا الجهاز."),
    SubtitleUnavailable("خدمة الترجمة غير متاحة أو غير مهيّأة لهذا الحساب."),
    SubtitleInvalid("تعذّر قراءة ملف الترجمة أو تطبيقه."),
    DuplicateWork("يوجد عمل مطابق في الفهرس. راجع العنوان أو المعرّفات قبل الإضافة."),
    WorkImportUnavailable("تعذّر جلب بيانات العمل. راجع المزوّد والمعرّف ونوع الإصدار."),
    EditorConflict("تغيّر السجل أو أحد الأعمال المرتبطة. لم يُحفظ الطلب؛ أعد فتح المحرّر للمراجعة."),
    AccountConflict("تغيّرت بيانات الحساب. أعد فتح النموذج لتحميل النسخة الحالية."),
    SettingsUnavailable("هذه الصفحة غير متاحة على إصدار الخادم المتصل."),
    SettingsInvalid("راجع المدخلات أو إعدادات الخادم، ثم حاول مجددًا."),
    SettingsConflict("تغيّرت إعدادات الخادم أو أصبحت للقراءة فقط. حدّث الصفحة قبل إعادة المحاولة."),
    PasswordRejected("لم تُقبل كلمة المرور الحالية أو الجديدة. تحقّق من المدخلات."),
    ProgressConflict("تغيّر تقدّم المشاهدة على جهاز آخر. لم يُستبدل تقدّم الخادم."),
    ProgressUnsaved("تعذّر حفظ تقدّم المشاهدة على الخادم."),
}

internal class ViewerException(val reason: ViewerError) : Exception()

internal data class ViewerIdentity(val name: String, val accountId: String?, val isAdmin: Boolean)

@OptIn(kotlin.time.ExperimentalTime::class)
internal class ViewerApi(private val library: SavedLibrary, private val client: HttpClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val artworkRequests = Semaphore(4)
    private var accessToken: String? = null
    private var artworkVariants = false
    private var torrentPlaybackAvailable: Boolean? = null
    var serverInfo: io.nahhasio.client.api.model.ServerInfo? = null
        private set

    private val renewalMutex = Mutex()
    private var remembered: RememberedSession? = null
    private var expiresAt: Instant? = null
    private var retainCredential: (suspend (RememberedSession) -> Unit)? = null

    suspend fun login(
        email: String, password: String, installationId: String? = null,
        retain: (suspend (RememberedSession) -> Unit)? = null,
    ): ViewerIdentity {
        verifyLibrary()
        val rememberedInstallation = installationId.takeIf { retain != null }
        val reply = request(HttpMethod.Post, "/api/v1/auth/login", authenticated = false, configure = {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(EmailLogin(email = email, password = password,
                remember = true.takeIf { rememberedInstallation != null }, installationId = rememberedInstallation)))
        }) { decode<LoginResponse>(64 * 1024) }
        val identity = acceptLogin(reply, null)
        if (installationId != null) {
            try {
                registerInstallation(installationId)
            } catch (failure: ViewerException) {
                if (failure.reason != ViewerError.NotFound || retain != null) throw failure
                // Older servers can still open a temporary session.
            }
        }
        retainCredential = retain
        return if (rememberedInstallation == null) identity else acceptLogin(reply, rememberedInstallation)
    }

    private suspend fun registerInstallation(id: String) {
        require(isServerId(id))
        request(HttpMethod.Post, "/api/v1/me/device", configure = {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(DeviceRegistration(
                installationId = id, name = "Nahhasio Compose", platform = DeviceRegistration.Platform.linux,
            )))
        }) {
            if (!isServerId(decode<DeviceRegistered>(8 * 1024).deviceId)) throw ViewerException(ViewerError.InvalidResponse)
        }
    }

    suspend fun renew(credential: RememberedSession, retain: suspend (RememberedSession) -> Unit): ViewerIdentity {
        verifyLibrary()
        retainCredential = retain
        return renewSession(credential)
    }

    suspend fun verifyLibrary(): ServerInfo {
        val expected = library.serverId ?: throw ViewerException(ViewerError.Identity)
        val result = transport { ServerProbe(client).check(library.origin, requestTorrentPlayback = true) }
        if (result == ProbeResult.Unavailable) throw ViewerException(ViewerError.Connection)
        if (result == ProbeResult.UnsupportedApi) throw ViewerException(ViewerError.InvalidResponse)
        if (result !is ProbeResult.Found || !expected.equals(result.server.serverId, ignoreCase = true)) {
            throw ViewerException(ViewerError.Identity)
        }
        serverInfo = result.server
        artworkVariants = result.server.capabilities?.artworkVariants == true
        torrentPlaybackAvailable = result.server.capabilities?.torrentPlayback
        return result.server
    }

    private suspend fun renewSession(credential: RememberedSession): ViewerIdentity {
        if (!credential.isValid()) throw ViewerException(ViewerError.RememberedExpired)
        val reply = try {
            request(HttpMethod.Post, "/api/v1/auth/renew", authenticated = false, configure = {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(RenewalRequest(
                    renewalToken = credential.renewalToken, installationId = credential.installationId, accessToken = credential.accessToken,
                )))
            }) { decode<LoginResponse>(64 * 1024) }
        } catch (failure: ViewerException) {
            if (failure.reason == ViewerError.InvalidCredentials) throw ViewerException(ViewerError.RememberedExpired)
            throw failure
        }
        if (!reply.user.accountId.equals(credential.accountId, ignoreCase = true)) throw ViewerException(ViewerError.Identity)
        return acceptLogin(reply, credential.installationId)
    }

    private suspend fun acceptLogin(reply: LoginResponse, installationId: String?): ViewerIdentity {
        if (reply.token.length !in 1..512 || reply.token.any { it !in '!'..'~' } || reply.user.name.isBlank()) {
            throw ViewerException(ViewerError.InvalidResponse)
        }
        accessToken = reply.token
        if (installationId != null) {
            val credential = RememberedSession(reply.user.accountId, installationId, reply.token, reply.renewalToken.orEmpty(),
                reply.user.name.filterNot(Char::isISOControl).take(48).ifBlank { null })
            if (!credential.isValid()) throw ViewerException(ViewerError.InvalidResponse)
            expiresAt = Instant.parse(reply.expiresAt)
            retainCredential?.invoke(credential)
            remembered = credential
        }
        return ViewerIdentity(reply.user.name, reply.user.accountId.takeIf(::isServerId), reply.user.isAdmin)
    }

    suspend fun browse(
        query: String, page: Int, options: BrowseOptions = BrowseOptions(), includeHidden: Boolean = false,
        pageSize: Int = browsePageSize, includeInstallmentBanner: Boolean = false, includeMatchedAlias: Boolean = false,
        editorIssue: String? = null, editorWorkflow: String? = null,
    ): CatalogPage =
        request(HttpMethod.Get, "/api/v1/catalog/browse", configure = {
            parameter("view", options.view.value)
            options.group.value?.let { parameter("group", it) }
            parameter("page", page)
            parameter("pageSize", pageSize)
            if (includeInstallmentBanner) header("Prefer", "include=installment-banner")
            if (includeMatchedAlias) header("Prefer", "include=matched-alias")
            if (query.isNotBlank()) parameter("q", query)
            parameter("sort", options.sort.value)
            parameter("privacy", when {
                includeHidden -> BrowsePrivacy.All
                options.publicOnly -> BrowsePrivacy.Public
                else -> options.filters.privacy
            }.value)
            options.filters.yearFrom?.let { parameter("yearFrom", it) }
            options.filters.yearTo?.let { parameter("yearTo", it) }
            val fixed = options.fixedFacets
            val filters = options.filters
            val keys = (fixed + filters.facets).map { it.key }.distinct()
            if (keys.isNotEmpty() || filters.count > 0 || editorIssue != null || editorWorkflow != null) parameter("filters", buildJsonObject {
                editorIssue?.let { put("editorIssue", it) }
                editorWorkflow?.let { put("editorWorkflow", it) }
                put("minimumRating", filters.minimumRating)
                put("maximumRating", filters.maximumRating)
                if (filters.minimumScores.isNotEmpty()) putJsonObject("minimumScores") {
                    filters.minimumScores.forEach { (criterion, value) -> put(criterion.key, value) }
                }
                putJsonArray("facets") {
                    keys.forEach { key ->
                        val base = fixed.filter { it.key == key }
                        val user = filters.facets.firstOrNull { it.key == key }
                        addJsonObject {
                            put("key", key)
                            val include = user?.include.orEmpty()
                            val required = base.flatMap { it.include }.distinct()
                            putJsonArray("include") { (if (include.isEmpty()) required else include).forEach { add(it) } }
                            if (include.isNotEmpty() && required.isNotEmpty()) {
                                putJsonArray("required") { required.forEach { add(it) } }
                            }
                            putJsonArray("exclude") { (base.flatMap { it.exclude } + user?.exclude.orEmpty()).distinct().forEach { add(it) } }
                        }
                    }
                }
            }.toString())
        }) {
            val result = decode<CatalogPage>(2 * 1024 * 1024)
            if (result.items.size > pageSize || result.page != page || result.pageSize != pageSize ||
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

    suspend fun planets(): List<CatalogPlanet> = request(HttpMethod.Get, "/api/v1/catalog/filters", configure = { contextualCatalog() }) {
        decode<CatalogFilters>(1024 * 1024).planets.also { planets ->
            if (planets.any { !isServerId(it.id) || it.slug.isBlank() || it.count < 0 } ||
                planets.distinctBy { it.id }.size != planets.size) throw ViewerException(ViewerError.InvalidResponse)
        }
    }

    suspend fun home(): HomeFeed = request(HttpMethod.Get, "/api/v1/catalog/home", configure = {
        header("Prefer", "include=watch-actions")
    }) {
        decode<HomeFeed>(2 * 1024 * 1024)
    }

    suspend fun calendar(query: CalendarQuery, page: Int = 1, pageSize: Int = calendarPageSize): ReleasesPage =
        request(HttpMethod.Get, "/api/v1/releases", configure = {
            parameter("scope", query.scope.value)
            parameter("kind", query.kind.value)
            query.year?.let { parameter("year", it) }
            query.month?.let { parameter("month", it) }
            query.day?.let { parameter("day", it) }
            query.season?.let { parameter("season", it) }
            parameter("page", page)
            parameter("pageSize", pageSize)
        }) {
            decode<ReleasesPage>(4 * 1024 * 1024).also { result ->
                if (result.page != page || result.pageSize != pageSize || result.total < 0 ||
                    result.items.size > pageSize || calendarDate(result.asOf) == null ||
                    result.years.any { it !in 1..9999 } ||
                    result.days.any { calendarDate(it.date) == null || it.count < 1 } ||
                    result.items.any { !isServerId(it.id) || !isServerId(it.workId) || !isServerId(it.installmentId) ||
                        (!it.isEpisode && it.id != it.installmentId) ||
                        (if (query.scope == CalendarScope.Undated) it.releaseDate != null else calendarDate(it.releaseDate) == null) }
                ) throw ViewerException(ViewerError.InvalidResponse)
            }
        }

    suspend fun episodes(query: EpisodeQuery, page: Int): EpisodesPage =
        request(HttpMethod.Get, "/api/v1/catalog/episodes", configure = {
            header("Prefer", "include=watch-actions")
            parameter("kind", query.kind.value)
            parameter("visibility", query.visibility.value)
            query.watch.value?.let { parameter("watchState", it) }
            query.text.trim().takeIf(String::isNotEmpty)?.let { parameter("q", it) }
            parameter("page", page)
            parameter("pageSize", episodesPageSize)
        }) {
            decode<EpisodesPage>(2 * 1024 * 1024).also { result ->
                if (result.items.size > episodesPageSize || result.page != page ||
                    result.pageSize != episodesPageSize || result.total < 0 ||
                    result.items.any { item ->
                        !isServerId(item.work.id) || !isServerId(item.installmentId) ||
                            item.episodeId?.let { !isServerId(it) } == true ||
                            (query.kind == EpisodeKind.Episodes && item.episodeId == null) ||
                            (query.kind == EpisodeKind.Movies && item.episodeId != null)
                    }
                ) throw ViewerException(ViewerError.InvalidResponse)
            }
        }

    suspend fun recommendations(id: String): io.nahhasio.client.api.model.RecommendationPage {
        require(isServerId(id))
        return request(HttpMethod.Get, "/api/v1/catalog/recommendations", configure = {
            parameter("workId", id)
        }) { decode(2 * 1024 * 1024) }
    }

    suspend fun facets(options: BrowseOptions, includeHidden: Boolean = false): io.nahhasio.client.api.model.FacetCatalog =
        request(HttpMethod.Get, "/api/v1/catalog/facets", configure = {
            contextualCatalog()
            parameter("view", options.view.value)
            parameter("privacy", when {
                includeHidden -> BrowsePrivacy.All
                options.publicOnly -> BrowsePrivacy.Public
                else -> options.filters.privacy
            }.value)
        }) { decode(4 * 1024 * 1024) }

    suspend fun work(id: String): WorkDetail {
        require(isServerId(id))
        return request(HttpMethod.Get, "/api/v1/works/$id", configure = { contextualCatalog() }) {
            val detail = decode<WorkDetail>(8 * 1024 * 1024)
            if (detail.id != id) throw ViewerException(ViewerError.InvalidResponse)
            detail
        }
    }

    suspend fun discussion(id: String, page: Int): io.nahhasio.client.api.model.WorkActivityPage {
        require(isServerId(id) && page in 1..discoveryPageLimit)
        return request(HttpMethod.Get, "/api/v1/works/$id/activity", configure = {
            parameter("page", page)
            parameter("includeOwnReview", true)
        }) {
            decode<io.nahhasio.client.api.model.WorkActivityPage>(512 * 1024).also {
                if (it.workId != id || it.page != page || it.total < 0 || it.pageSize != 20 || it.items.size > 20) {
                    throw ViewerException(ViewerError.InvalidResponse)
                }
            }
        }
    }

    suspend fun changeDiscussion(id: String, mutation: io.nahhasio.client.api.model.CommentMutation) {
        require(isServerId(id))
        request(HttpMethod.Post, "/api/v1/works/$id/comments", configure = {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(mutation))
        }) {
            val reply = decode<io.nahhasio.client.api.model.CommentChanged>(8 * 1024)
            if (!isServerId(reply.id) || reply.deleted !=
                (mutation.action == io.nahhasio.client.api.model.CommentMutation.Action.delete)
            ) throw ViewerException(ViewerError.InvalidResponse)
        }
    }

    suspend fun workViewerState(id: String): WorkViewerState {
        require(isServerId(id))
        return request(HttpMethod.Get, "/api/v1/works/$id/state") { verifiedWorkViewerState(id) }
    }

    suspend fun setFavorite(id: String, favorite: Boolean): WorkViewerState {
        require(isServerId(id))
        return request(HttpMethod.Put, "/api/v1/works/$id/favorite", configure = {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(FavoriteRequest(favorite)))
        }) { verifiedWorkViewerState(id) }
    }

    suspend fun profileEntries(accountId: String, section: ProfileSection, page: Int): ProfileEntries {
        require(isServerId(accountId))
        return request(HttpMethod.Get, "/api/v1/profiles/$accountId/entries", configure = {
            parameter("section", section.value)
            parameter("page", page)
        }) {
            decode<ProfileEntries>(1024 * 1024).also { result ->
                if (result.page != page || result.pageSize !in 1..60 || result.total < 0 ||
                    result.items.size > result.pageSize || result.items.any { it.workId?.let(::isServerId) == false }) {
                    throw ViewerException(ViewerError.InvalidResponse)
                }
            }
        }
    }

    suspend fun profileOverview(id: String): ProfileOverview {
        require(isServerId(id))
        return request(HttpMethod.Get, "/api/v1/profiles/$id/overview") { decode<ProfileOverview>(64 * 1024) }
    }

    suspend fun serverMediaJobs(page: Int = 1, pageSize: Int = 24) =
        request(HttpMethod.Get, "/api/v1/admin/media/jobs", configure = {
            parameter("page", page)
            parameter("pageSize", pageSize)
        }) { decode<List<MediaJob>>(1024 * 1024) }

    suspend fun findServerMediaJob(id: String): MediaJob? {
        require(isServerId(id))
        val pageSize = 24
        for (page in 1..5) {
            val jobs = serverMediaJobs(page, pageSize)
            jobs.firstOrNull { it.id == id }?.let { return it }
            if (jobs.size < pageSize) return null
        }
        return null
    }

    suspend fun serverMediaInventory(
        page: Int, pageSize: Int, workId: String? = null, installmentId: String? = null, episodeId: String? = null,
    ): ServerFileInventoryPage {
        require(workId == null || isServerId(workId))
        require(installmentId == null || isServerId(installmentId))
        require(episodeId == null || (installmentId != null && isServerId(episodeId)))
        return request(HttpMethod.Get, "/api/v1/admin/media", configure = {
            parameter("page", page)
            parameter("pageSize", pageSize)
            workId?.let { parameter("workId", it) }
            installmentId?.let { parameter("installmentId", it) }
            episodeId?.let { parameter("episodeIds", it) }
        }) {
            decode<ServerFileInventoryPage>(2 * 1024 * 1024).also { result ->
                if (result.page != page || result.pageSize != pageSize || result.items.size > pageSize || result.total < 0 ||
                    result.items.any { file ->
                        (workId != null && workId != file.workId) || (installmentId != null && installmentId != file.installmentId) ||
                            (episodeId != null && episodeId != file.episodeId)
                    }) throw ViewerException(ViewerError.InvalidResponse)
            }
        }
    }

    suspend fun serverIncoming(folder: String, page: Int = 1): IncomingVideoPage =
        request(HttpMethod.Get, "/api/v1/admin/media/incoming", configure = {
            parameter("q", folder)
            parameter("page", page)
            parameter("pageSize", 40)
        }) { decode(256 * 1024) }

    suspend fun previewYouTubeImport(url: String): String =
        createMediaJob("/api/v1/admin/media/youtube", buildJsonObject { put("url", url) })

    suspend fun queueVideoImport(workId: String, items: List<MediaImportItem>, requestId: String): String {
        require(isServerId(workId) && items.isNotEmpty())
        return createMediaJob("/api/v1/admin/media/jobs", buildJsonObject {
            put("workId", workId)
            put("idempotencyKey", requestId)
            putJsonArray("items") {
                items.forEach { item ->
                    addJsonObject {
                        put("installmentId", item.installmentId)
                        put("episodeId", item.episodeId)
                        put("relativePath", item.source.relativePath)
                        put("byteSize", item.source.byteSize)
                        put("modifiedSeconds", item.source.modifiedSeconds)
                        if (item.youtubeId != null) {
                            put("youtubeId", item.youtubeId)
                            put("quality", "1080")
                        }
                    }
                }
            }
        })
    }

    suspend fun startVideoUpload(name: String, size: Long, sha256: String, key: String): VideoUploadProgress =
        request(HttpMethod.Post, "/api/v1/admin/media/uploads", configure = {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("name", name)
                put("byteSize", size)
                put("sha256", sha256)
                put("idempotencyKey", key)
            }.toString())
        }) { decode(4096) }

    suspend fun sendVideoChunk(id: String, offset: Long, bytes: ByteArray): Long {
        require(isServerId(id) && offset >= 0 && bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024)
        return request(HttpMethod.Put, "/api/v1/admin/media/uploads/$id", configure = {
            parameter("offset", offset)
            contentType(ContentType.Application.OctetStream)
            timeout { requestTimeoutMillis = 180_000; socketTimeoutMillis = 180_000 }
            setBody(bytes)
        }) { (decode<JsonObject>(4096)["offset"] as? JsonPrimitive)?.content?.toLongOrNull() ?: throw ViewerException(ViewerError.InvalidResponse) }
    }

    suspend fun completeVideoUpload(id: String): VideoUploadCompletion {
        require(isServerId(id))
        return request(HttpMethod.Post, "/api/v1/admin/media/uploads/$id/complete") { decode(4096) }
    }

    suspend fun replaceServerFile(file: ServerFileRegistration, replacement: ServerFileRegistration): String {
        require(file.workId == replacement.workId && file.installmentId == replacement.installmentId && file.episodeId == replacement.episodeId)
        require(isServerId(file.id) && isServerId(replacement.id) && file.id != replacement.id && !file.revision.isNullOrBlank())
        return createMediaJob("/api/v1/admin/media/${file.id}", buildJsonObject {
            put("action", "replace")
            put("expectedRevision", file.revision)
            put("replacementFileId", replacement.id)
        })
    }

    suspend fun reassignServerFile(file: ServerFileRegistration, installmentId: String, episodeId: String?): String {
        require(!file.isTrashed && isServerId(file.id) && !file.revision.isNullOrBlank())
        require(isServerId(file.workId) && isServerId(installmentId) && (episodeId == null || isServerId(episodeId)))
        return createMediaJob("/api/v1/admin/media/${file.id}", buildJsonObject {
            put("action", "reassign")
            put("expectedRevision", file.revision)
            put("workId", file.workId)
            put("installmentId", installmentId)
            put("episodeId", episodeId)
        })
    }

    suspend fun serverMediaFiles(ids: Set<String>): ServerFileLookup {
        require(ids.all(::isServerId))
        val found = mutableMapOf<String, ServerFileRegistration>()
        val pageSize = 100
        // The inventory has no file-ID filter. Bound the scan and distinguish a partial lookup.
        for (page in 1..20) {
            val result = serverMediaInventory(page, pageSize)
            result.items.filter { it.id in ids }.forEach { found[it.id] = it }
            if (found.size == ids.size || page * pageSize >= result.total) return ServerFileLookup(found, complete = true)
        }
        return ServerFileLookup(found, complete = false)
    }

    suspend fun queueServerFileAction(file: ServerFileRegistration, action: ServerFileAction): String {
        require(isServerId(file.id) && !file.revision.isNullOrBlank())
        return createMediaJob("/api/v1/admin/media/${file.id}", buildJsonObject {
            put("action", action.value)
            put("expectedRevision", file.revision)
        })
    }

    suspend fun settingsOverview() = adminSettings("server/overview")
    suspend fun settingsOperations() = adminSettings("server/operations")
    suspend fun settingsProviders() = adminSettings("server/settings")
    suspend fun settingsTorrentAddons() = adminSettings("server/torrent-addons")
    suspend fun renameSettingsServer(input: JsonObject) = adminSettings("server/settings", HttpMethod.Patch, input)
    suspend fun requestMaintenance(input: JsonObject) = adminSettings("server/operations", HttpMethod.Post, input)

    suspend fun settingsDirectory(accounts: Boolean, page: Int, search: String) =
        request(HttpMethod.Get, "/api/v1/admin/settings/${if (accounts) "accounts" else "devices"}",
            serverSettings = true, configure = {
                parameter("page", page)
                if (search.isNotBlank()) parameter("q", search)
            }) { decode<JsonObject>(256 * 1024) }

    suspend fun updateSettingsAccount(id: String, input: JsonObject): JsonObject {
        require(isServerId(id))
        return adminSettings("settings/accounts/$id", HttpMethod.Patch, input)
    }

    suspend fun revokeSettingsDevice(id: String, input: JsonObject): JsonObject {
        require(isServerId(id))
        return adminSettings("settings/devices/$id", HttpMethod.Patch, input)
    }

    suspend fun settingsInventory(table: SettingsInventory, page: Int) =
        request(HttpMethod.Get, "/api/v1/admin/database/${table.path}", serverSettings = true, configure = {
            parameter("page", page)
            parameter("pageSize", 20)
        }) { decode<JsonObject>(1024 * 1024) }

    suspend fun updateProvider(input: JsonObject) = adminSettings("server/providers", HttpMethod.Put, input)
    suspend fun testProvider(input: JsonObject) = adminSettings("server/providers/test", HttpMethod.Post, input)
    suspend fun previewTorrentAddons(input: JsonObject) = adminSettings("server/torrent-addons/preview", HttpMethod.Post, input)
    suspend fun saveTorrentAddons(input: JsonObject) = adminSettings("server/torrent-addons", HttpMethod.Put, input)

    private suspend fun adminSettings(path: String, method: HttpMethod = HttpMethod.Get, input: JsonObject? = null) =
        request(method, "/api/v1/admin/$path", serverSettings = true, configure = {
            if (input != null) {
                contentType(ContentType.Application.Json)
                setBody(input.toString())
                timeout { requestTimeoutMillis = 20_000 }
            }
        }) { decode<JsonObject>(1024 * 1024) }

    suspend fun publicProfile(id: String): PublicProfile {
        require(isServerId(id))
        return request(HttpMethod.Get, "/api/v1/profiles/$id") {
            decode<PublicProfile>(64 * 1024).also {
                if (!it.id.equals(id, ignoreCase = true)) throw ViewerException(ViewerError.InvalidResponse)
            }
        }
    }

    suspend fun ownProfile() = request(HttpMethod.Get, "/api/v1/me") { decode<User>(64 * 1024) }

    suspend fun updateProfile(update: ProfileUpdate) = request(HttpMethod.Patch, "/api/v1/me", accountWrite = true,
        configure = { contentType(ContentType.Application.Json); setBody(json.encodeToString(update)) },
    ) { decode<User>(64 * 1024) }

    suspend fun updatePassword(update: PasswordUpdate) = request(HttpMethod.Post, "/api/v1/me/password", accountWrite = true,
        configure = { contentType(ContentType.Application.Json); setBody(json.encodeToString(update)) },
    ) { Unit }

    suspend fun avatar(key: String): ByteArray? {
        if (!key.endsWith(".png") || ProfileUpdate.AvatarKey.entries.none { it.value == key }) return null
        return request(HttpMethod.Get, "/api/v1/auth/avatars/$key") { boundedBytes(2 * 1024 * 1024) }
    }

    suspend fun clips(selection: ClipsState): io.nahhasio.client.api.model.TrailersPage =
        request(HttpMethod.Get, "/api/v1/catalog/trailers", configure = {
            parameter("page", selection.page)
            parameter("pageSize", clipPageSize)
            if (selection.query.isNotEmpty()) parameter("q", selection.query)
            selection.category.wire?.let { parameter("media", it) }
        }) {
            decode<io.nahhasio.client.api.model.TrailersPage>(2 * 1024 * 1024).also {
                if (it.page != selection.page || it.pageSize != clipPageSize || it.total < 0 ||
                    it.items.size > clipPageSize || it.items.any { entry -> !isServerId(entry.work.id) || !isServerId(entry.trailer.id) } ||
                    it.items.distinctBy { entry -> entry.trailer.id }.size != it.items.size
                ) throw ViewerException(ViewerError.InvalidResponse)
            }
        }

    suspend fun awards(slug: String?, year: String?, page: Int): AwardsPage =
        request(HttpMethod.Get, "/api/v1/catalog/awards", configure = {
            header("Prefer", "include=award-work")
            slug?.let { parameter("slug", it) }
            year?.let { parameter("year", it) }
            parameter("page", page)
        }) {
            decode<AwardsPage>(2 * 1024 * 1024).also { result ->
                if (result.totalPrograms < 0 || result.programs.size > (if (slug == null) 12 else 1) ||
                    result.programs.distinctBy { it.slug }.size != result.programs.size ||
                    result.programs.any { program ->
                        ViewerRoute.Detail.of(ViewerDetail.Award, program.slug, program.name) == null ||
                            (slug != null && slug != program.slug) || program.totalEntries < 0 || program.workCount < 0 ||
                            program.years.any { !validAwardYear(it) } ||
                            program.selectedYear?.let { it !in program.years } == true ||
                            program.propertyEntries.size > (if (slug == null) 5 else 40) ||
                            program.propertyEntries.distinctBy { it.id }.size != program.propertyEntries.size ||
                            program.propertyEntries.any { entry ->
                                !isServerId(entry.id) || !isServerId(entry.workId) || entry.installmentId?.let(::isServerId) == false ||
                                    entry.work?.let { it.id != entry.workId || it.isPrivate } == true
                            }
                    }) throw ViewerException(ViewerError.InvalidResponse)
            }
        }

    suspend fun setWatched(id: String, installmentId: String?, watched: Boolean, episodeId: String? = null): WorkViewerState {
        require(isServerId(id) && (installmentId == null || isServerId(installmentId)))
        require(episodeId == null || (installmentId != null && isServerId(episodeId)))
        return request(HttpMethod.Patch, "/api/v1/works/$id/watched", configure = {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(WatchedRequest(installmentId = installmentId, episodeId = episodeId, isPlayed = watched)))
        }) {
            verifiedWorkViewerState(id)
        }
    }

    private suspend fun io.ktor.client.statement.HttpResponse.verifiedWorkViewerState(id: String): WorkViewerState =
        decode<WorkViewerState>(4 * 1024 * 1024).also {
            if (it.workId != id) throw ViewerException(ViewerError.InvalidResponse)
        }

    suspend fun savePlaybackProgress(
        target: LinkedTarget, baseline: io.nahhasio.client.api.model.ViewerUnitState, sample: PlaybackProgress?,
        watched: Boolean? = null,
    ): WorkViewerState = request(HttpMethod.Patch, "/api/v1/works/${target.workId}/tracking", tracking = true, configure = {
        contentType(ContentType.Application.Json)
        setBody(buildJsonObject {
            put("installmentId", target.installmentId)
            target.episodeId?.let { put("episodeId", it) }
            baseline.revision?.let { put("expectedRevision", it) }
                ?: baseline.updatedAt?.let { put("expectedUpdatedAt", it) }
            if (sample != null) {
                put("positionSeconds", sample.position)
                put("durationSeconds", sample.duration)
            }
            watched?.let { put("isPlayed", it) }
        }.toString())
    }) { verifiedWorkViewerState(target.workId) }

    suspend fun workMedia(workId: String): List<LinkedFileEntry> {
        require(isServerId(workId))
        return request(HttpMethod.Get, "/api/v1/works/$workId/media") { decode(2 * 1024 * 1024) }
    }

    suspend fun linkedFiles(target: LinkedTarget): List<LinkedFile> = workMedia(target.workId).forTarget(target)

    suspend fun readLinkedRange(file: LinkedFile, offset: Long, length: Int): ByteArray {
        require(isServerId(file.id))
        return readRange("/api/v1/media/${file.id}/content", file.size, offset, length)
    }

    suspend fun transferLinkedFile(file: LinkedFile, start: Long, receive: (ByteArray) -> Unit) {
        require(isServerId(file.id) && file.size in 1..maximumDeviceVideo)
        require(start in 0..file.size)
        if (start == file.size) return
        val last = file.size - 1
        request(HttpMethod.Get, "/api/v1/media/${file.id}/content", expectedStatus = 206, configure = {
            header(HttpHeaders.Range, "bytes=$start-$last")
            header(HttpHeaders.AcceptEncoding, "identity")
            timeout {
                requestTimeoutMillis = 2 * 60 * 60 * 1000L
                socketTimeoutMillis = 20_000
            }
        }) {
            if (headers[HttpHeaders.ContentRange] != "bytes $start-$last/${file.size}" ||
                headers[HttpHeaders.ContentEncoding]?.equals("identity", ignoreCase = true) == false
            ) throw ViewerException(ViewerError.InvalidResponse)
            val channel = bodyAsChannel()
            var remaining = file.size - start
            while (remaining > 0) {
                val chunk = channel.readBuffer(minOf(remaining, 256 * 1024)).readByteArray()
                if (chunk.isEmpty() || chunk.size > remaining) throw ViewerException(ViewerError.DownloadFailed)
                receive(chunk)
                remaining -= chunk.size
            }
            if (channel.readBuffer(1L).readByteArray().isNotEmpty()) throw ViewerException(ViewerError.DownloadFailed)
        }
    }

    suspend fun controlMediaJob(id: String, retry: Boolean) {
        require(isServerId(id))
        request(HttpMethod.Post, "/api/v1/admin/media/jobs/$id", configure = {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("action", if (retry) "retry" else "cancel") }.toString())
        }) {
            if (decode<JsonObject>(8 * 1024)["ok"] != JsonPrimitive(true)) throw ViewerException(ViewerError.InvalidResponse)
        }
    }

    suspend fun previewServerDownload(videoId: String): String {
        require(youtubeVideoId.matches(videoId))
        return createMediaJob("/api/v1/admin/media/youtube", buildJsonObject {
            put("url", "https://www.youtube.com/watch?v=$videoId")
        })
    }

    suspend fun queueServerDownload(target: LinkedTarget, videoId: String): String {
        require(youtubeVideoId.matches(videoId))
        return createMediaJob("/api/v1/admin/media/jobs", buildJsonObject {
            put("workId", target.workId)
            put("idempotencyKey", "compose:${target.episodeId ?: target.installmentId}:$videoId")
            putJsonArray("items") {
                addJsonObject {
                    put("relativePath", "youtube/$videoId.mkv")
                    put("installmentId", target.installmentId)
                    put("episodeId", target.episodeId)
                    put("byteSize", 0)
                    put("modifiedSeconds", 0)
                    put("youtubeId", videoId)
                    put("quality", "1080")
                }
            }
        })
    }

    private suspend fun createMediaJob(path: String, body: JsonObject): String =
        request(HttpMethod.Post, path, configure = {
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }) {
            val id = (decode<JsonObject>(8 * 1024)["id"] as? JsonPrimitive)?.content
            id?.takeIf(::isServerId) ?: throw ViewerException(ViewerError.InvalidResponse)
        }

    suspend fun findSubtitles(provider: SubtitleProvider, query: SubtitleQuery): SubtitleResults {
        require(query.query.isNotBlank() && query.query.length <= 200 && query.page in 1..100)
        val path = if (provider == SubtitleProvider.OpenSubtitles) "/api/v1/subtitles/search" else "/api/v1/subtitles/subdl/search"
        return request(HttpMethod.Post, path, configure = {
            timeout { requestTimeoutMillis = 36_000; socketTimeoutMillis = 36_000 }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(query))
        }) {
            decode<SubtitleResults>(1024 * 1024).also {
                if (it.items.size > 200 || it.page !in 0..100 || it.totalPages < 0 ||
                    it.items.any { choice -> !choice.validFor(provider) }
                ) throw ViewerException(ViewerError.InvalidResponse)
            }
        }
    }

    suspend fun fetchSubtitle(provider: SubtitleProvider, choice: SubtitleChoice): ByteArray {
        require(choice.validFor(provider))
        val path = when (provider) {
            SubtitleProvider.OpenSubtitles -> "/api/v1/subtitles/${choice.fileId.content}/download"
            SubtitleProvider.SubDl -> "/api/v1/subtitles/subdl/${choice.releaseId}/${choice.fileId.content}/download"
        }
        return request(HttpMethod.Post, path, configure = {
            timeout { requestTimeoutMillis = 36_000; socketTimeoutMillis = 36_000 }
        }) {
            val bytes = boundedBytes(subtitleLimit)
            if (bytes.isEmpty() || bytes.any { it == 0.toByte() }) throw ViewerException(ViewerError.SubtitleInvalid)
            bytes
        }
    }

    suspend fun torrentSources(target: LinkedTarget, download: Boolean = false): TorrentSources =
        request(HttpMethod.Get, "/api/v1/works/${target.workId}/torrent-sources", torrent = true, configure = {
            header("Prefer", if (download) "include=torrent-download" else "include=watch-actions")
            parameter("installmentId", target.installmentId)
            target.episodeId?.let { parameter("episodeId", it) }
        }) {
            decode<TorrentSources>(64 * 1024).also {
                if (it.sources.size > 40 || it.sources.any { source -> !opaqueId(source.id) ||
                        source.downloadKey?.let(::isServerId) == false }) {
                    throw ViewerException(ViewerError.InvalidResponse)
                }
            }
        }

    suspend fun startTorrent(target: LinkedTarget, sourceId: String, download: Boolean = false): TorrentPlaybackLease {
        require(opaqueId(sourceId))
        if (accessToken != null && torrentPlaybackAvailable == false) verifyLibrary()
        if (accessToken != null && torrentPlaybackAvailable == false) {
            throw ViewerException(ViewerError.TorrentPlaybackDisabled)
        }
        val action = if (download) "torrent-download" else "torrent-playback"
        return request(HttpMethod.Post, "/api/v1/works/${target.workId}/$action", torrent = true, configure = {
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
            // The server can wait 15 seconds for a complete verified range before replying.
            if (torrent) timeout {
                requestTimeoutMillis = 20_000
                socketTimeoutMillis = 20_000
            }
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
        // The API accepts discrete variants; choose the smallest one that can fill the requested size.
        val variant = when {
            width <= 0 -> 0
            width <= 320 -> 320
            width <= 640 -> 640
            width <= 1280 -> 1280
            else -> 1920
        }
        return try {
            artworkRequests.withPermit {
                request(HttpMethod.Get, "/api/v1/artwork/$id", configure = {
                    if (artworkVariants) parameter("width", variant)
                }) { boundedBytes((if (variant == 0) 4 else 2) * 1024 * 1024) }
            }
        } catch (_: ViewerException) {
            null
        }
    }

    suspend fun artworkEditor(operation: StudioOperation, data: JsonObject): kotlinx.serialization.json.JsonElement =
        request(HttpMethod.Post, "/api/v1/admin/editor", contextualEditor = operation.isContextual ||
            operation in setOf(StudioOperation.Create, StudioOperation.Review, StudioOperation.Save),
            workEditorOperation = operation.takeIf { it == StudioOperation.Create || it == StudioOperation.WorkImport },
            episodeArtworkLookup = operation == StudioOperation.Season || operation == StudioOperation.EpisodeImages,
            configure = {
                timeout { requestTimeoutMillis = 50_000 }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("operation", operation.wire); put("data", data) }.toString())
            }) {
            decode<JsonObject>(32 * 1024 * 1024)["result"] ?: throw ViewerException(ViewerError.InvalidResponse)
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
        remembered = null
        retainCredential = null
        client.close()
    }

    private suspend fun <T> request(
        method: HttpMethod,
        path: String,
        authenticated: Boolean = true,
        expectedStatus: Int = 200,
        torrent: Boolean = false,
        tracking: Boolean = false,
        contextualEditor: Boolean = false,
        episodeArtworkLookup: Boolean = false,
        workEditorOperation: StudioOperation? = null,
        accountWrite: Boolean = false,
        serverSettings: Boolean = false,
        configure: HttpRequestBuilder.() -> Unit = {},
        consume: suspend HttpResponse.() -> T,
    ): T = transport {
        if (authenticated && path != "/api/v1/auth/logout" && expiresAt?.let { it <= Clock.System.now() + 1.minutes } == true) {
            renewalMutex.withLock {
                val credential = remembered
                if (credential != null && expiresAt?.let { it <= Clock.System.now() + 1.minutes } == true) {
                    renewSession(credential)
                }
            }
        }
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
                        "download_busy" -> ViewerError.DownloadBusy
                        "playback_busy" -> ViewerError.PlaybackBusy
                        "playback_expired" -> ViewerError.PlaybackExpired
                        else -> if (path.endsWith("/torrent-sources")) ViewerError.TorrentUnavailable
                        else ViewerError.TransferUnavailable
                    }
                } else null
                throw ViewerException(reason ?: when (it.status.value) {
                    400 -> when {
                        serverSettings -> ViewerError.SettingsInvalid
                        accountWrite && path == "/api/v1/me/password" -> ViewerError.PasswordRejected
                        episodeArtworkLookup -> it.episodeArtworkError()
                        workEditorOperation == StudioOperation.WorkImport -> ViewerError.WorkImportUnavailable
                        authenticated -> ViewerError.InvalidResponse
                        else -> ViewerError.InvalidInput
                    }
                    401 -> if (authenticated) ViewerError.Expired else ViewerError.InvalidCredentials
                    403 -> ViewerError.Forbidden
                    404 -> when {
                        serverSettings -> ViewerError.SettingsUnavailable
                        torrent && path.endsWith("/torrent-sources") && torrentPlaybackAvailable == null ->
                            if (it.errorField("code") == "target_not_found") ViewerError.NotFound else ViewerError.TorrentServerUnsupported
                        torrent && path.endsWith("/torrent-download") -> ViewerError.TorrentPlaybackDisabled
                        torrent && path.startsWith("/api/v1/torrent-playback/") -> ViewerError.PlaybackExpired
                        authenticated -> ViewerError.NotFound
                        else -> ViewerError.InvalidResponse
                    }
                    422 -> if (torrent) ViewerError.NoSourceMapping else ViewerError.InvalidResponse
                    429 -> if (path.startsWith("/api/v1/subtitles/")) ViewerError.SubtitleUnavailable else ViewerError.RateLimited
                    409 -> when {
                        serverSettings -> ViewerError.SettingsConflict
                        workEditorOperation == StudioOperation.Create && it.errorField("message")
                            ?.startsWith("يوجد عمل مطابق") == true -> ViewerError.DuplicateWork
                        contextualEditor -> ViewerError.EditorConflict
                        accountWrite -> ViewerError.AccountConflict
                        tracking -> ViewerError.ProgressConflict
                        method == HttpMethod.Post && path.substringBeforeLast('/') == "/api/v1/admin/media" &&
                            isServerId(path.substringAfterLast('/')) -> ViewerError.MediaFileConflict
                        expectedStatus == 206 -> ViewerError.InvalidResponse
                        else -> ViewerError.Connection
                    }
                    200, 416 -> if (expectedStatus == 206) ViewerError.InvalidResponse else ViewerError.Connection
                    504 -> if (torrent && expectedStatus == 206) ViewerError.TorrentBufferTimeout else ViewerError.Connection
                    502, 503 -> if (path.startsWith("/api/v1/subtitles/")) ViewerError.SubtitleUnavailable else ViewerError.Connection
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

    private suspend fun HttpResponse.errorField(key: String): String? = try {
        val payload = json.parseToJsonElement(boundedBytes(8 * 1024).decodeToString()) as? JsonObject
        (payload?.get(key) as? JsonPrimitive)?.content
    } catch (_: SerializationException) {
        null
    } catch (_: ViewerException) {
        null
    }

    private suspend fun HttpResponse.episodeArtworkError(): ViewerError =
        when (errorField("message")) {
            "مفتاح TMDB غير مفعّل." -> ViewerError.ArtworkProviderNotConfigured
            "TMDB credential rejected" -> ViewerError.ArtworkProviderRejected
            "Multiple TMDB episode groups; select a group explicitly" -> ViewerError.ArtworkEpisodeGroupAmbiguous
            "TMDB request failed", "Provider request failed", "Provider response failed", "Provider response too large",
            "Provider client unavailable", "Provider configuration unavailable" -> ViewerError.ArtworkProviderUnavailable
            else -> ViewerError.ArtworkLookupRejected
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

internal const val browsePageSize = 30

private fun HttpRequestBuilder.contextualCatalog() = header("Prefer", "include=contextual-catalog")
