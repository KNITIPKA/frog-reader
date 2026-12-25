package com.example.frogreader.ui

import android.content.res.Configuration
import android.os.LocaleList
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * The app speaks English, so its numbers are written with 0-9 on every phone. On an Arabic or Persian one
 * `getString` would put "٢٤" into some labels while others said "24". Null when the phone writes 0-9 anyway.
 */
internal fun latinDigits(configuration: Configuration): Configuration? {
    val locales = List(configuration.locales.size()) { configuration.locales[it] }
    if (locales.firstOrNull()?.writesLatinDigits() != false) return null
    return Configuration().apply {
        // Nothing but the language is replaced: a fresh configuration carries a text size of its own.
        fontScale = 0f
        setLocales(LocaleList(*locales.map { it.withLatinDigits() }.distinct().toTypedArray()))
    }
}

private fun Locale.writesLatinDigits() = DecimalFormatSymbols.getInstance(this).zeroDigit == '0'

private fun Locale.withLatinDigits(): Locale =
    Locale.Builder().setLocale(this).setUnicodeLocaleKeyword("nu", "latn").build()
