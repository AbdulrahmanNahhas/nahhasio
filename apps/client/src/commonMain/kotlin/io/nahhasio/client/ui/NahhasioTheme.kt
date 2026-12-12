package io.nahhasio.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import io.nahhasio.client.rememberDevicePreference
import kotlinx.serialization.Serializable

@Serializable
internal enum class AppearanceTheme(val family: ThemeFamily, val dark: Boolean) {
    Dark(ThemeFamily.Refined, true),
    Light(ThemeFamily.Refined, false),
    Phantom(ThemeFamily.Phantom, true);

    fun settings() = when (this) {
        Dark -> DesignSettings(family = family, dark = dark, accent = Color.White, radius = 24)
        Light -> DesignSettings(family = family, dark = dark, accent = Color(0xFF4355C5), radius = 24)
        Phantom -> DesignSettings(family = family, dark = dark)
    }

    companion object {
        fun current(settings: DesignSettings): AppearanceTheme = when {
            settings.family == ThemeFamily.Phantom -> Phantom
            settings.dark -> Dark
            else -> Light
        }
    }
}

internal val LocalSelectAppearance = staticCompositionLocalOf<(AppearanceTheme) -> Unit> { {} }

@Composable
internal fun NahhasioTheme(family: FontFamily, content: @Composable () -> Unit) {
    val (appearance, select) = rememberDevicePreference("appearance", AppearanceTheme.Phantom, AppearanceTheme.serializer())
    CompositionLocalProvider(LocalSelectAppearance provides select) {
        DesignTheme(appearance.settings(), family, content)
    }
}

internal val nahhasioIndigo = Color(0xFF665BFF)
internal val viewerLine = Color.White.copy(alpha = .10f)
