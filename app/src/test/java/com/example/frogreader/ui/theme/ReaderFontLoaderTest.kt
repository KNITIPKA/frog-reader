package com.example.frogreader.ui.theme

import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.example.frogreader.data.ReaderFont
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReaderFontLoaderTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `missing files do not create an unusable font descriptor`() {
        assertNull(safeCustomFont(File(temporary.root, "missing.ttf"), 400, false,
            100, false, mapOf("wght" to 100f)))
    }

    @Test fun `file descriptors defer font decoding instead of loading invalid data in the constructor`() {
        val invalid = temporary.newFile("invalid.ttf").apply { writeText("not a font") }
        // JVM Android methods are stubs; descriptor creation must not require a Typeface.
        val descriptor = safeCustomFont(invalid, 400, false, 400, false, emptyMap())
        assertNotNull(descriptor)
        assertEquals(FontLoadingStrategy.OptionalLocal, descriptor!!.loadingStrategy)
    }

    @Test fun `manual descriptor matches normal text while retaining physical Thin variation coordinates`() {
        val file = temporary.newFile("variable.ttf")
        val descriptor = safeCustomFont(file, logicalWeight = 400, logicalItalic = false,
            actualWeight = 100, actualItalic = false, axes = mapOf("wght" to 100f))!!
        assertEquals(FontWeight.Normal, descriptor.weight)
        assertEquals(FontStyle.Normal, descriptor.style)
        assertEquals(FontVariation.Settings(FontVariation.Setting("wght", 100f)), descriptor.variationSettings)
        val autoRegular = safeCustomFont(file, 400, false, 400, false, mapOf("wght" to 400f))!!
        assertNotEquals(autoRegular, descriptor)
    }

    @Test fun `descriptor identity preserves physical style and treats axis order consistently`() {
        val file = temporary.newFile("variable.ttf")
        val selected = safeCustomFont(file, 400, false, 100, true,
            mapOf("wght" to 100f, "wdth" to 75f, "ital" to 1f))!!
        val reordered = safeCustomFont(file, 400, false, 100, true,
            mapOf("ital" to 1f, "wdth" to 75f, "wght" to 100f))!!
        assertEquals(selected, reordered)
        assertEquals(selected.hashCode(), reordered.hashCode())
        assertNotEquals(selected, safeCustomFont(file, 400, false, 100, false,
            mapOf("wght" to 100f, "wdth" to 75f, "ital" to 1f)))
        assertNotEquals(selected, safeCustomFont(file, 400, false, 100, true,
            mapOf("wght" to 100f, "wdth" to 100f, "ital" to 1f)))
        assertNotEquals(selected, safeCustomFont(file, 700, false, 100, true,
            mapOf("wght" to 100f, "wdth" to 75f, "ital" to 1f)))
    }

    @Test fun `subset fallback category is part of native descriptor identity`() {
        val file = temporary.newFile("subset.ttf")
        val serif = safeCustomFont(file, 700, false, 700, false, emptyMap(), fallbackFamily = "serif")!!
        assertNotEquals(serif, safeCustomFont(file, 700, false, 700, false, emptyMap(), fallbackFamily = "sans-serif"))
        assertEquals(serif, safeCustomFont(file, 700, false, 700, false, emptyMap(), fallbackFamily = "serif"))
    }

    @Test fun `bundled families use compact step-50 variable faces while preserving intermediate weights`() {
        val literata = (LiterataFamily as FontListFontFamily).fonts
        val plex = (IBMPlexSansFamily as FontListFontFamily).fonts
        assertEquals(30, literata.size)
        assertEquals(26, plex.size)
        assertSame(LiterataFamily, fontFamilyFor(ReaderFont.LITERATA))
        assertSame(IBMPlexSansFamily, fontFamilyFor(ReaderFont.SANS))
        for (weight in listOf(200, 300, 400, 450, 500, 600, 700, 800, 900)) {
            assertTrue("Literata weight $weight", literata.any { it.weight == FontWeight(weight) && it.style == FontStyle.Normal })
            assertTrue("Literata italic $weight", literata.any { it.weight == FontWeight(weight) && it.style == FontStyle.Italic })
        }
        for (weight in listOf(100, 200, 300, 400, 450, 500, 600, 700)) {
            assertTrue("Plex weight $weight", plex.any { it.weight == FontWeight(weight) && it.style == FontStyle.Normal })
            assertTrue("Plex italic $weight", plex.any { it.weight == FontWeight(weight) && it.style == FontStyle.Italic })
        }
    }

    @Test fun `custom variable family builds compact descriptors and invalidates sibling cache cleanly`() {
        val dir = temporary.newFolder("fonts")
        val literataSource = listOf(File("src/main/res/font/literata.ttf"), File("app/src/main/res/font/literata.ttf")).first { it.isFile }
        val variable = File(dir, "literata.ttf").apply { writeBytes(literataSource.readBytes()) }
        val variableFamily = customFontFamily(variable.path, auto = true) as FontListFontFamily
        assertEquals(15, variableFamily.fonts.size)
        assertTrue(variableFamily.fonts.any { it.weight == FontWeight(450) })

        val missing = File(dir, "missing.ttf")
        assertNull(customFontFamily(missing.path))

        val regular = File(dir, "sample-regular.ttf").apply { writeBytes(sfnt("Sample", "Regular", 400)) }
        val unrelated = File(dir, "other-bold.ttf").apply { writeBytes(sfnt("Other", "Bold", 700)) }
        val singleFamily = customFontFamily(regular.path) as FontListFontFamily
        assertEquals(1, singleFamily.fonts.size)
        assertEquals(400, singleFamily.fonts.single().weight.weight)

        val bold = File(dir, "sample-bold.ttf").apply { writeBytes(sfnt("Sample", "Bold", 700)) }
        forgetCustomFontFiles(listOf(bold.path))
        val withSibling = customFontFamily(regular.path) as FontListFontFamily
        assertEquals(listOf(400, 700), withSibling.fonts.map { it.weight.weight }.sorted())
        assertTrue(unrelated.isFile)
    }

    private fun sfnt(family: String, style: String, weight: Int): ByteArray {
        val names = listOf(16 to family, 17 to style)
        val strings = names.map { it.second.toByteArray(Charsets.UTF_16BE) }
        val nameBytes = ByteArrayOutputStream().also { out ->
            DataOutputStream(out).use { data ->
                data.writeShort(0); data.writeShort(names.size); data.writeShort(6 + names.size * 12)
                var offset = 0
                names.zip(strings).forEach { (name, bytes) ->
                    data.writeShort(3); data.writeShort(1); data.writeShort(0x0409); data.writeShort(name.first)
                    data.writeShort(bytes.size); data.writeShort(offset)
                    offset += bytes.size
                }
                strings.forEach { data.write(it) }
            }
        }.toByteArray()
        val os2 = ByteArray(64).also { ByteBuffer.wrap(it).putShort(4, weight.toShort()).putShort(6, 5) }
        return ByteArrayOutputStream().also { out ->
            DataOutputStream(out).use { data ->
                data.writeInt(0x00010000); data.writeShort(2); data.writeShort(0); data.writeShort(0); data.writeShort(0)
                data.writeInt(0x6e616d65); data.writeInt(0); data.writeInt(44); data.writeInt(nameBytes.size)
                data.writeInt(0x4f532f32); data.writeInt(0); data.writeInt(44 + nameBytes.size); data.writeInt(os2.size)
                data.write(nameBytes); data.write(os2)
            }
        }.toByteArray()
    }
}
