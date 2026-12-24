package com.example.frogreader.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.parser.TextBookParser
import com.example.frogreader.ui.reader.MermaidSvgRenderer
import com.example.frogreader.ui.reader.MermaidTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownMermaidRenderingTest {
    @Test
    fun parityDiagramsBecomeLabelledSvgImages() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val markdown = File.createTempFile("mermaid-parity-", ".md", context.cacheDir)
        try {
            instrumentation.context.assets.open("Obsidian-Parity-Test.md").use { source ->
                markdown.outputStream().use { source.copyTo(it) }
            }
            val content = TextBookParser.parseContent(markdown, BookFormat.MD)
            val diagrams = content.chapters.flatMap { chapter ->
                chapter.elements.filterIsInstance<ContentElement.Image>().mapNotNull { it.mermaidSource }
            }
            assertEquals(19, diagrams.size)

            val renderer = MermaidSvgRenderer(context)
            val imageLoader = SingletonImageLoader.get(context)
            val failures = mutableListOf<Throwable>()
            for (source in diagrams) {
                val kind = source.lineSequence().first()
                try {
                    val file = checkNotNull(renderer.render(source, MermaidTheme.LIGHT)) { "Renderer returned no SVG" }
                    val svg = file.readText()
                    assertFalse("Uses HTML labels", svg.contains("<foreignObject", ignoreCase = true))
                    assertTrue("Missing SVG text labels", Regex("<text[ >]").containsMatchIn(svg))
                    val result = imageLoader.execute(ImageRequest.Builder(context).data(file).size(720).build())
                    if (result is ErrorResult) throw AssertionError("Could not decode SVG", result.throwable)
                    assertTrue(result is SuccessResult)
                    val image = requireNotNull(result.image)
                    assertTrue(image.width > 0 && image.height > 0)
                } catch (error: AssertionError) {
                    failures += AssertionError("$kind: ${error.message}", error)
                } catch (error: IllegalStateException) {
                    failures += AssertionError("$kind: ${error.message}", error)
                }
            }
            if (failures.isNotEmpty()) {
                throw AssertionError(failures.joinToString("\n") { it.message.orEmpty() }).apply {
                    failures.forEach(::addSuppressed)
                }
            }
            val darkFile = requireNotNull(renderer.render(diagrams.first(), MermaidTheme.DARK))
            assertEquals(darkFile, renderer.render(diagrams.first(), MermaidTheme.DARK))
            assertFalse(darkFile == renderer.render(diagrams.first(), MermaidTheme.LIGHT))
            for (kind in listOf("classDiagram", "stateDiagram")) {
                val source = diagrams.first { it.startsWith(kind) }
                val svg = requireNotNull(renderer.render(source, MermaidTheme.DARK)).readText()
                assertFalse("$kind fades node outlines in dark mode", svg.contains("stroke=\"url("))
                assertTrue("$kind lost its outline", Regex("""stroke="rgb\(""").containsMatchIn(svg))
            }
            assertNull(renderer.render("flowchart TD\n A[", MermaidTheme.LIGHT))
        } finally {
            markdown.delete()
        }
    }
}
