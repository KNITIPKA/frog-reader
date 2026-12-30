package com.example.frogreader.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class UpdateChangelogParserTest {

    @Test
    fun `parses categorized markdown headings and preserves PR refs`() {
        val markdown = """
            ## ✨ New Features
            - Added timeline changelog view (#142)
            * Support for **Material 3 Expressive** progress ring [See PR](https://github.com/org/repo/pull/143)
            • Saved passages badge

            ### Bug Fixes
            - Fixed crash on rotated EPUB pages (#140)
            - Resolved bookmark sync offset

            ### Performance & Optimization
            - Faster library startup on cold launch (#139)

            ### UI Improvements
            - Updated Beige theme spacing
        """.trimIndent()

        val parsed = UpdateChangelogParser.parse(markdown)

        assertEquals(3, parsed.countFor(ReleaseCategory.NEW))
        assertEquals(2, parsed.countFor(ReleaseCategory.FIXES))
        assertEquals(1, parsed.countFor(ReleaseCategory.PERFORMANCE))
        assertEquals(1, parsed.countFor(ReleaseCategory.IMPROVEMENTS))
        assertEquals(0, parsed.countFor(ReleaseCategory.OTHER))
        assertEquals(7, parsed.totalItems)

        val newItems = parsed.sections.first { it.category == ReleaseCategory.NEW }.items
        assertEquals("Added timeline changelog view (#142)", newItems[0])
        assertEquals("Support for Material 3 Expressive progress ring See PR", newItems[1])
        assertEquals("Saved passages badge", newItems[2])
    }

    @Test
    fun `strips markdown images and cleans links while keeping inline PR refs`() {
        val markdown = """
            ## What's New
            - ![banner](https://example.com/banner.png) Added reader overlay ([#205](https://github.com/org/repo/pull/205))
            - Check [release notes](https://example.com/notes) for `v2.1`
        """.trimIndent()

        val parsed = UpdateChangelogParser.parse(markdown)
        val items = parsed.sections.single().items

        assertEquals("Added reader overlay (#205)", items[0])
        assertEquals("Check release notes for v2.1", items[1])
    }

    @Test
    fun `falls back gracefully for plain bullets and paragraphs without headings`() {
        val markdown = """
            This release improves overall stability across Android 15 devices.

            - Faster chapter indexing
            - Fixed minor layout glitch
        """.trimIndent()

        val parsed = UpdateChangelogParser.parse(markdown)

        assertEquals(1, parsed.sections.size)
        val other = parsed.sections.single()
        assertEquals(ReleaseCategory.OTHER, other.category)
        assertEquals(
            listOf(
                "This release improves overall stability across Android 15 devices.",
                "Faster chapter indexing",
                "Fixed minor layout glitch",
            ),
            other.items,
        )
    }

    @Test
    fun `handles multiline bullet continuations, bold headings, and empty notes`() {
        assertTrue(UpdateChangelogParser.parse("   \n  ").isEmpty)

        val markdown = """
            **What's Changed**
            - Improved PDF toolbar contrast
              across Beige and Midnight themes (#188)

            **Added:**
            1. Added debug APK test harness
        """.trimIndent()

        val parsed = UpdateChangelogParser.parse(markdown)
        assertEquals(1, parsed.countFor(ReleaseCategory.IMPROVEMENTS))
        assertEquals(1, parsed.countFor(ReleaseCategory.NEW))
        assertEquals(
            "Improved PDF toolbar contrast across Beige and Midnight themes (#188)",
            parsed.sections.first { it.category == ReleaseCategory.IMPROVEMENTS }.items.single(),
        )
        assertEquals(
            "Added debug APK test harness",
            parsed.sections.first { it.category == ReleaseCategory.NEW }.items.single(),
        )
    }

    @Test
    fun `formatReleaseDate and formatUpdateBytes stay in English under Ukrainian device locale`() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("uk"))
        try {
            val formattedDate = formatReleaseDate("2026-12-02T18:30:00Z")
            assertEquals("Dec 2, 2026", formattedDate)

            assertEquals("152 MB", formatUpdateBytes(151_821_711L))
            assertEquals("33.1 MB", formatUpdateBytes(33_100_000L))
            assertEquals("2.4 MB", formatUpdateBytes(2_400_000L))
            assertFalse(formatUpdateBytes(151_821_711L).contains("МБ"))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `a change is split into a headline and what it means`() {
        assertEquals("Statistics is here" to "Charts and timeline", splitChange("Statistics is here: charts and timeline"))
        assertEquals("Dusk" to "A new dark grey theme for the night", splitChange("Dusk, a new dark grey theme for the night"))
        for (whole in listOf("Page curl follows your finger, bends like paper, and moves more smoothly", "Books open right on your page, with no loading screen", "Opens at 12:30 sharp", "Adjustable paragraph spacing")) {
            assertEquals(whole to null, splitChange(whole))
        }
    }
}
