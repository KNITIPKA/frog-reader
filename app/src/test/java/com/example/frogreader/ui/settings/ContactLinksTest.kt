package com.example.frogreader.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ContactLinksTest {
    @Test
    fun donateRowWaitsForItsLinkOutsideDebug() {
        assertNull(donateLink(null, debug = false))
        assertNotNull(donateLink(null, debug = true))
        assertEquals("https://example.org", donateLink("https://example.org", debug = false)?.uri)
    }
}
