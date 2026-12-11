package io.nahhasio.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

internal enum class AppearanceTheme(val family: ThemeFamily, val dark: Boolean) {
    Dark(ThemeFamily.Refined, true),
    Light(ThemeFamily.Refined, false),
    Phantom(ThemeFamily.Phantom, true);

    fun settings() = if (this == Light) {
        DesignSettings(family = family, dark = dark, accent = Color(0xFF5C48B8))
    } else DesignSettings(family = family, dark = dark)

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
    var selected by rememberSaveable { mutableStateOf(AppearanceTheme.Phantom.name) }
    val appearance = AppearanceTheme.valueOf(selected)
    CompositionLocalProvider(LocalSelectAppearance provides { selected = it.name }) {
        DesignTheme(appearance.settings(), family, content)
    }
}

internal val nahhasioIndigo = Color(0xFF665BFF)
internal val viewerLine = Color.White.copy(alpha = .10f)
