package io.nahhasio.client.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

private enum class Gallery(val title: String, val detail: String, val glyph: ViewerGlyph, val index: String) {
    Foundations("الأسس", "الألوان والخطوط والأشكال والحركة", ViewerGlyph.Layers, "01"),
    Actions("الإجراءات", "أزرار وتبديلات ومجموعات", ViewerGlyph.Tick, "02"),
    Forms("النماذج", "حقول واختيارات ومفاتيح", ViewerGlyph.Settings, "03"),
    Overlays("الطبقات والقوائم", "حوارات وألواح وقوائم سياقية", ViewerGlyph.More, "04"),
    Navigation("التنقّل", "تبويبات ومسارات وصفحات", ViewerGlyph.Browse, "05"),
    Feedback("الحالات والعرض", "تنبيهات وبطاقات وقوائم", ViewerGlyph.Info, "06"),
    Media("الوسائط", "بطاقات ورفوف وتحكم بالتشغيل", ViewerGlyph.Play, "07"),
}

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication, title = "نحاسيو · مختبر المكوّنات",
        state = rememberWindowState(width = 1180.dp, height = 800.dp),
    ) {
        var settings by remember { mutableStateOf(DesignSettings()) }
        DesignTheme(settings, rememberDesktopTypography()) {
            Workbench(settings) { settings = it }
        }
    }
}

@Composable
private fun Workbench(settings: DesignSettings, change: (DesignSettings) -> Unit) {
    val theme = Design.current
    val p = theme.colors
    var gallery by remember { mutableStateOf(Gallery.Foundations) }
    var query by remember { mutableStateOf("") }
    var compact by remember { mutableStateOf(false) }
    var customize by remember { mutableStateOf(false) }
    var navMenu by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().background(p.canvas)) {
        val wide = maxWidth >= 810.dp
        Column {
            Row(
                Modifier.fillMaxWidth().background(p.panel).padding(horizontal = if (wide) 24.dp else 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("نحاسيو  /  مختبر المكوّنات", color = p.ink, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (wide) Text("بيئة عمل نظام التصميم", color = p.muted, style = MaterialTheme.typography.labelMedium)
                }
                if (wide) DesignGroupedActions(listOf("Refined", "Phantom"),
                    setOf(if (theme.phantom) "Phantom" else "Refined"), {
                        change(settings.copy(family = if (it == "Phantom") ThemeFamily.Phantom else ThemeFamily.Refined))
                    })
                else DesignAction("الأقسام", { navMenu = true }, tone = ActionTone.Outline, icon = ViewerGlyph.Browse, iconOnly = true)
                DesignAction("عرض هاتف", { compact = !compact }, tone = ActionTone.Ghost, selected = compact,
                    icon = ViewerGlyph.Table, iconOnly = true)
                DesignAction("إعدادات المظهر", { customize = true }, tone = ActionTone.Outline,
                    icon = ViewerGlyph.Settings, iconOnly = true)
            }
            ViewerDivider(color = p.line)
            Row(Modifier.fillMaxSize()) {
                if (wide) {
                    Column(Modifier.width(232.dp).fillMaxHeight().background(p.panel).verticalScroll(rememberScrollState()).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DesignField(query, { query = it }, "بحث في المكوّنات", kind = InputKind.Search)
                        GalleryLinks(gallery, query) { gallery = it }
                    }
                    Box(Modifier.fillMaxHeight().width(1.dp).background(p.line))
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    val m = theme.motion
                    AnimatedContent(
                        targetState = gallery,
                        modifier = Modifier.widthIn(max = if (compact) 420.dp else 940.dp).fillMaxSize(),
                        transitionSpec = {
                            if (m.enter == 0) EnterTransition.None togetherWith ExitTransition.None
                            else if (theme.phantom) {
                                (slideInHorizontally(tween(m.enter, easing = m.curve)) { it / 5 } + fadeIn(tween(100)))
                                    .togetherWith(slideOutHorizontally(tween(m.exit)) { -it / 5 } + fadeOut(tween(m.exit)))
                            } else slideInVertically(tween(m.enter, easing = m.curve)) { m.travel }
                                .plus(fadeIn(tween(m.enter))).togetherWith(fadeOut(tween(m.exit)))
                        },
                        label = "Gallery change",
                    ) { page ->
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(if (compact || !wide) 14.dp else 24.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            GalleryHeading(page, compact)
                            when (page) {
                                Gallery.Foundations -> FoundationsShowcase(settings, change)
                                Gallery.Actions -> ActionsShowcase()
                                Gallery.Forms -> FormsShowcase()
                                Gallery.Overlays -> OverlaysShowcase()
                                Gallery.Navigation -> NavigationShowcase()
                                Gallery.Feedback -> FeedbackShowcase()
                                Gallery.Media -> MediaShowcase()
                            }
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }
        }
        DesignOverlay(customize, { customize = false }, "إعدادات المظهر", OverlayKind.Drawer) {
            Appearance(settings, change)
        }
        DesignOverlay(navMenu, { navMenu = false }, "أقسام المختبر", OverlayKind.Drawer) {
            DesignField(query, { query = it }, "بحث في المكوّنات", kind = InputKind.Search)
            GalleryLinks(gallery, query) { gallery = it; navMenu = false }
        }
    }
}

@Composable
private fun ColumnScope.GalleryLinks(active: Gallery, query: String, select: (Gallery) -> Unit) {
    val p = Design.current.colors
    Text("مكتبة المكوّنات", color = p.muted, style = MaterialTheme.typography.labelMedium)
    val results = Gallery.entries.filter { "${it.title} ${it.detail} ${it.name}".contains(query.trim(), ignoreCase = true) }
    if (results.isEmpty()) Text("لا توجد نتائج.", color = p.muted)
    for (page in results) {
        DesignAction(page.title, { select(page) }, Modifier.fillMaxWidth(), tone = ActionTone.Ghost,
            icon = page.glyph, selected = page == active)
    }
}

@Composable
private fun GalleryHeading(page: Gallery, compact: Boolean) {
    val t = Design.current
    val p = t.colors
    val shape = t.shape(SurfaceKind.Banner)
    Box {
        if (t.phantom) Box(Modifier.matchParentSize().offset((-7).dp, 7.dp).background(p.accent, t.shape(SurfaceKind.Banner, 1)))
        Box(Modifier.fillMaxWidth().clip(shape).background(Brush.horizontalGradient(
            if (t.phantom) listOf(Color(0xFFF9EDE5), Color(0xFFFFF8F3))
            else listOf(p.panel, androidx.compose.ui.graphics.lerp(p.panel, p.accent, .16f)),
        )).border(1.dp, p.line, shape)) {
            if (t.phantom) Canvas(Modifier.matchParentSize()) {
                val width = size.width
                val height = size.height
                drawPath(Path().apply {
                    moveTo(0f, 0f)
                    lineTo(width * .29f, 0f)
                    lineTo(width * .18f, height)
                    lineTo(0f, height)
                    close()
                }, p.accent.copy(alpha = .8f))
                val step = 9.dp.toPx()
                for (column in 0..18) for (row in 0..12) {
                    val x = column * step
                    val y = row * step
                    if (x + y * .42f < width * .23f) {
                        drawCircle(Color(0xFF170E15).copy(alpha = .37f), step * .14f, Offset(x, y))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = if (compact) 18.dp else 28.dp, vertical = 23.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val ink = if (t.phantom) Color(0xFF170E15) else p.ink
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (t.phantom) "PHANTOM  /  SYSTEM LAB" else "NAHHASIO REFINED  /  SYSTEM LAB",
                    color = if (t.phantom) Color(0xFF9C1230) else p.muted, style = MaterialTheme.typography.labelMedium)
                Text(page.title, Modifier.semantics { heading() }, color = ink,
                    style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displaySmall)
                Text(page.detail, color = if (t.phantom) ink else p.muted, style = MaterialTheme.typography.bodyMedium)
            }
                if (!compact) Text("⁦${page.index}⁩", color = ink, style = MaterialTheme.typography.displaySmall)
            }
        }
    }
}

private val accents = listOf(Color(0xFFA69AFF), Color(0xFF76D7AE), Color(0xFFFF9E83), Color(0xFF8FBBFF), Color(0xFFE694BF))
private val surfaces = listOf(Color(0xFF15131B), Color(0xFF343E5B), Color(0xFF513749), Color(0xFF364F47), Color(0xFF624A36))

@Composable
private fun Appearance(settings: DesignSettings, change: (DesignSettings) -> Unit) {
    val p = Design.current.colors
    DesignGroupedActions(listOf("Refined", "Phantom"),
        setOf(if (settings.family == ThemeFamily.Phantom) "Phantom" else "Refined"), {
            change(settings.copy(family = if (it == "Phantom") ThemeFamily.Phantom else ThemeFamily.Refined))
        })
    DesignCheck("تقليل الحركة", settings.reducedMotion, { change(settings.copy(reducedMotion = it)) }, switch = true)
    if (settings.family == ThemeFamily.Refined) {
        DesignCheck("الوضع الداكن", settings.dark, { change(settings.copy(dark = it)) }, switch = true)
        Text("لون التمييز", color = p.ink)
        DesignSwatches(accents, settings.accent) { change(settings.copy(accent = it)) }
        DesignColorPicker("لون تمييز مخصّص", settings.accent) { change(settings.copy(accent = it)) }
        Text("صبغة الخلفية", color = p.ink)
        DesignSwatches(surfaces, settings.canvas) { change(settings.copy(canvas = it)) }
        DesignColorPicker("خلفية مخصّصة", settings.canvas) { change(settings.copy(canvas = it)) }
        Text("استدارة الحواف · ⁦${settings.radius}dp⁩", color = p.ink)
        DesignSlider("استدارة الحواف", settings.radius / 30f, { change(settings.copy(radius = (it * 30).toInt())) })
    } else {
        Text("واجهة عالية التباين بطبقات مائلة وحركة أفقية حادة.", color = p.muted)
    }
}

@Composable
private fun FoundationsShowcase(settings: DesignSettings, change: (DesignSettings) -> Unit) {
    val t = Design.current
    val p = t.colors
    var replay by remember { mutableIntStateOf(0) }
    Showcase("المظهر المباشر", "تحكم في الألوان والاستدارة والحركة، وشاهد النتيجة في المختبر كله.") {
        Appearance(settings, change)
    }
    Showcase("ألوان دلالية", "قيم مشتركة للسطح والنص والإجراء والخطأ.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((label, color) in listOf("خلفية" to p.canvas, "سطح" to p.panel, "مرتفع" to p.raised, "تمييز" to p.accent,
                "نص" to p.ink, "ثانوي" to p.muted, "حدّ" to p.line, "خطأ" to p.error)) {
                Column(Modifier.width(74.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth().height(40.dp).background(color, t.shape(SurfaceKind.Control))
                        .border(1.dp, p.line, t.shape(SurfaceKind.Control)))
                    Text(label, color = p.muted, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    Showcase("الخط والهندسة والحركة", "أشكال ثابتة تتبدّل باختلاف الثيم؛ العينات قابلة لإعادة التشغيل.") {
        Text("حكاية تبدأ هنا", color = p.ink, style = MaterialTheme.typography.headlineMedium)
        Text("النص الجاري • شتاء ٢٠٢٦ • ⁦Aa 123⁩", color = p.muted, style = MaterialTheme.typography.bodyLarge)
        DesignAction("أعد تشغيل الحركة", { replay++ }, icon = ViewerGlyph.Play, tone = ActionTone.Outline)
        AnimatedContent(replay, transitionSpec = {
            if (t.motion.selection == 0) EnterTransition.None togetherWith ExitTransition.None
            else slideInHorizontally(tween(t.motion.selection, easing = t.motion.curve)) { if (t.phantom) it else it / 6 }
                .togetherWith(slideOutHorizontally(tween(t.motion.exit)) { -it })
        }, label = "Motion replay") { frame ->
            Box(Modifier.width(208.dp).height(44.dp).background(p.accent, t.shape(SurfaceKind.Card, frame)),
                contentAlignment = Alignment.Center) {
                Text("حركة الاختيار · ⁦${frame + 1}⁩", color = p.onAccent)
            }
        }
    }
}

@Composable
internal fun Showcase(title: String, detail: String, content: @Composable ColumnScope.() -> Unit) {
    val p = Design.current.colors
    DesignPanel {
        Text(title, Modifier.semantics { heading() }, color = p.ink, style = MaterialTheme.typography.titleLarge)
        Text(detail, color = p.muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(2.dp))
        content()
    }
}
