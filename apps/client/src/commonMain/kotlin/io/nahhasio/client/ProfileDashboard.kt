package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.ProfileEntry
import io.nahhasio.client.ui.*

@Composable
internal fun ProfileHero(
    name: String, bio: String, avatar: String?, joinedAt: String?, background: String?,
    model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?, back: () -> Unit,
    edit: (() -> Unit)?, changeAvatar: (() -> Unit)?,
) {
    val design = Design.current
    val p = design.colors
    val art by rememberCatalogBitmapId(background?.takeIf(::isServerId), 320, model, decode)
    BoxWithConstraints(Modifier.fillMaxWidth().clip(design.shape(SurfaceKind.Banner))) {
        val compact = maxWidth < 610.dp
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(
            p.raised, p.panel, p.accent.copy(alpha = .14f), p.panel,
        ))))
        art?.let {
            Image(it, null, Modifier.matchParentSize().alpha(.16f).blur(36.dp), contentScale = ContentScale.Crop)
        }
        val controls: @Composable () -> Unit = {
            if (edit != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DesignAction("تعديل الملف", edit, tone = ActionTone.Secondary, size = ActionSize.Small, icon = ViewerGlyph.Settings)
                changeAvatar?.let {
                    DesignAction("تغيير الصورة", it, tone = ActionTone.Secondary, size = ActionSize.Small, icon = ViewerGlyph.Artwork)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(if (compact) 14.dp else 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DesignAction("رجوع", back, tone = ActionTone.Ghost, size = ActionSize.Small, icon = ViewerGlyph.Back, iconOnly = true)
                Text(if (edit != null) "ملفي الشخصي" else "الملف الشخصي", Modifier.weight(1f), color = p.muted,
                    style = MaterialTheme.typography.labelLarge)
                if (!compact) controls()
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                AccountAvatar(avatar, model, decode, Modifier.size(if (compact) 68.dp else 92.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("⁨$name⁩", Modifier.semantics { heading() }, color = p.ink, style = MaterialTheme.typography.headlineMedium)
                    joinedAt?.let {
                        val date = calendarDate(it)?.calendarLabel() ?: it
                        Text("عضو منذ ⁨$date⁩", color = p.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (bio.isNotBlank()) Text("⁨$bio⁩", color = p.ink, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (compact) controls()
        }
    }
}

@Composable
internal fun ProfileViewingDashboard(
    activity: ViewingActivity, layout: ViewerLayout, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?,
    enabled: Boolean, manage: (ProfileEntry) -> Unit,
) {
    val recent: @Composable () -> Unit = {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val tileWidth = when {
                maxWidth >= 590.dp -> (maxWidth - 36.dp) / 3.5f
                maxWidth >= 420.dp -> (maxWidth - 24.dp) / 2.5f
                else -> (maxWidth - 12.dp) / 2.15f
            }
            if (activity.recent.isEmpty()) {
                DesignPanel {
                    ViewerIcon(ViewerGlyph.Clock, Design.current.colors.accent)
                    Text("آخر المشاهدات المكتملة", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    Text("تظهر هنا آخر الحلقات والأفلام التي أنهيت مشاهدتها.", color = Design.current.colors.muted)
                }
            } else {
                ViewerShelf("آخر المشاهدات المكتملة", layout, inset = 0.dp, gap = 12.dp) {
                    items(activity.recent, key = { it.id }) { entry ->
                        PersonalWorkCard(entry, PersonalSection.Watched, model, decode, enabled,
                            Modifier.width(tileWidth.coerceIn(118.dp, 238.dp)), manage = { manage(entry) })
                    }
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 790.dp) {
            val calendarWidth = (maxWidth * .38f).coerceIn(326.dp, 455.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Box(Modifier.weight(1f)) { recent() }
                ProfileActivityPanel(activity, Modifier.width(calendarWidth))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                recent()
                ProfileActivityPanel(activity, Modifier.fillMaxWidth())
            }
        }
    }
}
