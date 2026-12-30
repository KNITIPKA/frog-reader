package com.example.frogreader.ui.reader

import com.example.frogreader.data.model.ContentElement
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicInteger

class MermaidSvgCacheTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun keysUseExactSourceAndTheme() {
        val light = mermaidSvgCacheKey("abc", MermaidTheme.LIGHT)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad_light-v4.svg", light)
        assertNotEquals(light, mermaidSvgCacheKey("abc\n", MermaidTheme.LIGHT))
        assertNotEquals(light, mermaidSvgCacheKey("abc", MermaidTheme.DARK))
    }

    @Test
    fun cacheEvictsLeastRecentlyUsedAndPreservesRasterKeyMtime() {
        val directory = temp.newFolder()
        val cache = MermaidSvgCache(directory, maxBytes = SVG.encodeToByteArray().size * 2L)
        val first = mermaidSvgCacheKey("first", MermaidTheme.LIGHT)
        val second = mermaidSvgCacheKey("second", MermaidTheme.LIGHT)
        val third = mermaidSvgCacheKey("third", MermaidTheme.LIGHT)

        val firstFile = requireNotNull(cache.write(first, SVG))
        val mtime = firstFile.lastModified()
        assertNotNull(cache.write(second, SVG))
        assertEquals(firstFile, cache.read(first))
        assertEquals(mtime, firstFile.lastModified())
        assertNotNull(cache.write(third, SVG))

        assertEquals(setOf(first, third), directory.list().orEmpty().toSet())
        assertNull(cache.read(second))
        assertEquals(SVG, cache.read(first)?.readText())
    }

    @Test
    fun concurrentRequestsReuseTheSameRenderAndThemesHaveSeparateFiles() = runTest {
        val invocations = AtomicInteger()
        val renderer = MermaidSvgRenderer(MermaidSvgCache(temp.newFolder())) { _, _ ->
            invocations.incrementAndGet()
            SVG
        }
        val files = List(3) { async { renderer.render(FLOWCHART, MermaidTheme.LIGHT) } }.awaitAll()
        assertNotNull(files.first())
        assertEquals(1, files.distinct().size)
        assertEquals(1, invocations.get())
        assertEquals(SVG, files.first()?.readText())

        val dark = renderer.render(FLOWCHART, MermaidTheme.DARK)
        assertNotNull(dark)
        assertNotEquals(files.first(), dark)
        assertEquals(2, invocations.get())
    }

    @Test
    fun unavailableWebViewTakesFallbackAndDoesNotCacheError() = runTest {
        val directory = temp.newFolder()
        val renderer = MermaidSvgRenderer(MermaidSvgCache(directory)) { _, _ ->
            throw IllegalStateException("WebView provider unavailable")
        }
        assertNull(renderer.render(FLOWCHART, MermaidTheme.LIGHT))
        assertEquals(emptyList<String>(), directory.list().orEmpty().toList())
    }

    @Test
    fun aDiagramThatFailedTwiceIsNotTriedAgain() = runTest {
        val invocations = AtomicInteger()
        val renderer = MermaidSvgRenderer(MermaidSvgCache(temp.newFolder())) { _, _ ->
            invocations.incrementAndGet()
            null
        }
        repeat(5) { assertNull(renderer.render(FLOWCHART, MermaidTheme.LIGHT)) }
        assertEquals(2, invocations.get())
    }

    @Test
    fun mermaidUsesAStableImageSlotAndSkipsFilePrefetch() {
        val element = ContentElement.Image(path = "mermaid://fixture", mermaidSource = FLOWCHART)
        assertEquals(300, imageHeightPx(element, contentWidthPx = 400, fontSizePx = 18f, maxHeightPx = 340))
        assertEquals(240, imageHeightPx(element, contentWidthPx = 400, fontSizePx = 18f, maxHeightPx = 240))
        assertEquals(emptyList<String>(), readerItemImagePaths(ReaderItem(0, element)))
    }

    private companion object {
        const val FLOWCHART = "flowchart TD\n  A --> B\n"
        const val SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"><text>A</text></svg>"
    }
}
