package io.nahhasio.client

private val catalogMarks = Regex("[ـً-ٰٟ]")
private val catalogSeparators = Regex("[\\s\\p{P}]+")
private const val catalogVariants = "أإآٱى٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹"
private const val catalogLetters = "ااااي01234567890123456789"

internal fun normalizeCatalogQuery(value: String): String = value.lowercase().replace(catalogMarks, "")
    .map { char -> catalogVariants.indexOf(char).let { if (it < 0) char else catalogLetters[it] } }
    .joinToString("").replace(catalogSeparators, " ").trim()
