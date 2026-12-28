package com.example.frogreader.reader

import com.example.frogreader.ui.reader.countWords
import com.example.frogreader.ui.reader.speechIn
import com.example.frogreader.ui.reader.textMix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextMixTest {
    private fun said(text: String) = speechIn(text).map { (from, to) -> text.substring(from, to).trim() }

    @Test fun `remarks in quotation marks of many languages`() {
        assertEquals(listOf("Come in,", "It’s cold."), said("“Come in,” she said. “It’s cold.”"))
        assertEquals(listOf("Don’t go,", "it’s late."), said("‘Don’t go,’ he said, ‘it’s late.’"))
        assertEquals(listOf("Wait!"), said("\"Wait!\" cried Tom."))
        assertEquals(listOf("Guten Tag"), said("„Guten Tag“, sagte er."))
        assertEquals(listOf("Komm!"), said("Er rief: »Komm!«"))
        assertEquals(listOf("Иду"), said("Он ответил: «Иду»."))
        assertEquals(listOf("Can I sleep"), said("«Can I sleep»."))
        assertEquals(listOf("It must be ‘jam today,’"), said("“It must be ‘jam today,’ ” Alice objected."))
        assertEquals(listOf("行こう。"), said("「行こう。」と言った。"))
    }

    @Test fun `a remark that goes on in the next paragraph`() {
        assertEquals(listOf("And then we left. It was dark"), said("“And then we left. It was dark"))
        assertEquals("a lonely inch mark is not a remark", emptyList<String>(), said("\"5 inches wide and more"))
    }

    @Test fun `remarks opened by a dash give way to the author`() {
        assertEquals(listOf("Привет,", "Как дела?"), said("— Привет, — сказал он. — Как дела?"))
        assertEquals(listOf("Это — моя книга."), said("— Это — моя книга."))
        assertEquals(listOf("Hola", ". ¿Vienes?"), said("—Hola —dijo él—. ¿Vienes?"))
        assertEquals(listOf("Кто-нибудь дома?"), said("- Кто-нибудь дома?"))
    }

    @Test fun `titles, irony, lists and dashes of the author are not speech`() {
        for (text in listOf(
            "He read “War and Peace” that winter.", "Он читал «Войну и мир» всю зиму.", "The so-called “expert” was late.",
            "— молоко и хлеб;", "Москва — столица.", "It’s the boys’ room, isn’t it?", "‘Tis the season of the boys’ choir", "", "  ",
        )) assertEquals(text, emptyList<String>(), said(text))
    }

    @Test fun `only the part on the page counts`() {
        val text = "“One two three,” he said. “Four five six.”"
        assertEquals(6, textMix(text).spoken)
        assertEquals(3, textMix(text, start = text.indexOf("he")).spoken)
        assertEquals(1, textMix(text, start = text.indexOf("three")).spoken - 3)
    }

    @Test fun `sentences end where a reader would end them`() {
        assertEquals(3, textMix("It rained. Did it? Yes…").sentences)
        assertEquals(1, textMix("J. R. R. Tolkien wrote it for 3.5 years.").sentences)
        assertEquals(2, textMix("“Really?!” he asked. She nodded.").sentences)
        assertEquals(2, textMix("雨が降った。寒い。").sentences)
    }

    @Test fun `a long page is looked through in no time`() {
        val page = "“Come in,” she said, and it’s ‘odd’ — very. J. Smith left “home” at 5.30! ".repeat(400)
        textMix(page)
        val started = System.nanoTime()
        repeat(20) { textMix(page) }
        val each = (System.nanoTime() - started) / 20 / 1_000_000.0
        println("${countWords(page)} words in $each ms")
        assertTrue("$each ms", each < 60)
    }
}
