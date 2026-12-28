@file:kotlinx.serialization.UseSerializers(ParsedAnnotatedStringSerializer::class)

package com.example.frogreader.data.model

import kotlinx.serialization.Serializable

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType

/** Metadata extracted at import time. */
class BookMetadata(
    val title: String?,
    val author: String?,
    val coverBytes: ByteArray?,
    /** Every author when the book lists several ([author] stays the first). */
    val authors: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val series: String? = null,
    val seriesNumber: Float? = null,
    val publisher: String? = null,
    val year: String? = null,
    val isbn: String? = null,
    val translators: List<String> = emptyList(),
    /** Annotation / back-cover blurb, plain text. */
    val description: String? = null,
    val language: String? = null,
    val additionalMetadata: Map<String, String> = emptyMap(),
) {
    /** Derived import result, seeded into a rebuildable cache after the file is committed. */
    internal var pdfOutline: PdfOutline? = null

    /** Shown before a PDF is added. The library counts pages itself once the book is opened. */
    internal var pdfPages: Int? = null
}

/**
 * Annotation tag marking a footnote reference inside paragraph text.
 * The annotation value is the key into [BookContent.notes].
 */
const val FOOTNOTE_TAG = "footnote"

/**
 * Annotation tag marking a link that jumps somewhere else in the book —
 * a Contents entry, a cross-reference. The value is the key into
 * [BookContent.linkTargets]. Footnotes keep their own tag: they open a
 * popup instead of moving the reader.
 */
const val LINK_TAG = "internalLink"

/** A safe external URI (`http`, `https`, `mailto` or `tel`). */
const val EXTERNAL_LINK_TAG = "externalLink"

/**
 * Annotation tag marking an image that sits *inside* the text flow — most
 * often a decorative initial ("К" drawn as a picture at the start of a
 * chapter). The annotation value is the image's file path, and it covers a
 * single [INLINE_IMAGE_CHAR]; the reader turns it into a text placeholder
 * sized in em, so the picture scales with the font like a real letter.
 */
const val INLINE_IMAGE_TAG = "inlineImage"

/** Optional author-provided description over the same inline-image range. */
const val INLINE_IMAGE_ALT_TAG = "inlineImageAlt"

/** The width the book gives an inline image, in em. */
const val INLINE_IMAGE_WIDTH_TAG = "inlineImageWidth"

/** The character an inline image occupies (Unicode object replacement). */
const val INLINE_IMAGE_CHAR = "\uFFFC"

/** Fully parsed book, produced when the reader opens a book. */
@Serializable
class BookContent(
    val chapters: List<Chapter>,
    /**
     * Footnote key → complete rich note document (for example `#n53` in
     * FB2 or `OPS/notes.xhtml#n53` in EPUB). Notes deliberately live outside
     * [chapters]: opening one must never change reading order, search,
     * pagination or progress.
     */
    val notes: Map<String, NoteDocument> = emptyMap(),
    /** Link key → (chapter index, element index) for in-book navigation. */
    val linkTargets: Map<String, Pair<Int, Int>> = emptyMap(),
    /** Fonts embedded in the book (EPUB @font-face), extracted to disk. */
    val fonts: List<BookFont> = emptyList(),
    /**
     * Normalized BCP-47 language tag ("ru", "uk", …) from the book's
     * metadata or the Cyrillic content heuristic; drives hyphenation.
     */
    val language: String? = null,
    /**
     * Documents deliberately excluded from the publication's sequential
     * reading order (EPUB spine `linear="no"`). They are kept out of
     * [chapters], pagination, progress and search, but remain renderable when
     * an in-book hyperlink names them.
     *
     * The map key is the parser's canonical package path. Keeping the
     * document as a separate surface is important: appending it to [chapters]
     * would silently turn non-linear content into the end of the book.
     */
    val linkedDocuments: Map<String, LinkedDocument> = emptyMap(),
    /** Link key -> exact element inside one of [linkedDocuments]. */
    val linkedDocumentTargets: Map<String, LinkedDocumentTarget> = emptyMap(),
    /**
     * Author-defined TOC in display order. Its destination is typed so a
     * non-linear entry can never be mistaken for a sequential chapter index.
     * Parsers that do not provide a navigation document leave this empty and
     * the reader derives a flat TOC from [chapters].
     */
    val navigation: List<BookNavigationEntry> = emptyList(),
    /**
     * Lossless publisher-layout description for EPUB/KF8 publications that
     * contain fixed-layout spine items. The native [chapters] representation
     * remains populated as a readable fallback; a dedicated renderer may use
     * this immutable package model without changing pagination semantics.
     */
    val publisherPublication: PublisherPublication? = null,
    /**
     * Logical order of pages in paged reading mode. EPUB may declare it on
     * the spine; DEFAULT is resolved from the book language, never the app UI
     * locale, so one Arabic quotation cannot reverse a Russian publication.
     */
    val pageProgression: PageProgression = PageProgression.DEFAULT,
    /** Exact EPUB spine coordinates for the sequential leaves present in this snapshot. */
    val epubSourceRanges: List<EpubSourceRange> = emptyList(),
) {
    @kotlinx.serialization.Transient
    val totalElements: Int = chapters.sumOf { it.elements.size }
}

/**
 * A footnote rendered by the same block engine as a chapter.
 *
 * Keeping the original [ContentElement] stream preserves headings, quotes,
 * poems, tables, block/inline images, links and publisher styles. A note is a
 * transient surface only; it has no chapter/progress coordinates of its own.
 */
@Serializable
data class NoteDocument(
    val elements: List<ContentElement>,
    /** Publisher boxes over [elements]; they never consume note coordinates. */
    val publisherBoxes: List<PublisherBoxSpan> = emptyList(),
) {
    /** Plain representation for diagnostics, format-parity tests and a11y. */
    val text: String
        get() = elements.mapNotNull { element ->
            when (element) {
                is ContentElement.Paragraph -> element.text.text
                is ContentElement.Heading -> element.text
                is ContentElement.Table -> element.flatText()
                is ContentElement.Image -> element.altText
                ContentElement.Divider -> null
                is ContentElement.Spacer -> null
            }
        }.joinToString("\n\n")
}

/** A renderable document outside the normal reading order. */
@Serializable
class LinkedDocument(
    /** Stable parser-defined identity, normally the canonical package path. */
    val id: String,
    val title: String?,
    val elements: List<ContentElement>,
    /** Publisher boxes over [elements], outside sequential reading progress. */
    val publisherBoxes: List<PublisherBoxSpan> = emptyList(),
)

/** Destination of a hyperlink into a non-linear [LinkedDocument]. */
@Serializable
data class LinkedDocumentTarget(
    val documentId: String,
    val elementIndex: Int,
)

/** One author-defined navigation row (EPUB nav/NCX, or an equivalent TOC). */
@Serializable
class BookNavigationEntry(
    val title: String,
    val depth: Int,
    val target: BookNavigationTarget,
)

/** A TOC destination without sentinel indices or mixed coordinate spaces. */
@Serializable
sealed interface BookNavigationTarget {
    @Serializable
    data class ReadingOrder(
        val chapterIndex: Int,
        val elementIndex: Int,
    ) : BookNavigationTarget

    @Serializable
    data class Linked(
        val documentId: String,
        val elementIndex: Int,
    ) : BookNavigationTarget
}

/** One embedded font file: a face of [family] extracted to [path]. */
@Serializable
data class BookFont(
    /** Normalized (lowercased) family name as the book's CSS calls it. */
    val family: String,
    val path: String,
    val bold: Boolean,
    val italic: Boolean,
    /** Actual CSS face weight; the legacy flag remains compatible with older callers. */
    val weight: Int = if (bold) 700 else 400,
    /** A variable @font-face descriptor can offer a continuous range. */
    val weightMin: Int = weight,
    val weightMax: Int = weight,
    /** CSS face-width descriptor (percent); a range can describe variable widths. */
    val stretchMin: Float = 100f,
    val stretchMax: Float = stretchMin,
    /** CSS character coverage; null means the descriptor allows all Unicode code points. */
    val unicodeRange: String? = null,
)

@Serializable
class Chapter(
    val title: String?,
    val elements: List<ContentElement>,
    /**
     * Nesting depth in the book's own hierarchy (0 = top level). A "part"
     * chapter at depth 0 may be followed by its "book"/"chapter" children at
     * depth 1, 2, … — the TOC renders them as a collapsible tree.
     */
    val depth: Int = 0,
    /** Publisher boxes over [elements]; boxes do not consume element indices. */
    val publisherBoxes: List<PublisherBoxSpan> = emptyList(),
)

@Serializable
sealed interface ContentElement {
    /** Regular text paragraph; [style] tweaks rendering, [block] refines it. */
    @Serializable
    data class Paragraph(
        val text: AnnotatedString,
        val style: ParagraphStyle = ParagraphStyle.NORMAL,
        val block: BlockStyle? = null,
    ) : ContentElement

    @Serializable
    data class Heading(
        /** Inline formatting is part of a heading, not decoration around it. */
        val styledText: AnnotatedString,
        val level: Int,
        val block: BlockStyle? = null,
    ) : ContentElement {
        constructor(
            text: String,
            level: Int,
            block: BlockStyle? = null,
        ) : this(AnnotatedString(text), level, block)

        /** Plain text for TOC labels, search, previews and stable anchors. */
        val text: String get() = styledText.text
    }

    /**
     * Absolute path of an image file extracted into app storage.
     *
     * [widthFrac], [widthEm] and [heightEm] carry the size the book's CSS asks for —
     * ornaments and inline marks are often set to `height: 1em`, and
     * blowing those up to the full column width wastes half a page.
     * Both null = the reader's default (fit the column width).
     */
    @Serializable
    data class Image(
        val path: String,
        val widthFrac: Float? = null,
        /** Absolute CSS width normalized to root em; percentage uses [widthFrac]. */
        val widthEm: Float? = null,
        val heightEm: Float? = null,
        /** Author-provided alternative text for accessibility/fallbacks. */
        val altText: String? = null,
        /** Own CSS vertical margins, including explicit zero (publisher mode). */
        val spaceBeforeSpecified: Boolean = false,
        val spaceAfterSpecified: Boolean = false,
        /** Authored maximum height, normalized to reader-root em. */
        val maxHeightEm: Float? = null,
        /** CSS `max-height: Nvh`, relative to the available reading viewport. */
        val maxHeightViewportFrac: Float? = null,
        val maxWidthEm: Float? = null,
        val maxWidthFrac: Float? = null,
        /** Publisher dark-scheme image treatment, independent of text metrics. */
        val darkModeInvert: Boolean = false,
        val darkModeBackgroundArgb: Int? = null,
        val darkModeBackgroundCurrentColor: Boolean = false,
        /** Raw Mermaid diagram source for deferred offscreen SVG rendering (Markdown). */
        val mermaidSource: String? = null,
        /** Empty paragraphs that stood before this picture, in lines. */
        val blankLinesBefore: Float = 0f,
        /** The picture opens a new file of the book inside a chapter. */
        val startsFile: Boolean = false,
    ) : ContentElement

    @Serializable
    data object Divider : ContentElement

    /** Deliberate vertical gap (FB2 `<empty-line/>`, EPUB spacing blocks). */
    @Serializable
    data class Spacer(val heightEm: Float = 1f) : ContentElement

    /** A real table grid; pagination may break it between rows. */
    @Serializable
    data class Table(
        val rows: List<TableRow>,
        val block: BlockStyle? = null,
        /** Bounded horizontal CSS row, distinct from a semantic table grid. */
        val publisherRowLayout: PublisherRowLayout? = null,
        val centerCellsVertically: Boolean = false,
        /** Authored simple max-width media query that stacks this table's cells. */
        val stackCellsBelowCssPx: Float? = null,
        /** Own frame for formats without retained publisher box ranges (FB2). */
        val publisherBox: PublisherBoxStyle? = null,
        /** Allows wide Markdown/GFM tables to scroll horizontally instead of collapsing columns. */
        val allowHorizontalScroll: Boolean = false,
    ) : ContentElement {
        /** The table's text flattened row by row (search, previews). */
        fun flatText(): String = rows.joinToString("\n") { row ->
            row.cells.joinToString("  ") { it.text.text }
        }
    }
}

@Serializable
enum class PublisherRowLayout { NATURAL, SPACE_BETWEEN, SPACE_AROUND }

/**
 * How much text a bookmark remembers about the place it marks.
 *
 * Long enough to be unique in a book, short enough that a stored bookmark stays
 * small. It is also the anchor: when a book's file is replaced, the paragraph
 * indices a bookmark was saved with mean nothing in the new file, and this text
 * is the only thing left that still identifies the spot.
 */
const val BOOKMARK_PREVIEW_CHARS = 90

/**
 * The element's own text, cut to [BOOKMARK_PREVIEW_CHARS], or null for elements
 * that have none — an image or a divider is not somewhere you can be.
 */
fun ContentElement.previewText(): String? = anchorText()?.take(BOOKMARK_PREVIEW_CHARS)

/** The element's own characters, the ones saved places count, or null when it has none. */
fun ContentElement.anchorText(): String? = when (this) {
    is ContentElement.Paragraph -> text.text
    is ContentElement.Heading -> text
    is ContentElement.Table -> flatText()
    is ContentElement.Image, is ContentElement.Spacer, ContentElement.Divider -> null
}

@Serializable
class TableRow(
    val cells: List<TableCell>,
    /** Header rows repeat when the table continues on the next page. */
    val isHeader: Boolean,
)

@Serializable
class TableCell(
    val text: AnnotatedString,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    /** null → start-aligned (header cells default to center at render). */
    val align: BlockAlign? = null,
    val header: Boolean = false,
    /**
     * Typography computed for this cell when it differs from the surrounding
     * table.  Keeping it separate from [text] is important: an author can put
     * font/language/direction rules directly on `tr`/`td`/`th`, and embedded
     * font families can only be resolved by the renderer, after parsing.
     */
    val block: BlockStyle? = null,
    /** Authored cell padding/background/borders/width (publisher mode). */
    val publisherBox: PublisherBoxStyle? = null,
    /** Distinguishes CSS `padding: 0` from no authored padding declaration. */
    val publisherPaddingSpecified: Boolean = false,
    /** Own/table/row border policy, including explicit `none` instead of a reader grid. */
    val publisherBorderSpecified: Boolean = false,
    val narrowStyle: TableCellStyle? = null,
)

/** Geometry and text style for an admitted responsive table-cell variant. */
@Serializable
data class TableCellStyle(
    val block: BlockStyle? = null,
    val publisherBox: PublisherBoxStyle? = null,
    val align: BlockAlign? = null,
    val publisherPaddingSpecified: Boolean = false,
    val publisherBorderSpecified: Boolean = false,
)

@Serializable
enum class ParagraphStyle { NORMAL, QUOTE, POEM }

/**
 * Block alignment as authored.
 *
 * START/END are logical and follow the paragraph's bidi direction; LEFT/RIGHT
 * are physical CSS/legacy alignments and must not flip in an RTL paragraph.
 */
@Serializable
enum class BlockAlign { START, CENTER, END, JUSTIFY, LEFT, RIGHT }

/** Base direction requested by the publication. AUTO uses the first strong character. */
@Serializable
enum class BookTextDirection { LTR, RTL, AUTO }

/**
 * Inline Unicode Bidirectional Algorithm scope retained outside visible text.
 *
 * Parsers store these as [BIDI_TAG] string annotations. The renderer turns
 * them into a temporary layout-only string with UBA controls and an explicit
 * source/layout offset map; search, quotes and clipboard therefore continue
 * to use the exact author text without invisible control characters.
 */
@Serializable
enum class InlineBidiMode {
    ISOLATE_AUTO,
    ISOLATE_LTR,
    ISOLATE_RTL,
    EMBED_LTR,
    EMBED_RTL,
    OVERRIDE_LTR,
    OVERRIDE_RTL,
    ISOLATE_OVERRIDE_LTR,
    ISOLATE_OVERRIDE_RTL,
    PLAINTEXT,
}

const val BIDI_TAG = "frogreader:bidi"

/** CSS visibility preserves advance widths while keeping glyphs invisible. */
const val HIDDEN_TEXT_TAG = "frogreader:hidden"

/** Named embedded family resolved after font files are loaded for a reader session. */
const val INLINE_FONT_FAMILY_TAG = "frogreader:font-family"

/** Semantic `AnnotatedString` annotation tags shared between Rust and Kotlin Markdown pipelines. */
object MarkdownAnnotationTags {
    const val HIGHLIGHT = "frogreader:hl"
    const val SYNTAX = "frogreader:syntax"
    const val TAG_PILL = "frogreader:tag"
    const val TASK = "frogreader:task"
    const val KBD = "frogreader:kbd"
    const val ABBR = "frogreader:abbr"
    const val METER = "frogreader:meter"
    const val UNRESOLVED_LINK = "frogreader:unresolvedLink"
}

const val MARKDOWN_HIGHLIGHT_TAG = MarkdownAnnotationTags.HIGHLIGHT
const val MARKDOWN_SYNTAX_TAG = MarkdownAnnotationTags.SYNTAX
const val MARKDOWN_TAG_PILL_TAG = MarkdownAnnotationTags.TAG_PILL
const val MARKDOWN_TASK_TAG = MarkdownAnnotationTags.TASK
const val MARKDOWN_KBD_TAG = MarkdownAnnotationTags.KBD
const val MARKDOWN_ABBR_TAG = MarkdownAnnotationTags.ABBR
const val MARKDOWN_METER_TAG = MarkdownAnnotationTags.METER
const val MARKDOWN_UNRESOLVED_LINK_TAG = MarkdownAnnotationTags.UNRESOLVED_LINK

/**
 * Block presentation computed by a parser — from EPUB CSS or FB2 semantics.
 * Null fields fall back to the reader's defaults for the element's
 * [ParagraphStyle]/heading level, so a partially styled book still looks
 * consistent with the user's settings.
 *
 * Some fields are only honored in the "publisher's formatting" mode
 * ([fontFamily], [lineHeightMult], [hyphens], exact [firstLineIndentEm],
 * START/JUSTIFY alignment of body text) — by default the user's typography
 * settings win over the book for those.
 */
@Serializable
@InternedFrbStyle
data class BlockStyle(
    val align: BlockAlign? = null,
    val italic: Boolean? = null,
    val bold: Boolean? = null,
    /**
     * Font size relative to the reader's base size (CSS em).
     * null means "unspecified", so a heading can distinguish its semantic
     * H1-H6 default from an author's explicit `font-size: 1em`.
     */
    val fontScale: Float? = null,
    /** Extra logical start/end indents (`margin-inline-*`, list/quote semantics). */
    val indentStartFrac: Float = 0f,
    val indentStartEm: Float = 0f,
    val indentEndFrac: Float = 0f,
    val indentEndEm: Float = 0f,
    /** Physical CSS left/right box indents; these never mirror in RTL. */
    val indentLeftFrac: Float = 0f,
    val indentLeftEm: Float = 0f,
    val indentRightFrac: Float = 0f,
    val indentRightEm: Float = 0f,
    /** First-line indent: null = reader default, false = none, true = force. */
    val firstLineIndent: Boolean? = null,
    /** Exact first-line indent width in em, when the book specifies one. */
    val firstLineIndentEm: Float? = null,
    /** CSS block lines retain their flow geometry when using reader typography. */
    val isCssTextLine: Boolean = false,
    /** Extra vertical spacing (em) above/below the block. */
    val spaceBeforeEm: Float = 0f,
    val spaceAfterEm: Float = 0f,
    /**
     * The semantic leaf owns an authored CSS margin on this edge.
     *
     * Its numeric value is painted once by PublisherBoxSpan; these presence
     * bits only suppress the reader's native paragraph/heading spacing while
     * publisher formatting is enabled. Keeping value and presence separate
     * preserves an explicit `margin: 0` without double-counting non-zero CSS.
     */
    val spaceBeforeSpecified: Boolean = false,
    val spaceAfterSpecified: Boolean = false,
    /** The book's font family for this block (normalized CSS name). */
    val fontFamily: String? = null,
    /** The book's line height as a multiplier of the font size. */
    val lineHeightMult: Float? = null,
    /** The book's own hyphenation wish (CSS hyphens), if declared. */
    val hyphens: Boolean? = null,
    /** CSS page-break-before: always — this block starts a fresh page. */
    val pageBreakBefore: Boolean = false,
    /** Publisher styling of this paragraph's decorated initial (drop caps). */
    val firstLetter: FirstLetterStyle? = null,
    /** A small floated image the paragraph's text wraps around. */
    val floatImage: FloatImage? = null,
    /** Nearest `lang`/`xml:lang`, normalized when valid. */
    val language: String? = null,
    /** Explicit HTML/CSS/FB2 base direction; null keeps content auto-detection. */
    val direction: BookTextDirection? = null,
    /** Author foreground in packed ARGB (`0xAARRGGBB`), publisher mode only. */
    val foregroundColorArgb: Int? = null,
    /** Author box background in packed ARGB, publisher mode only. */
    val backgroundColorArgb: Int? = null,
    /** OpenType features shared by native text measurement and rendering. */
    val fontFeatureSettings: String? = null,
    /** Numeric CSS weight, retained for both measurement and rendering. */
    val fontWeight: Int? = null,
    /** Inherited publisher variable-font axes, width and optical sizing. */
    val fontTypography: FontTypography? = null,
    /**
     * Empty paragraphs that stood before this block, in lines: a pause between scenes or stanzas.
     * They are no elements of their own because saved places count elements.
     */
    val blankLinesBefore: Float = 0f,
    /** The block opens a new file of the book inside a chapter, which printed books begin on a new page. */
    val startsFile: Boolean = false,
) {
    val isDefault: Boolean
        get() = this == DEFAULT

    /** What the book wants done with long words. Justified text needs hyphens, or it fills with gaps. */
    val hyphenates: Boolean?
        get() = hyphens ?: true.takeIf { align == BlockAlign.JUSTIFY }

    companion object {
        val DEFAULT = BlockStyle()
    }
}

/**
 * A CSS-floated image attached to a paragraph: in publisher's-formatting
 * mode the text wraps beside it, otherwise it renders as a block image
 * above the paragraph. The element stream itself never depends on settings.
 */
@Serializable
data class FloatImage(
    /** Absolute path of the extracted image file. */
    val path: String,
    /** Image width as a fraction of the text column (≤ 0.45). */
    val widthFrac: Float,
    val left: Boolean,
    val altText: String? = null,
)

/**
 * Style of a paragraph's decorated initial. This can come from CSS
 * `::first-letter` or from a leading floated text span (the portable Kindle
 * pattern used when `::first-letter` is unavailable).
 * [isDropCap] marks caps meant to be set large beside the text
 * (float:left or a noticeably enlarged font); rendering it is gated
 * behind the "publisher's formatting" toggle.
 */
@Serializable
data class FirstLetterStyle(
    /** Font size of the cap relative to the paragraph's font. */
    val scale: Float,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val isDropCap: Boolean,
    /** Normalized font family the book asks for, if any. */
    val fontFamily: String? = null,
    /** Initial foreground/background, gated with publisher styles. */
    val foregroundColorArgb: Int? = null,
    val backgroundColorArgb: Int? = null,
    /** False for an explicit `float:right` initial. */
    val leftSide: Boolean = true,
    /** Effective direction/language of an explicit initial text span. */
    val direction: BookTextDirection? = null,
    val language: String? = null,
    /**
     * UTF-16 length of a leading floated text span already present at offset
     * zero in the paragraph. Null means the renderer derives a conventional
     * first grapheme for `::first-letter`.
     */
    val sourceTextLength: Int? = null,
    val fontWeight: Int? = null,
    /** Inherited publisher variable-font axes, width and optical sizing. */
    val fontTypography: FontTypography? = null,
    val fontFeatureSettings: String? = null,
)

/**
 * Styles footnote references as small superscript markers (like printed
 * books). Applied before pagination so measurement matches rendering.
 */
fun AnnotatedString.withFootnoteRefStyle(): AnnotatedString {
    val refs = getStringAnnotations(FOOTNOTE_TAG, 0, length)
    if (refs.isEmpty()) return this
    val builder = AnnotatedString.Builder(this)
    for (ref in refs) {
        builder.addStyle(
            SpanStyle(
                fontSize = TextUnit(0.72f, TextUnitType.Em),
                baselineShift = BaselineShift(0.35f),
            ),
            ref.start,
            ref.end,
        )
    }
    return builder.toAnnotatedString()
}

/** Removes footnote markers from the text entirely. */
fun AnnotatedString.withoutFootnotes(): AnnotatedString {
    val refs = getStringAnnotations(FOOTNOTE_TAG, 0, length).sortedBy { it.start }
    if (refs.isEmpty()) return this
    val builder = AnnotatedString.Builder()
    var position = 0
    for (ref in refs) {
        if (ref.start > position) builder.append(subSequence(position, ref.start))
        position = maxOf(position, ref.end)
    }
    if (position < length) builder.append(subSequence(position, length))
    return builder.toAnnotatedString()
}
