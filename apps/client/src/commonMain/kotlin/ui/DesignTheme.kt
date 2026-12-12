package io.nahhasio.client.ui

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal enum class ThemeFamily { Refined, Phantom }
internal enum class SurfaceKind { Control, Card, Overlay, Banner, Media }

@Immutable
internal data class DesignSettings(
    val family: ThemeFamily = ThemeFamily.Phantom,
    val dark: Boolean = true,
    val accent: Color = Color(0xFFA69AFF),
    val canvas: Color = Color(0xFF15131B),
    val radius: Int = 16,
    val reducedMotion: Boolean = false,
)

@Immutable
internal data class DesignColors(
    val canvas: Color,
    val panel: Color,
    val raised: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val error: Color,
    val scrim: Color,
)

@Immutable
internal data class DesignMotion(
    val feedback: Int,
    val selection: Int,
    val enter: Int,
    val exit: Int,
    val travel: Int,
    val hoverScale: Float,
    val pressScale: Float,
    val rotation: Float,
    val curve: Easing,
)

@Immutable
internal data class DesignThemeValues(
    val settings: DesignSettings,
    val colors: DesignColors,
    val motion: DesignMotion,
) {
    val phantom get() = settings.family == ThemeFamily.Phantom

    fun buttonShape(variant: Int = 0): Shape = if (phantom) shape(SurfaceKind.Control, variant) else CircleShape

    fun shape(kind: SurfaceKind, variant: Int = 0): Shape {
        if (!phantom) {
            val radius = settings.radius.coerceIn(0, 30)
            return RoundedCornerShape((if (kind == SurfaceKind.Control) radius * .65f else radius.toFloat()).dp)
        }
        // Fixed silhouettes, mirrored in RTL. Variants remain stable through recomposition.
        return GenericShape { size, direction ->
            val w = size.width
            val h = size.height
            val notch = if (kind == SurfaceKind.Control) minOf(w * .14f, h * .25f)
                else minOf(w * .055f, h * .10f)
            val variation = if (variant % 2 == 0) 1f else .48f
            fun x(value: Float) = if (direction == LayoutDirection.Rtl) w - value else value
            if (kind == SurfaceKind.Overlay) {
                val corner = minOf(w * .035f, h * .068f)
                moveTo(x(corner), 0f)
                lineTo(x(w), 0f)
                lineTo(x(w - corner * .24f), h - corner * .18f)
                lineTo(x(corner * .22f), h)
                lineTo(x(0f), corner)
                close()
                return@GenericShape
            }
            if (kind == SurfaceKind.Media) {
                when (variant.mod(3)) {
                    0 -> {
                        moveTo(x(w * .075f), h * .045f)
                        lineTo(x(w), 0f)
                        lineTo(x(w * .975f), h * .91f)
                        lineTo(x(w * .075f), h)
                        lineTo(x(0f), h * .17f)
                    }
                    1 -> {
                        moveTo(x(w * .028f), 0f)
                        lineTo(x(w * .93f), h * .065f)
                        lineTo(x(w), h * .22f)
                        lineTo(x(w * .97f), h)
                        lineTo(x(0f), h * .92f)
                    }
                    else -> {
                        moveTo(x(0f), h * .04f)
                        lineTo(x(w * .89f), 0f)
                        lineTo(x(w), h * .16f)
                        lineTo(x(w * .94f), h * .94f)
                        lineTo(x(w * .06f), h)
                    }
                }
                close()
                return@GenericShape
            }
            if (kind == SurfaceKind.Card && variant.mod(3) == 2) {
                moveTo(x(0f), 0f)
                lineTo(x(w - notch), notch * .22f)
                lineTo(x(w), notch * 1.12f)
                lineTo(x(w - notch * .38f), h)
                lineTo(x(notch * .5f), h - notch * .22f)
                close()
                return@GenericShape
            }
            moveTo(x(notch * variation), notch * .25f)
            lineTo(x(w), 0f)
            lineTo(x(w - notch * .38f), h - notch * .55f)
            lineTo(x(notch * .36f), h)
            lineTo(x(0f), notch * 1.15f)
            close()
        }
    }
}

private val LocalDesignTheme = staticCompositionLocalOf<DesignThemeValues> { error("DesignTheme is missing") }

internal object Design {
    val current: DesignThemeValues
        @Composable @ReadOnlyComposable get() = LocalDesignTheme.current
}

internal fun resolveDesignTheme(settings: DesignSettings): DesignThemeValues {
    val phantom = settings.family == ThemeFamily.Phantom
    val dark = settings.dark || phantom
    val restrainedCanvas = lerp(
        if (dark) Color(0xFF111017) else Color(0xFFF9F7FC),
        settings.canvas, if (dark) .43f else .10f,
    )
    val accent = if (phantom) Color(0xFFFF254D) else settings.accent
    val onAccent = if (accent.luminance() > .179f) Color.Black else Color.White
    val colors = when {
        phantom -> DesignColors(
            Color(0xFF100D10), Color(0xFF1E171D), Color(0xFF302128), Color(0xFFFFF8F3),
            Color(0xFFD8BFC6), Color(0xFF69545C), accent, onAccent, Color(0xFFFF7891), Color(0xD9000000),
        )
        dark -> DesignColors(
            restrainedCanvas, lerp(restrainedCanvas, Color.White, .055f), lerp(restrainedCanvas, Color.White, .11f),
            Color(0xFFF8F4FD), Color(0xFFC4BACE), Color(0xFF50485B), accent, onAccent,
            Color(0xFFFF9DA9), Color(0xB907060A),
        )
        else -> DesignColors(
            restrainedCanvas, Color(0xFFFFFFFF), Color(0xFFF0EAF5), Color(0xFF211829),
            Color(0xFF62536A), Color(0xFFC9BDCF), accent, onAccent, Color(0xFFA41639), Color(0x801C1424),
        )
    }
    val curve = if (phantom) CubicBezierEasing(.15f, .8f, .28f, 1f) else CubicBezierEasing(.2f, .7f, .25f, 1f)
    val motion = when {
        settings.reducedMotion -> DesignMotion(0, 0, 0, 0, 0, 1f, 1f, 0f, curve)
        phantom -> DesignMotion(105, 250, 300, 180, 62, 1.045f, .92f, 4f, curve)
        else -> DesignMotion(130, 195, 230, 160, 20, 1.014f, .975f, 0f, curve)
    }
    return DesignThemeValues(settings, colors, motion)
}

@Composable
internal fun DesignTheme(settings: DesignSettings, font: FontFamily, content: @Composable () -> Unit) {
    val values = remember(settings) { resolveDesignTheme(settings) }
    val colors = values.colors
    val scheme = if (settings.dark || values.phantom) darkColorScheme() else lightColorScheme()
    val base = Typography()
    val headingWeight = if (values.phantom) FontWeight.Bold else FontWeight.SemiBold
    val shapes = if (values.phantom) Shapes() else Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape((settings.radius * .75f).dp),
        large = RoundedCornerShape(settings.radius.dp),
        extraLarge = RoundedCornerShape((settings.radius + 8).dp),
    )
    val typography = base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = font, fontWeight = headingWeight),
        displayMedium = base.displayMedium.copy(fontFamily = font, fontWeight = headingWeight),
        displaySmall = base.displaySmall.copy(fontFamily = font, fontWeight = headingWeight),
        headlineLarge = base.headlineLarge.copy(fontFamily = font, fontWeight = headingWeight),
        headlineMedium = base.headlineMedium.copy(fontFamily = font, fontWeight = headingWeight),
        headlineSmall = base.headlineSmall.copy(fontFamily = font, fontWeight = headingWeight),
        titleLarge = base.titleLarge.copy(fontFamily = font, fontWeight = headingWeight),
        titleMedium = base.titleMedium.copy(fontFamily = font, fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontFamily = font, fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(fontFamily = font),
        bodyMedium = base.bodyMedium.copy(fontFamily = font),
        bodySmall = base.bodySmall.copy(fontFamily = font),
        labelLarge = base.labelLarge.copy(fontFamily = font, fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.copy(fontFamily = font),
        labelSmall = base.labelSmall.copy(fontFamily = font),
    )
    CompositionLocalProvider(LocalDesignTheme provides values, LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(scheme.copy(
            background = colors.canvas, onBackground = colors.ink, surface = colors.panel, onSurface = colors.ink,
            surfaceVariant = colors.raised, onSurfaceVariant = colors.muted, primary = colors.accent,
            onPrimary = colors.onAccent, secondaryContainer = colors.raised, onSecondaryContainer = colors.ink,
            primaryContainer = if (values.phantom) Color(0xFF581024) else lerp(colors.panel, colors.accent, .24f),
            onPrimaryContainer = colors.ink, secondary = colors.muted, onSecondary = colors.canvas,
            tertiary = colors.ink, onTertiary = colors.canvas, surfaceTint = colors.accent,
            outline = colors.line, outlineVariant = colors.line, error = colors.error, scrim = colors.scrim,
        ), shapes = shapes, typography = typography, content = content)
    }
}
