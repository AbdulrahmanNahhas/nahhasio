package io.nahhasio.client

import java.util.Locale

internal actual fun studioLanguageName(code: String): String {
    val locale = Locale.forLanguageTag(code.trim().replace('_', '-'))
    return locale.getDisplayLanguage(Locale.forLanguageTag("ar"))
        .takeIf { it.isNotBlank() && !it.equals(locale.language, ignoreCase = true) }
        ?: "لغة غير معروفة"
}

internal actual fun contextAvailableLanguages(): List<ContextLanguage> {
    val arabic = Locale.forLanguageTag("ar")
    return Locale.getISOLanguages().map { code ->
        val locale = Locale.forLanguageTag(code)
        ContextLanguage(code, locale.getDisplayLanguage(arabic), locale.getDisplayLanguage(Locale.ENGLISH))
    }.sortedBy(ContextLanguage::name)
}

internal actual fun contextLanguageFlag(code: String): String {
    val locale = Locale.forLanguageTag(code)
    val region = locale.country.ifBlank {
        when (locale.language) {
            "ar" -> "SA"; "en" -> "GB"; "ja" -> "JP"; "ko" -> "KR"; "zh" -> "CN"
            "hi" -> "IN"; "uk" -> "UA"; "he" -> "IL"; "fa" -> "IR"; "ur" -> "PK"
            "sv" -> "SE"; "el" -> "GR"; "vi" -> "VN"; "da" -> "DK"; "cs" -> "CZ"
            "de", "es", "fr", "it", "pt", "ru", "tr", "id", "th", "nl", "pl", "fi", "hu", "ro" ->
                locale.language.uppercase(Locale.ROOT)
            else -> ""
        }
    }
    return if (region.length == 2 && region.all { it in 'A'..'Z' }) buildString {
        region.forEach { appendCodePoint(0x1F1E6 + (it - 'A')) }
    } else "🌐"
}
