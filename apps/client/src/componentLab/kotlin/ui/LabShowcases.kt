package io.nahhasio.client.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate

@Composable
internal fun ActionsShowcase() {
    var count by remember { mutableIntStateOf(0) }
    var saved by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var filters by remember { mutableStateOf(setOf("أفلام")) }
    Showcase("الأزرار", "جرّب المؤشر والضغط وTab وEnter. تُظهر الأزرار الاستجابة والتركيز المرئي.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            for ((tone, label) in ActionTone.entries.zip(listOf("أساسي", "ثانوي", "محدّد", "شفاف", "إجراء خطِر"))) {
                DesignAction(label, { count++ }, tone = tone)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            DesignAction("صغير", { count++ }, size = ActionSize.Small)
            DesignAction("كبير", { count++ }, size = ActionSize.Large)
            DesignAction("غير متاح", {}, enabled = false, icon = ViewerGlyph.Lock)
            DesignAction("حفظ", { saved = !saved }, selected = saved, icon = ViewerGlyph.Bookmark, iconOnly = true)
            DesignAction("بدء التحميل", { loading = true }, loading = loading)
            DesignAction("إعادة ضبط", { loading = false }, enabled = loading, tone = ActionTone.Ghost)
        }
        Text("الإجراءات المنفّذة: ⁦$count⁩", color = Design.current.colors.muted)
    }
    Showcase("المجموعات والتبديل", "اختيار متعدد وأزرار متجاورة وإجراء له قائمة بدائل.") {
        DesignGroupedActions(listOf("أفلام", "مسلسلات", "قصص قصيرة"), filters) {
            filters = if (it in filters) filters - it else filters + it
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DesignAction("تشغيل", { count++ }, icon = ViewerGlyph.Play)
            DesignDropdown("خيارات التشغيل", listOf(DesignMenuEntry("ابدأ من البداية"), DesignMenuEntry("تابع المشاهدة")), { count++ })
        }
    }
}

@Composable
internal fun FormsShowcase() {
    var name by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var count by remember { mutableIntStateOf(2) }
    var reminders by remember { mutableStateOf(true) }
    var track by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf("المكتبة") }
    var volume by remember { mutableFloatStateOf(.64f) }
    var range by remember { mutableStateOf(.2f.. .76f) }
    var selected by remember { mutableStateOf("الأحدث") }
    var accent by remember { mutableStateOf(Color(0xFFFF7B8F)) }
    var tags by remember { mutableStateOf(setOf("دراما")) }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    val month = LocalDate(2026, 12, 1)
    Showcase("حقول النص", "تسميات ثابتة، حالة خطأ، إظهار كلمة المرور ومسح البحث.") {
        DesignField(name, { name = it }, "الاسم", Modifier.fillMaxWidth(),
            error = if (name.length == 1) "أدخل حرفين على الأقل." else null)
        DesignField(notes, { notes = it }, "نبذة", Modifier.fillMaxWidth(), InputKind.Area)
        DesignField(password, { password = it }, "كلمة المرور", Modifier.fillMaxWidth(), InputKind.Password)
        DesignField(search, { search = it }, "البحث", Modifier.fillMaxWidth(), InputKind.Search)
        DesignField("محجوز", {}, "حقل غير متاح", Modifier.fillMaxWidth(), enabled = false)
    }
    Showcase("قيم واختيارات", "مفاتيح ثنائية، اختيار مفرد، نطاق وتحديد متعدد.") {
        DesignNumber(count, { count = it }, "عدد الحلقات", 1..12)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DesignCheck("التذكيرات", reminders, { reminders = it })
            DesignCheck("متابعة العرض", track, { track = it }, switch = true)
            DesignCheck("غير متاح", false, {}, enabled = false)
        }
        DesignRadioGroup(listOf("المكتبة", "قائمة المشاهدة"), source) { source = it }
        Text("مستوى الصوت", color = Design.current.colors.ink)
        DesignSlider("مستوى الصوت", volume, { volume = it })
        Text("نطاق التقييم", color = Design.current.colors.ink)
        DesignRange("نطاق التقييم", range) { range = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DesignPicker("ترتيب النتائج", listOf("الأحدث", "الأقدم", "العنوان"), setOf(selected), { selected = it.first() })
            DesignPicker("التصنيفات", listOf("دراما", "وثائقي", "خيال"), tags, { tags = it }, multiple = true, searchable = true)
            DesignDatePicker(date, month) { date = it }
            DesignColorPicker("اختر لونًا", accent) { accent = it }
        }
        DesignSwatches(listOf(Color(0xFFFF7B8F), Color(0xFFC9A9FF), Color(0xFFFFCE7B)), accent) { accent = it }
    }
}

@Composable
internal fun OverlaysShowcase() {
    var overlay by remember { mutableStateOf<OverlayKind?>(null) }
    var result by remember { mutableStateOf("لم يُنفّذ إجراء بعد.") }
    var query by remember { mutableStateOf("") }
    var popover by remember { mutableStateOf(false) }
    var notifications by remember { mutableStateOf(true) }
    val commands = listOf("افتح المكتبة", "البحث عن عمل", "إعدادات التشغيل", "السجل الأخير")
    Showcase("الطبقات الحوارية", "أغلق عبر Escape أو بالنقر خارج اللوحة. راقب الحركة عند تغيير الثيم.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((kind, title) in OverlayKind.entries.zip(listOf("حوار", "حوار تأكيد", "لوحة جانبية", "لوحة سفلية", "لوحة الأوامر"))) {
                DesignAction(title, { overlay = kind }, tone = ActionTone.Outline)
                DesignOverlay(overlay == kind, { overlay = null }, title, kind) {
                    if (kind == OverlayKind.Command) {
                        DesignField(query, { query = it }, "ابحث عن أمر", Modifier.fillMaxWidth(), InputKind.Search)
                        val matches = commands.filter { it.contains(query) }
                        if (matches.isEmpty()) Text("لا توجد أوامر مطابقة.", color = Design.current.colors.muted)
                        for (command in matches) DesignAction(command, { result = command; overlay = null },
                            tone = ActionTone.Secondary, modifier = Modifier.fillMaxWidth())
                    } else {
                        Text(if (kind == OverlayKind.Alert) "هل تريد تأكيد الإجراء التجريبي؟"
                            else "هذا العرض يستخدم نفس السطح ومواصفات الحركة التي توفرها مكتبة المكوّنات.",
                            color = Design.current.colors.muted)
                        if (kind == OverlayKind.Drawer || kind == OverlayKind.Sheet) {
                            DesignCheck("التذكيرات", notifications, { notifications = it }, switch = true)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DesignAction("تأكيد", { result = "تمّ التأكيد من $title"; overlay = null },
                                tone = if (kind == OverlayKind.Alert) ActionTone.Danger else ActionTone.Primary)
                            DesignAction("إلغاء", { overlay = null }, tone = ActionTone.Ghost)
                        }
                    }
                }
            }
        }
        Text(result, color = Design.current.colors.muted)
    }
    Showcase("القوائم المنبثقة", "تنقّل بالأسهم وجرّب قائمة فرعية وعناصر محددة ومعطّلة.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DesignDropdown("قائمة العمل", listOf(
                DesignMenuEntry("عرض التفاصيل", ViewerGlyph.Info, selected = true),
                DesignMenuEntry("مشاركة", ViewerGlyph.Link, children = listOf(
                    DesignMenuEntry("نسخ الرابط", ViewerGlyph.Link), DesignMenuEntry("حفظ للقراءة", ViewerGlyph.Bookmark),
                )),
                DesignMenuEntry("الحذف", ViewerGlyph.Close, enabled = false),
            ), { result = it.label })
            DesignAnchored(popover, { popover = it }, {
                DesignAction("تفضيلات سريعة", { popover = !popover }, tone = ActionTone.Outline)
            }) {
                Text("تفضيلات العرض", color = Design.current.colors.ink, modifier = Modifier.padding(8.dp))
                DesignCheck("التذكيرات", notifications, { notifications = it }, switch = true)
                DesignAction("تم", { popover = false }, tone = ActionTone.Secondary)
            }
            ViewerTooltip("تلميح عند التحويم أو التركيز") {
                DesignAction("تلميح", {}, tone = ActionTone.Ghost, icon = ViewerGlyph.Info)
            }
            DesignDropdown("قائمة سياقية", listOf(DesignMenuEntry("نسخ", ViewerGlyph.Link),
                DesignMenuEntry("إضافة إلى قائمتي", ViewerGlyph.Bookmark)), { result = it.label }, contextual = true)
        }
        DesignHoverCard("إضاءة خلفية", "بطاقة معاينة تظهر بالتحويم أو تبقى مفتوحة بالنقر.", "معاينة العمل")
    }
}

@Composable
internal fun NavigationShowcase() {
    val links = remember { listOf(
        DesignDestination("الرئيسية", ViewerGlyph.Home), DesignDestination("الأعمال", ViewerGlyph.Browse),
        DesignDestination("المفضلة", ViewerGlyph.Bookmark),
    ) }
    var active by remember { mutableStateOf(links[1]) }
    var page by remember { mutableIntStateOf(1) }
    var width by remember { mutableFloatStateOf(.45f) }
    Showcase("التبويبات والتنقّل", "التحديد نفسه يقود أشكال العرض الأفقية والعمودية.") {
        DesignBreadcrumbs(listOf("المكتبة", active.label)) { active = links.first() }
        DesignNavigation(links, active, { active = it }, DesignNavigationStyle.Tabs)
        DesignResizable(width, { width = it }, first = {
            DesignNavigation(links, active, { active = it }, DesignNavigationStyle.Sidebar)
        }, second = {
            DesignNavigation(links, active, { active = it }, DesignNavigationStyle.Rail)
        })
        DesignNavigation(links, active, { active = it }, DesignNavigationStyle.Bottom)
    }
    Showcase("ترقيم الصفحات", "زرّا السابق والتالي يعطّلان عند الوصول إلى حدود النتائج.") {
        DesignPagination(page, 8) { page = it }
    }
}

@Composable
internal fun FeedbackShowcase() {
    var expanded by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(.42f) }
    var toast by remember { mutableStateOf(false) }
    val p = Design.current.colors
    Showcase("التغذية الراجعة", "حالة فارغة، خطأ، مؤشر تحميل وتقدّم قابل للتحكم.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DesignBadge("جديد", emphasized = true)
            DesignBadge("غير متاح")
            DesignSpinner()
        }
        DesignPanel(highlighted = true) { Text("تعذّر تحميل النتائج. جرّب مجددًا.", color = p.error) }
        DesignProgress(progress)
        DesignSlider("مقدار التقدّم", progress, { progress = it })
        DesignSkeleton(Modifier.fillMaxWidth(.65f).height(18.dp))
        DesignSkeleton(Modifier.fillMaxWidth(.42f).height(12.dp))
        DesignEmpty("لا توجد عناصر", "أضف عملاً للبدء.", ViewerGlyph.Bookmark)
        DesignAction("أظهر إشعارًا", { toast = true }, tone = ActionTone.Outline)
        DesignToast(toast, "حُفظت التفضيلات.", { toast = false })
    }
    Showcase("الإفصاح والقائمة", "صفوف معلومات داخل مساحة قابلة للطي.") {
        DesignDisclosure("تفاصيل العمل", expanded, { expanded = it }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DesignListItem("عرض الحلقة", "الموسم الأول", ViewerGlyph.Play)
                ViewerDivider(color = p.line)
                DesignListItem("خيارات الصوت", "العربية · اليابانية", ViewerGlyph.Music)
            }
        }
        DesignTable(listOf("العنوان", "النوع", "الحالة"),
            listOf(listOf("عودة الضوء", "حلقة", "جديد"), listOf("مدينة الفجر", "عمل", "محفوظ")))
    }
}

@Composable
internal fun MediaShowcase() {
    var current by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableFloatStateOf(.38f) }
    val artwork = listOf(
        MediaSample("مدينة عند الفجر", "عمل · ٢٠٢٦", Color(0xFF8650C3), ViewerGlyph.Poster),
        MediaSample("عودة الضوء", "الحلقة ١٢ · ٢٤ دقيقة", Color(0xFFE26E59), ViewerGlyph.Play),
        MediaSample("أطياف بعيدة", "استوديو · ١٨ عملاً", Color(0xFF427A88), ViewerGlyph.Studio),
        MediaSample("ليلة شتوية", "عمل · ٢٠٢٥", Color(0xFF5C719C), ViewerGlyph.Poster),
    )
    Showcase("بطاقات ورفّ الوسائط", "عينات أصلية مولّدة بالأشكال لا تستخدم صورًا أو أصولًا خارجية.") {
        DesignMediaShelf(artwork, current, { current = it })
    }
    Showcase("أسطح وتشغيل", "عناصر تشغيل تفاعلية؛ الخط الزمني يسير من اليسار إلى اليمين.") {
        DesignCarousel(artwork.size, current, { current = it }) { index ->
            DesignPlayback(artwork[index], playing, { playing = !playing }, position, { position = it })
        }
    }
}
