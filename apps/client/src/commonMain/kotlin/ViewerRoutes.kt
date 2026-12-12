package io.nahhasio.client

import io.nahhasio.client.ui.ViewerGlyph
internal enum class ViewerDestination(val label: String, val glyph: ViewerGlyph) {
    Home("الرئيسية", ViewerGlyph.Home),
    Browse("تصفّح المكتبة", ViewerGlyph.Browse),
    Search("البحث", ViewerGlyph.Search),
    Calendar("تقويم المكتبة", ViewerGlyph.Calendar),
    Planets("الكواكب", ViewerGlyph.Orbit),
    Episodes("الحلقات", ViewerGlyph.Episodes),
    Trailers("الشارات والأغاني", ViewerGlyph.Music),
    Studios("الاستوديوهات", ViewerGlyph.Studio),
    Awards("الجوائز", ViewerGlyph.Award),
    People("الصنّاع", ViewerGlyph.People),
    Library("مكتبتي", ViewerGlyph.Browse),
    Saved("الأعمال المحفوظة", ViewerGlyph.Browse),
    DeviceSaved("المحفوظ على هذا الجهاز", ViewerGlyph.Bookmark),
    History("نشاط المشاهدة", ViewerGlyph.Reset),
    Collections("المفضلة والمجموعات", ViewerGlyph.Star),
    Downloads("التنزيلات", ViewerGlyph.Download),
    DeviceDownloads("تنزيلات هذا الجهاز", ViewerGlyph.Download),
    ServerDownloads("تنزيلات خادم المنزل", ViewerGlyph.Download),
    Profile("ملفي الشخصي", ViewerGlyph.Account),
    Settings("الإعدادات", ViewerGlyph.Settings),
    About("حول نحّاسيو والتحديثات", ViewerGlyph.Info),
    Watch("المشاهدة", ViewerGlyph.Play),
    Directory("صفحات المكتبة", ViewerGlyph.More),
}

internal val viewerRailDestinations = listOf(
    ViewerDestination.Home, ViewerDestination.Browse, ViewerDestination.Search,
    ViewerDestination.Calendar, ViewerDestination.Planets,
    ViewerDestination.Episodes, ViewerDestination.Trailers, ViewerDestination.Studios,
    ViewerDestination.Awards, ViewerDestination.People, ViewerDestination.Library,
)

internal val viewerAccountDestinations = listOf(
    ViewerDestination.Profile, ViewerDestination.Settings, ViewerDestination.Downloads,
    ViewerDestination.Directory,
)

internal val viewerDirectoryGroups = listOf(
    "ابدأ من هنا" to viewerRailDestinations.take(3),
    "استكشف المكتبة" to viewerRailDestinations.drop(3).filterNot { it == ViewerDestination.Library },
    "مساحتك" to listOf(ViewerDestination.Library, ViewerDestination.Downloads, ViewerDestination.Profile,
        ViewerDestination.Settings, ViewerDestination.Watch),
)

internal fun ViewerDestination.childDestinations() = when (this) {
    ViewerDestination.Directory -> viewerDirectoryGroups.flatMap { it.second }
    ViewerDestination.Downloads -> listOf(ViewerDestination.DeviceDownloads, ViewerDestination.ServerDownloads)
    ViewerDestination.Library -> listOf(ViewerDestination.DeviceSaved, ViewerDestination.Saved, ViewerDestination.History, ViewerDestination.Collections)
    ViewerDestination.Calendar -> listOf(ViewerDestination.Episodes)
    ViewerDestination.Episodes -> listOf(ViewerDestination.Calendar)
    ViewerDestination.Settings -> listOf(ViewerDestination.About)
    ViewerDestination.Watch -> listOf(ViewerDestination.Browse, ViewerDestination.History)
    else -> emptyList()
}

internal enum class ViewerDetail(val parent: ViewerDestination, val label: String) {
    Planet(ViewerDestination.Planets, "الكوكب"),
    Person(ViewerDestination.People, "الصانع"),
    Studio(ViewerDestination.Studios, "الاستوديو"),
    Award(ViewerDestination.Awards, "أرشيف الجائزة"),
    WorkClips(ViewerDestination.Trailers, "شارات وإعلانات العمل"),
    Profile(ViewerDestination.Profile, "الملف الشخصي"),
}

internal sealed interface ViewerRoute {
    val destination: ViewerDestination

    data class Page(override val destination: ViewerDestination) : ViewerRoute
    @ConsistentCopyVisibility
    data class Detail private constructor(val kind: ViewerDetail, val id: String, val title: String?) : ViewerRoute {
        override val destination get() = kind.parent

        companion object {
            private val awardSlug = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N} _.-]{0,199}")

            fun of(kind: ViewerDetail, id: String, title: String?): Detail? {
                val valid = when (kind) {
                    ViewerDetail.Award -> awardSlug.matches(id)
                    else -> isServerId(id)
                }
                return if (valid) Detail(kind, id, title?.trim()?.take(160)?.takeIf(String::isNotEmpty)) else null
            }
        }
    }
}

/** Navigation and its position within the existing work/episode flow, scoped to this session. */
internal data class ViewerLocation(
    val route: ViewerRoute = ViewerRoute.Page(ViewerDestination.Browse),
    val work: WorkRoute? = null,
)
