package com.example.frogreader.ui

import android.content.res.Configuration
import android.os.LocaleList
import android.view.View
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LatinDigitsTest {

    private fun phone(vararg tags: String) = Configuration().apply {
        setLocales(LocaleList(*tags.map(Locale::forLanguageTag).toTypedArray()))
    }

    @Test
    fun `an Arabic phone keeps its language and direction and writes numbers with 0 to 9`() {
        for (tag in listOf("ar-EG", "fa-IR")) {
            val changed = requireNotNull(latinDigits(phone(tag, "en-US")))
            val locale = changed.locales[0]
            assertEquals(tag.substringBefore('-'), locale.language)
            assertEquals("42", String.format(locale, "%d", 42))
            assertEquals(View.LAYOUT_DIRECTION_RTL, changed.layoutDirection)
            assertEquals("the text size of the phone must not be touched", 0f, changed.fontScale, 0f)
        }
    }

    @Test
    fun `other phones are left alone`() {
        for (tag in listOf("en-US", "ru-RU", "he-IL", "zh-CN")) assertNull(tag, latinDigits(phone(tag)))
    }
}
