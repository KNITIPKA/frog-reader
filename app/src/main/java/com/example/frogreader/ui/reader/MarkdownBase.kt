package com.example.frogreader.ui.reader

import com.example.frogreader.data.parser.MarkdownBundleBaseNote
import com.example.frogreader.data.parser.MarkdownBaseScalar
import com.example.frogreader.data.parser.MarkdownBaseScalarKind
import com.example.frogreader.data.parser.decodeMarkdownBaseScalar
import com.example.frogreader.data.parser.parseMarkdownBaseValue
import com.example.frogreader.data.parser.splitMarkdownBaseMapping
import com.example.frogreader.data.parser.stripMarkdownBaseComment

internal data class MarkdownBaseTable(
    val name: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val totalRows: Int,
)

internal fun parseMarkdownBase(source: String, notes: List<MarkdownBundleBaseNote>): List<MarkdownBaseTable> {
    require(source.length <= 128 * 1024)
    val lines = source.removePrefix("\uFEFF").lineSequence().mapNotNull { raw ->
        val indent = raw.indexOfFirst { !it.isWhitespace() }
        if (indent < 0 || raw[indent] == '#' || raw == "---" || raw == "...") return@mapNotNull null
        require(indent <= 32 && raw.take(indent).all { it == ' ' })
        val content = stripMarkdownBaseComment(raw.substring(indent))
        require(content.length <= 2_048)
        BaseLine(indent, content)
    }.toList()
    require(lines.size <= 512)
    val parser = BaseYaml(lines)
    val root = parser.parse().fields("filters", "properties", "views")
    val globalFilter = root["filters"]?.let { parseBaseFilter(it) }
    val propertyLabels = root["properties"]?.fields()?.mapValues { (_, value) ->
        requireNotNull(value.fields("displayName")["displayName"]).text()
    }.orEmpty()
    val views = requireNotNull(root["views"]).items()
    require(views.size in 1..8)
    return views.mapIndexed { index, definition ->
        val view = definition.fields("type", "name", "limit", "order", "filters", "sort")
        require(view["type"]?.text() in setOf("table", "list"))
        val fields = view["order"]?.items()?.map { baseField(it.text()) } ?: listOf(baseField("file.name"))
        require(fields.size in 1..12)
        val localFilter = view["filters"]?.let { parseBaseFilter(it) }
        val limit = view["limit"]?.let { requireNotNull(it.text().toIntOrNull()).also { n -> require(n >= 0) } }
        val sorts = view["sort"]?.items()?.map { item ->
            val sort = item.fields("property", "direction")
            val field = baseField(requireNotNull(sort["property"]).text())
            val direction = sort["direction"]?.text() ?: "ASC"
            require(direction == "ASC" || direction == "DESC")
            Comparator<MarkdownBundleBaseNote> { a, b ->
                val comparison = compareBaseScalars(field.value(a), field.value(b))
                if (direction == "DESC") -comparison else comparison
            }
        }.orEmpty()
        require(sorts.size <= 4)
        val matches = notes.filter { note ->
            globalFilter?.invoke(note) != false && localFilter?.invoke(note) != false
        }
        val sorted = matches.sortedWith { a, b ->
            sorts.firstNotNullOfOrNull { it.compare(a, b).takeIf { value -> value != 0 } }
                ?: a.path.compareTo(b.path)
        }
        val count = minOf(sorted.size, limit ?: sorted.size)
        MarkdownBaseTable(
            name = view["name"]?.text()?.take(128) ?: "View ${index + 1}",
            headers = fields.map { (key, _) ->
                propertyLabels[key] ?: propertyLabels[key.removePrefix("note.")] ?: key.substringAfter('.')
            },
            rows = sorted.take(count.coerceAtMost(250)).map { note ->
                fields.map { (_, value) -> value(note)?.text?.take(512).orEmpty() }
            },
            totalRows = count,
        )
    }
}

private data class BaseField(val name: String, val value: (MarkdownBundleBaseNote) -> MarkdownBaseScalar?)

private fun baseField(key: String): BaseField {
    val value: (MarkdownBundleBaseNote) -> MarkdownBaseScalar? = when (key) {
        "file.path" -> { note -> MarkdownBaseScalar(note.path) }
        "file.name" -> { note -> MarkdownBaseScalar(note.path.substringAfterLast('/').substringBeforeLast('.')) }
        "file.ext" -> { note -> MarkdownBaseScalar(note.path.substringAfterLast('/').substringAfterLast('.', "")) }
        "file.folder" -> { note -> MarkdownBaseScalar(note.path.substringBeforeLast('/', "")) }
        else -> {
            val property = key.removePrefix("note.")
            require(property.length in 1..128 && property.none { it.isISOControl() || it in ".[]()" })
            val accessor: (MarkdownBundleBaseNote) -> MarkdownBaseScalar? = { note -> note.properties[property] }
            accessor
        }
    }
    return BaseField(key, value)
}

private typealias BaseFilter = (MarkdownBundleBaseNote) -> Boolean

private val baseComparison = Regex("""^([\p{L}\p{N}_.-]+)\s*(==|!=|>=|<=|>|<)\s*(.+)$""")
private val baseFolder = Regex("""^file\.inFolder\(\s*("[^"]*"|'[^']*')\s*\)$""")

private fun parseBaseFilter(value: BaseYamlValue): BaseFilter {
    if (value is BaseYamlValue.Text) {
        val folder = baseFolder.matchEntire(value.value)?.groupValues?.get(1)
            ?.let(::decodeMarkdownBaseScalar)?.trim('/')
        if (folder != null) {
            return { it.path.substringBeforeLast('/', "") == folder || it.path.startsWith("$folder/") }
        }
        val (property, operator, rawExpected) = requireNotNull(baseComparison.matchEntire(value.value)).destructured
        val field = baseField(property)
        val expected = if (rawExpected == "null") null else {
            require(rawExpected.first() in "\"'" || rawExpected in setOf("true", "false") ||
                rawExpected.toDoubleOrNull()?.isFinite() == true)
            requireNotNull(parseMarkdownBaseValue(rawExpected))
        }
        return { note ->
            val actual = field.value(note)
            val comparison = compareBaseScalars(actual, expected)
            when (operator) {
                "==" -> comparison == 0
                "!=" -> comparison != 0
                else -> actual != null && expected != null && actual.kind == expected.kind && when (operator) {
                    ">" -> comparison > 0
                    ">=" -> comparison >= 0
                    "<" -> comparison < 0
                    else -> comparison <= 0
                }
            }
        }
    }
    val (operator, group) = value.fields("and", "or", "not").entries.single()
    val filters = group.items().map(::parseBaseFilter)
    require(filters.isNotEmpty())
    return when (operator) {
        "and" -> { note -> filters.all { it(note) } }
        "or" -> { note -> filters.any { it(note) } }
        else -> { note -> filters.none { it(note) } }
    }
}

private fun compareBaseScalars(a: MarkdownBaseScalar?, b: MarkdownBaseScalar?): Int {
    return when {
        a == null || b == null -> compareValues(a?.kind, b?.kind)
        a.kind != b.kind -> a.kind.compareTo(b.kind)
        a.kind == MarkdownBaseScalarKind.NUMBER -> a.text.toDouble().compareTo(b.text.toDouble())
        else -> a.text.compareTo(b.text)
    }
}

private data class BaseLine(val indent: Int, val content: String) {
    val isItem: Boolean get() = content == "-" || content.startsWith("- ")
}

private sealed interface BaseYamlValue {
    data class Text(val value: String) : BaseYamlValue
    data class Mapping(val values: Map<String, BaseYamlValue>) : BaseYamlValue
    data class ListValue(val values: List<BaseYamlValue>) : BaseYamlValue

    fun fields(vararg accepted: String): Map<String, BaseYamlValue> =
        (this as Mapping).values.also { fields ->
            require(accepted.isEmpty() || fields.keys.all { it in accepted })
        }

    fun items(): List<BaseYamlValue> = (this as ListValue).values
    fun text(): String = (this as Text).value
}

/** Small indentation-based grammar. Scalars are data and never resolve YAML tags or aliases. */
private class BaseYaml(private val lines: List<BaseLine>) {
    private var index = 0

    fun parse(): BaseYamlValue {
        val root = parseBlock(0, 0)
        require(index == lines.size)
        return root
    }

    private fun parseBlock(indent: Int, depth: Int): BaseYamlValue {
        require(depth <= 8)
        return if (lines.getOrNull(index)?.isItem == true) parseList(indent, depth)
        else parseMap(indent, depth)
    }

    private fun parseList(indent: Int, depth: Int): BaseYamlValue.ListValue {
        val items = mutableListOf<BaseYamlValue>()
        while (lines.getOrNull(index)?.let { it.indent == indent && it.isItem } == true) {
            val text = lines[index++].content.drop(1).trimStart()
            val next = lines.getOrNull(index)
            items += when {
                text.isEmpty() && next != null && next.indent > indent -> parseBlock(next.indent, depth + 1)
                splitMarkdownBaseMapping(text) != null -> parseMap(indent + 2, depth + 1, text)
                else -> scalar(text)
            }
        }
        return BaseYamlValue.ListValue(items)
    }

    private fun parseMap(indent: Int, depth: Int, first: String? = null): BaseYamlValue.Mapping {
        require(depth <= 8)
        val values = linkedMapOf<String, BaseYamlValue>()
        var content = first
        while (true) {
            val line = content ?: lines.getOrNull(index)
                ?.takeIf { it.indent == indent && !it.isItem }?.content?.also { index++ }
                ?: break
            content = null
            val (rawKey, rawValue) = requireNotNull(splitMarkdownBaseMapping(line))
            val key = requireNotNull(decodeMarkdownBaseScalar(rawKey))
            require(key.isNotBlank() && key.length <= 128 && key !in values && key != "<<")
            val next = lines.getOrNull(index)
            values[key] = when {
                rawValue.isNotEmpty() -> scalar(rawValue)
                next != null && next.indent > indent -> parseBlock(next.indent, depth + 1)
                next?.indent == indent && next.isItem -> parseList(indent, depth + 1)
                else -> BaseYamlValue.Text("")
            }
        }
        return BaseYamlValue.Mapping(values)
    }

    private fun scalar(raw: String): BaseYamlValue = when (raw) {
        "[]" -> BaseYamlValue.ListValue(emptyList())
        "{}" -> BaseYamlValue.Mapping(emptyMap())
        else -> {
            require(raw.firstOrNull()?.let { it !in "[{|>&*!" } != false)
            BaseYamlValue.Text(requireNotNull(decodeMarkdownBaseScalar(raw)))
        }
    }
}
