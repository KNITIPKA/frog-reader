package com.example.frogreader.data.parser

import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement

/**
 * Book language handling. The normalized tag feeds the reader text style's
 * LocaleList so Android picks the right hyphenation patterns — without it a
 * Russian book on an English-locale device is effectively never hyphenated.
 *
 * Books without language metadata (common in legacy FB2/MOBI) fall back to
 * conservative script heuristics for scripts of one or two languages. Latin text
 * stays undetected because script alone cannot distinguish its languages.
 */
object LanguageTag {

    private val validTag = Regex("^[a-z]{2,3}(-[a-z0-9]{2,8})*$")
    private val rtlLanguages = setOf(
        "ar", "arc", "ckb", "dv", "fa", "he", "iw", "ks", "lrc", "mzn",
        "nqo", "pnb", "ps", "rhg", "sd", "syr", "ug", "ur", "yi",
    )
    private val rtlScripts = setOf(
        "adlm", "arab", "hebr", "mand", "nkoo", "rohg", "samr", "syrc", "thaa",
    )

    /** `"ru-RU"` → `"ru-ru"`; `"ua"` (common FB2 mistake) → `"uk"`; garbage → null. */
    fun normalize(raw: String?): String? {
        val tag = raw?.trim()?.lowercase()?.replace('_', '-') ?: return null
        if (!validTag.matches(tag)) return null
        return if (tag == "ua") "uk" else tag
    }

    /** Languages converters write by default whatever the book is in, all in Latin script, and "unknown". */
    private val latinOrUnknown = setOf(
        "en", "de", "fr", "es", "it", "pt", "nl", "pl", "cs", "sv", "da", "no", "nb", "fi", "ro", "hu", "tr",
        "id", "vi", "und", "mul", "mis", "zxx",
    )

    /**
     * The language to read a book in. What the file declares wins unless its text is plainly in another
     * script: converters often leave "en" in an Arabic book, and its pages would then turn the wrong way.
     */
    fun resolve(declared: String?, detected: String?): String? {
        val tag = normalize(declared) ?: return detected
        val contradicted = when (detected) {
            null -> false
            "ar", "he" -> !isRtl(tag)
            else -> tag.substringBefore('-') in latinOrUnknown
        }
        return if (contradicted) detected else tag
    }

    /** [resolve] against the text itself. */
    fun ofBook(declared: String?, chapters: List<Chapter>): String? = resolve(declared, detectFromChapters(chapters))

    /**
     * The language to lay [text] out in: its own mark, or else that of the book. Books made with
     * Japanese tools are marked "ja" throughout even when they are in English, and Android then has
     * no hyphenation patterns for them. Such a mark counts only where there are such characters.
     */
    fun ofText(marked: String?, book: String?, text: () -> String?): String? = when {
        marked == null -> book
        book == null || !isEastAsian(marked) || isEastAsian(book) -> marked
        text().orEmpty().any(::isEastAsian) -> marked
        else -> book
    }

    /** Asked for every paragraph while pages are counted, so without [normalize]. */
    private fun isEastAsian(tag: String) = (tag.length == 2 || tag.getOrNull(2) == '-' || tag.getOrNull(2) == '_') &&
        (tag.startsWith("ja", true) || tag.startsWith("zh", true) || tag.startsWith("ko", true))

    private fun isEastAsian(ch: Char) = ch in '\u1100'..'\u11FF' || ch in '\u2E80'..'\u9FFF' ||
        ch in '\uAC00'..'\uD7AF' || ch in '\uF900'..'\uFAFF' || ch in '\uFF00'..'\uFFEF' || ch.isHighSurrogate()

    private val otherScripts = setOf(
        "ab", "am", "ba", "be", "bg", "bn", "ce", "cv", "el", "grc", "gu", "hi", "hy", "ja", "ka", "kk", "km", "kn", "ko",
        "ky", "lo", "mk", "ml", "mn", "mr", "my", "ne", "os", "pa", "ru", "si", "sr", "ta", "te", "tg", "th", "ti", "tt", "uk", "zh",
    )

    /** Whether a book in this language is written in Latin letters. An unknown language counts as one: see [detectFromChapters]. */
    fun isLatin(tag: String?): Boolean = tag == null ||
        tag.substringBefore('-').substringBefore('_').lowercase().let { it !in otherScripts && it !in rtlLanguages }

    private val cyrillicOrGreek = setOf(
        "ab", "ba", "be", "bg", "ce", "cv", "el", "grc", "kk", "ky", "mk", "mn", "os", "ru", "sr", "tg", "tt", "uk",
    )

    /** Whether a book in this language is written in Latin, Cyrillic or Greek letters. */
    fun isEuropean(tag: String?): Boolean =
        isLatin(tag) || tag != null && tag.substringBefore('-').substringBefore('_').lowercase() in cyrillicOrGreek

    /** Whether the tag's primary language conventionally uses RTL script. */
    fun isRtl(raw: String?): Boolean {
        val subtags = normalize(raw)?.split('-') ?: return false
        return subtags.any { it in rtlScripts } || subtags.firstOrNull() in rtlLanguages
    }

    /**
     * Guesses the language of [sample]; `language.rs` does the same for native
     * parsers. Arabic and Hebrew have distinct scripts; mostly-Cyrillic text is
     * Ukrainian when its specific letters (і ї є ґ) occur repeatedly and Russian
     * otherwise. Japanese is told from Chinese by its kana. Too little text or no
     * clear script majority returns null.
     */
    fun detect(sample: String): String? {
        var letters = 0
        var cyrillic = 0
        var arabic = 0
        var hebrew = 0
        var ukrainian = 0
        var han = 0
        var kana = 0
        var hangul = 0
        for (ch in sample) {
            if (!ch.isLetter()) continue
            letters++
            if (ch in 'Ѐ'..'ӿ') cyrillic++
            if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' ||
                ch in '\u08A0'..'\u08FF' || ch in '\uFB50'..'\uFDFF' ||
                ch in '\uFE70'..'\uFEFF'
            ) {
                arabic++
            }
            if (ch in '\u0590'..'\u05FF' || ch in '\uFB1D'..'\uFB4F') hebrew++
            when (ch) {
                in '\u3400'..'\u4DBF', in '\u4E00'..'\u9FFF', in '\uF900'..'\uFAFF' -> han++
                in '\u3040'..'\u30FF' -> kana++
                in '\u1100'..'\u11FF', in '\u3130'..'\u318F', in '\uAC00'..'\uD7AF' -> hangul++
                'і', 'ї', 'є', 'ґ', 'І', 'Ї', 'Є', 'Ґ' -> ukrainian++
            }
        }
        if (letters < 40) return null
        val threshold = letters * 6
        val eastAsian = han + kana + hangul
        return when {
            arabic * 10 >= threshold && arabic >= hebrew && arabic >= cyrillic -> "ar"
            hebrew * 10 >= threshold && hebrew >= arabic && hebrew >= cyrillic -> "he"
            cyrillic * 10 >= threshold -> if (ukrainian >= 3) "uk" else "ru"
            eastAsian * 10 < threshold -> null
            hangul > han + kana -> "ko"
            kana * 20 >= eastAsian -> "ja"
            else -> "zh"
        }
    }

    /** First-line indent readers of this language expect: two characters in Chinese, one in Japanese and Korean. */
    fun paragraphIndentEm(raw: String?): Float = when (normalize(raw)?.substringBefore('-')) {
        "zh" -> 2f
        "ja", "ko" -> 1f
        else -> 1.4f
    }

    /** [detect] over the first ~2000 characters of the book's text. */
    fun detectFromChapters(chapters: List<Chapter>): String? {
        val sample = StringBuilder()
        outer@ for (chapter in chapters) {
            for (element in chapter.elements) {
                val text = when (element) {
                    is ContentElement.Paragraph -> element.text.text
                    is ContentElement.Heading -> element.text
                    else -> continue
                }
                sample.append(text).append(' ')
                if (sample.length >= 2000) break@outer
            }
        }
        return detect(sample.toString())
    }
}
