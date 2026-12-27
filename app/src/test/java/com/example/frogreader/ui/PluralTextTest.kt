package com.example.frogreader.ui

import android.content.Context
import com.example.frogreader.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class PluralTextTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun days(count: Int) = context.pluralText(R.plurals.reading_log_days, count, count)

    private fun checkEnglish() {
        assertEquals("1 day", days(1))
        for (count in listOf(0, 2, 5, 11, 21, 22, 25, 101, 121)) assertEquals("$count days", days(count))
        assertEquals("day", context.pluralText(R.plurals.completion_days, 1))
        assertEquals("days", context.pluralText(R.plurals.completion_days, 21))
    }

    @Test
    @Config(qualifiers = "uk-rUA")
    fun `a Ukrainian phone counts in English`() {
        // Android itself takes the Ukrainian rule: this is what the helper is for.
        assertEquals("21 day", context.resources.getQuantityString(R.plurals.reading_log_days, 21, 21))
        checkEnglish()
        assertEquals("the language of the app must not be touched", "uk", context.resources.configuration.locales[0].language)
    }

    @Test
    @Config(qualifiers = "ru-rRU")
    fun `a Russian phone counts in English`() = checkEnglish()

    /** Japanese has one form for every number, so 1 came out as "1 days". */
    @Test
    @Config(qualifiers = "ja-rJP")
    fun `a Japanese phone counts in English`() = checkEnglish()

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl")
    fun `an Arabic phone counts in English with 0 to 9`() = checkEnglish()
}
