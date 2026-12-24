package com.example.frogreader.data.parser

internal data class MarkdownBundleBaseNote(
    val path: String,
    val properties: Map<String, MarkdownBaseScalar>,
)

internal data class MarkdownBaseScalar(val text: String, val kind: MarkdownBaseScalarKind = MarkdownBaseScalarKind.TEXT)

internal enum class MarkdownBaseScalarKind { NUMBER, BOOLEAN, TEXT }

internal fun parseMarkdownBundleBaseNote(path: String, bytes: ByteArray): MarkdownBundleBaseNote {
    val lines = bytes.decodeToString().removePrefix("\uFEFF").lineSequence().iterator()
    if (!lines.hasNext() || lines.next() != "---") return MarkdownBundleBaseNote(path, emptyMap())
    val properties = linkedMapOf<String, MarkdownBaseScalar>()
    while (lines.hasNext()) {
        val line = lines.next()
        if (line == "---" || line == "...") return MarkdownBundleBaseNote(path, properties)
        if (properties.size >= 128 || line.firstOrNull()?.isWhitespace() != false) continue
        val (key, value) = splitMarkdownBaseMapping(line) ?: continue
        if (key.length > 128 || value.length > 2_048 || value.isEmpty()) continue
        if (value.first() in "[{|>&*!") continue
        val propertyName = decodeMarkdownBaseScalar(key) ?: continue
        val scalar = parseMarkdownBaseValue(value) ?: continue
        properties[propertyName] = scalar
    }
    return MarkdownBundleBaseNote(path, emptyMap())
}

internal fun parseMarkdownBaseValue(value: String): MarkdownBaseScalar? {
    if (value == "null" || value == "~") return null
    val text = decodeMarkdownBaseScalar(value) ?: return null
    val kind = when {
        value == "true" || value == "false" -> MarkdownBaseScalarKind.BOOLEAN
        value.toDoubleOrNull()?.isFinite() == true -> MarkdownBaseScalarKind.NUMBER
        else -> MarkdownBaseScalarKind.TEXT
    }
    return MarkdownBaseScalar(text, kind)
}

internal fun splitMarkdownBaseMapping(line: String): Pair<String, String>? {
    val colon = markdownBaseDelimiter(line, ':')
    if (colon <= 0 || (colon < line.lastIndex && !line[colon + 1].isWhitespace())) return null
    val key = line.substring(0, colon).trim()
    val value = stripMarkdownBaseComment(line.substring(colon + 1))
    return key to value
}

internal fun stripMarkdownBaseComment(line: String): String {
    val index = markdownBaseDelimiter(line, '#')
    return (if (index >= 0) line.take(index) else line).trim()
}

private fun markdownBaseDelimiter(line: String, delimiter: Char): Int {
    var quote: Char? = null
    var index = 0
    while (index < line.length) {
        val char = line[index]
        when {
            quote == '"' && char == '\\' -> index++
            quote != null && char == quote -> quote = null
            quote == null && char in "\"'" && (index == 0 || line[index - 1].isWhitespace() ||
                line[index - 1] in "(=") -> quote = char
            quote == null && char == delimiter &&
                (delimiter != '#' || index == 0 || line[index - 1].isWhitespace()) -> return index
        }
        index++
    }
    return -1
}

internal fun decodeMarkdownBaseScalar(value: String): String? {
    if (value.isEmpty()) return ""
    return when (value.first()) {
        '\'' -> value.takeIf { it.length >= 2 && it.last() == '\'' }
            ?.drop(1)?.dropLast(1)?.replace("''", "'")
        '"' -> runCatching {
            kotlinx.serialization.json.Json.decodeFromString<String>(value)
        }.getOrNull()
        else -> value
    }
}
