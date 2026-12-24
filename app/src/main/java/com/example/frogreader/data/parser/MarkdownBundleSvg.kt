package com.example.frogreader.data.parser

import org.xml.sax.Attributes
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import javax.xml.parsers.SAXParserFactory

internal const val MAX_BUNDLE_SVG_BYTES = 1L * 1024 * 1024

private val staticTags = setOf(
    "svg", "g", "defs", "title", "desc", "path", "rect", "circle", "ellipse", "line", "polyline", "polygon",
    "text", "tspan", "linearGradient", "radialGradient", "stop",
)
private val localPaint = Regex("url\\(#[A-Za-z0-9_.:-]+\\)")
private val numericDimension = Regex("([0-9]+(?:\\.[0-9]+)?)(?:px|pt|pc|cm|mm|in|%)?")
private val viewBoxWhitespace = Regex("[\\s,]+")

/** Admits a bounded, static SVG subset before passing the original entry to Coil. */
internal fun isStaticBundleSvg(bytes: ByteArray): Boolean {
    if (bytes.isEmpty() || bytes.size.toLong() > MAX_BUNDLE_SVG_BYTES) return false
    return try {
        val text = bytes.decodeToString(throwOnInvalidSequence = true)
        if ("<!DOCTYPE" in text || "<!ENTITY" in text || '\u0000' in text) return false
        // The renderer and validator must agree on the character encoding.
        val declaration = text.trimStart('\uFEFF').takeIf { it.startsWith("<?xml") }?.substringBefore("?>")
        if (declaration?.contains("encoding", ignoreCase = true) == true &&
            !Regex("encoding\\s*=\\s*['\"]UTF-8['\"]", RegexOption.IGNORE_CASE).containsMatchIn(declaration)
        ) return false
        val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().xmlReader
        parser.setEntityResolver { _, _ -> throw SAXException("No external SVG resources") }
        var depth = 0
        var nodes = 0
        parser.contentHandler = object : DefaultHandler() {
            override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
                if (++nodes > 8_192 || ++depth > 32 || localName !in staticTags || attributes.length > 64 ||
                    uri != "http://www.w3.org/2000/svg" && uri.isNotEmpty() || depth == 1 && localName != "svg" ||
                    localName == "svg" && depth > 1
                ) throw SAXException("Unsupported SVG element")
                for (i in 0 until attributes.length) {
                    val name = attributes.getLocalName(i).lowercase(java.util.Locale.ROOT)
                    val value = attributes.getValue(i)
                    if (name.startsWith("on") || name in setOf("href", "src", "clip-path", "mask", "filter") ||
                        '@' in value || '\\' in value || "javascript:" in value.lowercase(java.util.Locale.ROOT) ||
                        "url(" in value.lowercase(java.util.Locale.ROOT) &&
                        (name !in setOf("fill", "stroke") || !localPaint.matches(value.trim()))
                    ) throw SAXException("Unsupported SVG attribute")
                    if (depth == 1 && name in setOf("width", "height")) {
                        val amount = numericDimension.matchEntire(value.trim())?.groupValues?.get(1)?.toFloatOrNull()
                        if (amount == null || amount <= 0f || amount > 4096f) throw SAXException("Invalid SVG dimensions")
                    }
                    if (depth == 1 && name == "viewbox") {
                        val parts = value.trim().split(viewBoxWhitespace).map { it.toFloatOrNull() }
                        if (parts.size != 4 || parts.any { it?.isFinite() != true } ||
                            parts.drop(2).any { it!! <= 0f || it > 4096f }
                        ) throw SAXException("Invalid SVG viewBox")
                    }
                }
            }

            override fun endElement(uri: String, localName: String, qName: String) {
                depth--
            }

            override fun processingInstruction(target: String, data: String) {
                throw SAXException("Unsupported SVG processing instruction")
            }
        }
        parser.parse(org.xml.sax.InputSource(bytes.inputStream()))
        nodes > 0 && depth == 0
    } catch (_: Exception) {
        false
    }
}
