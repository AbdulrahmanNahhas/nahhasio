package io.nahhasio.client

import java.util.Locale

internal actual fun contextCountries(): List<ContextCountry> {
    val arabic = Locale.forLanguageTag("ar")
    return Locale.getISOCountries().map { code ->
        val locale = Locale.Builder().setRegion(code).build()
        val flag = buildString { code.forEach { appendCodePoint(0x1F1E6 + (it - 'A')) } }
        ContextCountry(code, locale.getDisplayCountry(arabic), locale.getDisplayCountry(Locale.ENGLISH), flag)
    }.sortedBy(ContextCountry::name)
}
