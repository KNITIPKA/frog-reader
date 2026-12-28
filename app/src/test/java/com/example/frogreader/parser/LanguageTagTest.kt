package com.example.frogreader.parser

import com.example.frogreader.data.parser.LanguageTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageTagTest {

    @Test
    fun `normalizes valid tags`() {
        assertEquals("ru", LanguageTag.normalize("ru"))
        assertEquals("ru-ru", LanguageTag.normalize("ru-RU"))
        assertEquals("uk", LanguageTag.normalize(" UK "))
        assertEquals("en-us", LanguageTag.normalize("en_US"))
    }

    @Test
    fun `maps the common ua mistake to uk`() {
        assertEquals("uk", LanguageTag.normalize("ua"))
        assertEquals("uk", LanguageTag.normalize("UA"))
    }

    @Test
    fun `a wrong declared language gives way to the text`() {
        assertEquals("ar", LanguageTag.resolve("en", "ar"))
        assertEquals("he", LanguageTag.resolve("ru", "he"))
        assertEquals("ru", LanguageTag.resolve("en_US", "ru"))
        assertEquals("zh", LanguageTag.resolve("und", "zh"))
        assertEquals("fa", LanguageTag.resolve("fa", "ar"))
        assertEquals("yi", LanguageTag.resolve("yi", "he"))
        assertEquals("bg", LanguageTag.resolve("bg", "ru"))
        assertEquals("en", LanguageTag.resolve("en", null))
        assertEquals("ar", LanguageTag.resolve("not a tag!", "ar"))
        assertNull(LanguageTag.resolve(null, null))
    }

    @Test
    fun `rejects garbage`() {
        assertNull(LanguageTag.normalize(null))
        assertNull(LanguageTag.normalize(""))
        assertNull(LanguageTag.normalize("Русский"))
        assertNull(LanguageTag.normalize("russian language"))
        assertNull(LanguageTag.normalize("r"))
    }

    @Test
    fun `detects russian from cyrillic text`() {
        val text = "Каждый день он выходил из дома и долго смотрел на серое небо " +
            "над крышами, вспоминая всё, что случилось прошлой осенью."
        assertEquals("ru", LanguageTag.detect(text))
    }

    @Test
    fun `detects ukrainian by its specific letters`() {
        val text = "Щодня він виходив із дому і довго дивився на сіре небо " +
            "над дахами, згадуючи все, що сталося минулої осені."
        assertEquals("uk", LanguageTag.detect(text))
    }

    @Test
    fun `tells chinese japanese and korean apart and gives each its paragraph indent`() {
        val chinese = "他站在窗前，望着远处的山峦，心中涌起一阵难以言说的惆怅。昨日的风雨已经过去，今天的阳光却显得格外刺眼。"
        val japanese = "彼は窓のそばに立ち、遠くの山々を眺めていた。昨日の嵐はもう過ぎ去り、今日の日差しはとてもまぶしかった。"
        val korean = "그는 창가에 서서 먼 산을 바라보았다. 어제의 폭풍은 이미 지나갔고 오늘의 햇살은 유난히 눈부셨다. 그녀가 조용히 말했다."
        assertEquals("zh", LanguageTag.detect(chinese))
        assertEquals("ja", LanguageTag.detect(japanese))
        assertEquals("ko", LanguageTag.detect(korean))
        assertEquals(listOf(2f, 1f, 1f, 1.4f, 1.4f), listOf("zh-CN", "ja", "ko", "en", null).map(LanguageTag::paragraphIndentEm))
    }

    @Test
    fun `detects arabic when metadata is absent`() {
        val text = "كان القارئ يفتح الكتاب كل مساء ويتابع الحكاية بهدوء، " +
            "ثم يدوّن ملاحظاته عن الشخصيات والأماكن والأحداث المهمة في الفصل."
        assertEquals("ar", LanguageTag.detect(text))
        assertEquals(true, LanguageTag.isRtl("ar-EG"))
        assertEquals(true, LanguageTag.isRtl("fa_IR"))
        listOf("az-Arab", "syr-Syrc", "dv-Thaa", "nqo-Nkoo", "ff-Adlm", "rhg-Rohg")
            .forEach { assertEquals(it, true, LanguageTag.isRtl(it)) }
    }

    @Test
    fun `detects hebrew with niqqud when metadata is absent`() {
        val text = "הַקּוֹרֵא פָּתַח אֶת הַסֵּפֶר בְּכָל עֶרֶב וְהִמְשִׁיךְ " +
            "בַּסִּפּוּר בְּשֶׁקֶט, וְאַחַר כָּךְ כָּתַב הֶעָרוֹת עַל הַדְּמוּיוֹת וְהַמְּקוֹמוֹת."
        assertEquals("he", LanguageTag.detect(text))
        assertEquals(true, LanguageTag.isRtl("he"))
        assertEquals(false, LanguageTag.isRtl("en"))
    }

    @Test
    fun `does not guess latin-script languages`() {
        val text = "Every day he walked out of the house and stared at the grey " +
            "sky above the rooftops for a long while."
        assertNull(LanguageTag.detect(text))
    }

    @Test
    fun `needs enough text to decide`() {
        assertNull(LanguageTag.detect("Привет."))
        assertNull(LanguageTag.detect(""))
    }

    @Test
    fun `an English paragraph marked Japanese by its converter is laid out as English`() {
        assertEquals("en-us", LanguageTag.ofText("ja", "en-us") { "A plain English sentence." })
        assertEquals("ja", LanguageTag.ofText("ja", "en-us") { "It says \u6226\u8A00 on the door." })
        assertEquals("ja", LanguageTag.ofText("ja", "ja") { "An English line in a Japanese book." })
        assertEquals("fr", LanguageTag.ofText("fr", "en-us") { "Bonjour" })
        assertEquals("en-us", LanguageTag.ofText(null, "en-us") { null })
        assertEquals("ja", LanguageTag.ofText("ja", null) { "Nothing else is known." })
    }
}
