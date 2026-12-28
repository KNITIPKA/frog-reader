package com.example.frogreader.ui.reader

import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.BookChoice
import com.example.frogreader.data.PageMargins
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.BlockAlign
import com.example.frogreader.data.model.BlockStyle
import com.example.frogreader.data.model.BookTextDirection
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.HeadingDefaults
import com.example.frogreader.data.model.ParagraphStyle
import com.example.frogreader.data.model.FontTypography
import com.example.frogreader.data.model.anchorText
import com.example.frogreader.data.parser.LanguageTag
import com.example.frogreader.ui.theme.fontFamilyFor
import com.example.frogreader.ui.theme.genericFontFamilyForCss
import com.example.frogreader.ui.theme.resolveFontTypography
import com.example.frogreader.ui.theme.bundledFontFamilyForCss

/**
 * Letters stand where the font puts them, as in print. Otherwise every width is rounded to whole pixels, and
 * the gaps between letters come out uneven, most of all in older fonts such as Times New Roman.
 */
internal val LETTER_WIDTHS: TextMotion = TextMotion.Animated

/**
 * Single source of truth for reader text styles and spacing.
 * Pagination measures with these exact values, and both reading modes render
 * with them — otherwise paged text would overflow its page.
 *
 * Books contribute [BlockStyle]s (from EPUB CSS or FB2 semantics); user
 * settings contribute the base font, size, line height and justification.
 * Everything here merges the two, so a change in either lands consistently
 * in measurement and drawing.
 */
object ReaderMetrics {

    /** Base horizontal padding of the reading column (user setting). */
    fun horizontalPadding(settings: ReaderSettings): Dp = settings.sideMarginDp.dp

    /** Resolve old presets through the same bounds as numeric settings. */
    fun horizontalPadding(margins: PageMargins): Dp =
        horizontalPadding(ReaderSettings(pageMargins = margins))

    val maxImageHeight = 520.dp

    internal fun blockOf(element: ContentElement): BlockStyle? = when (element) {
        is ContentElement.Paragraph -> element.block
        is ContentElement.Heading -> element.block
        is ContentElement.Table -> element.block
        else -> null
    }

    /**
     * Effective logical start/end padding beyond the base column padding.
     * Logical and physical CSS insets are retained separately in [BlockStyle];
     * folding physical left/right into this pair keeps pagination dependent
     * only on the sum while preserving the correct side at render time.
     */
    fun horizontalInsets(
        element: ContentElement,
        contentWidth: Dp,
        fontSize: Float,
    ): Pair<Dp, Dp> {
        val kindInset = when ((element as? ContentElement.Paragraph)?.style) {
            ParagraphStyle.QUOTE -> 20.dp
            ParagraphStyle.POEM -> 24.dp
            else -> 0.dp
        }
        val block = blockOf(element) ?: return kindInset to 0.dp

        var start = (contentWidth * block.indentStartFrac) +
            (fontSize * block.indentStartEm).dp
        var end = (contentWidth * block.indentEndFrac) +
            (fontSize * block.indentEndEm).dp
        // A quote whose CSS specifies no indent of its own still keeps the
        // reader's default inset, so quotations stay visually set off.
        if (start < kindInset) start = kindInset
        val left = (contentWidth * block.indentLeftFrac) +
            (fontSize * block.indentLeftEm).dp
        val right = (contentWidth * block.indentRightFrac) +
            (fontSize * block.indentRightEm).dp
        if (isRtl(element)) {
            start += right
            end += left
        } else {
            start += left
            end += right
        }
        return start.coerceAtMost(contentWidth * 0.45f) to
            end.coerceAtMost(contentWidth * 0.45f)
    }

    /**
     * Converts the author's logical start/end indents to physical left/right
     * independently of the Android UI locale. Pagination only needs their
     * sum; rendering needs this mapping to place an RTL block on the correct
     * side of the page.
     */
    fun physicalHorizontalInsets(
        element: ContentElement,
        contentWidth: Dp,
        fontSize: Float,
    ): Pair<Dp, Dp> {
        val (start, end) = horizontalInsets(element, contentWidth, fontSize)
        return if (isRtl(element)) end to start else start to end
    }

    /** Effective base direction for geometry; AUTO/null follows first strong text. */
    fun isRtl(element: ContentElement): Boolean {
        val block = blockOf(element)
        when (block?.direction) {
            BookTextDirection.LTR -> return false
            BookTextDirection.RTL -> return true
            BookTextDirection.AUTO, null -> Unit
        }
        val text = when (element) {
            is ContentElement.Paragraph -> element.text.text
            is ContentElement.Heading -> element.text
            is ContentElement.Table -> element.flatText()
            else -> ""
        }
        firstStrongRtl(text)?.let { return it }
        return LanguageTag.isRtl(block?.language)
    }

    private fun firstStrongRtl(text: String): Boolean? {
        var offset = 0
        while (offset < text.length) {
            val codePoint = text.codePointAt(offset)
            when (Character.getDirectionality(codePoint)) {
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
            }
            offset += Character.charCount(codePoint)
        }
        return null
    }

    /**
     * Vertical padding above/below an element (top, bottom).
     *
     * With publisher formatting enabled, an authored CSS margin replaces the
     * reader's semantic paragraph/heading gap on that edge. The authored
     * numeric margin is deliberately not added here: PublisherBoxSpan owns it
     * so a container range is measured and painted exactly once.
     */
    fun verticalPaddings(
        element: ContentElement,
        fontSize: Float,
        bookStyles: Boolean = false,
        paragraphGap: Dp = (ReaderSettings.DEFAULT_PARAGRAPH_SPACING * ReaderSettings.PARAGRAPH_SPACING_STEP_DP).dp,
    ): Pair<Dp, Dp> {
        val base = when (element) {
            is ContentElement.Paragraph -> when (element.style) {
                ParagraphStyle.NORMAL -> if (element.block?.isCssTextLine == true) 0.dp else paragraphGap / 2
                else -> 6.dp
            }

            is ContentElement.Heading -> 0.dp // asymmetric heading defaults below
            is ContentElement.Image -> 12.dp
            ContentElement.Divider -> 20.dp
            is ContentElement.Spacer -> 0.dp
            is ContentElement.Table -> 12.dp
        }
        val block = blockOf(element)
        val beforeSpecified = block?.spaceBeforeSpecified == true ||
            (element as? ContentElement.Image)?.spaceBeforeSpecified == true
        val afterSpecified = block?.spaceAfterSpecified == true ||
            (element as? ContentElement.Image)?.spaceAfterSpecified == true
        val defaultTop = if (element is ContentElement.Heading) {
            (fontSize * HeadingDefaults.spaceBeforeEm(element.level)).dp
        } else base
        val defaultBottom = if (element is ContentElement.Heading) {
            (fontSize * HeadingDefaults.spaceAfterEm(element.level)).dp
        } else base
        if (block == null && !beforeSpecified && !afterSpecified) return defaultTop to defaultBottom
        val baseTop = if (bookStyles && beforeSpecified) 0.dp else defaultTop
        val baseBottom = if (bookStyles && afterSpecified) 0.dp else defaultBottom
        // The book's own spacing wins when it asks for more than the default.
        val top = maxOf(baseTop, (fontSize * (block?.spaceBeforeEm ?: 0f)).dp)
        val bottom = maxOf(baseBottom, (fontSize * (block?.spaceAfterEm ?: 0f)).dp)
        return top to bottom
    }

    fun verticalPaddings(element: ContentElement, fontSize: Float, settings: ReaderSettings): Pair<Dp, Dp> {
        if (readerSpaces(element, settings)) return (settings.paragraphGapDp.dp / 2).let { it to it }
        return verticalPaddings(element, fontSize, settings.bookStyles, settings.paragraphGapDp.dp)
    }

    /**
     * The reader has set the gap between paragraphs over the one of the book. That is about running
     * text only: titles, verse, quotes, and the longer pauses of the book stay as they are.
     */
    private fun readerSpaces(element: ContentElement, settings: ReaderSettings): Boolean {
        if (!settings.bookStyles || settings.followsBook(BookChoice.PARAGRAPH_SPACING)) return false
        if (element !is ContentElement.Paragraph || element.style != ParagraphStyle.NORMAL) return false
        val block = element.block ?: return true
        // A line that starts to the left of its continuation is a line of verse.
        return !block.isCssTextLine && (block.firstLineIndentEm ?: 0f) >= 0f && block.align !in listOf(BlockAlign.CENTER, BlockAlign.END, BlockAlign.RIGHT) &&
            block.spaceBeforeEm <= ORDINARY_GAP_EM && block.spaceAfterEm <= ORDINARY_GAP_EM
    }

    /** [boxes] of [element] without the margins that the reader's own gap stands in for. */
    fun publisherBoxes(boxes: List<ReaderPublisherBox>, element: ContentElement, settings: ReaderSettings): List<ReaderPublisherBox> {
        if (!readerSpaces(element, settings)) return boxes
        val own = boxes.lastOrNull()?.takeIf { it.startsAtElement && it.endsAtElement } ?: return boxes
        val style = own.style
        val ordinary = style.marginTopEm <= ORDINARY_GAP_EM && style.marginBottomEm <= ORDINARY_GAP_EM &&
            style.backgroundColorArgb == null && style.borderTop == null && style.borderBottom == null
        if (!ordinary || style.marginTopEm == 0f && style.marginBottomEm == 0f) return boxes
        return boxes.dropLast(1) + own.copy(style = style.copy(marginTopEm = 0f, marginBottomEm = 0f))
    }

    /** The largest margin that still means "the next paragraph" and not a pause. */
    private const val ORDINARY_GAP_EM = 1.25f

    /** The pause that the book leaves before [element] with empty paragraphs, or null. It vanishes at the top of a page. */
    fun blankLinesBefore(element: ContentElement, settings: ReaderSettings): ContentElement.Spacer? {
        val lines = if (element is ContentElement.Image) element.blankLinesBefore else blockOf(element)?.blankLinesBefore ?: 0f
        return if (lines > 0f) ContentElement.Spacer(lines * settings.lineHeight) else null
    }

    /** Height of a deliberate blank line ([ContentElement.Spacer]). */
    fun spacerHeight(element: ContentElement.Spacer, fontSize: Float): Dp =
        if (element.heightEm == 0f) 0.dp else {
            (fontSize * (element.heightEm.takeIf { it.isFinite() } ?: 1f)
                .coerceIn(0.3f, 100f)).dp
        }

    /**
     * Color-less text style for an element; colors are applied at render time.
     * [isParagraphStart] controls the first-line indent of continued fragments.
     * [bookFonts] maps the book's embedded font families ("publisher's
     * formatting" mode picks fonts from it).
     */
    fun textStyle(
        element: ContentElement,
        settings: ReaderSettings,
        fontSize: Float,
        isParagraphStart: Boolean = true,
        bookFonts: Map<String, FontFamily> = emptyMap(),
        language: String? = null,
    ): TextStyle {
        val block = blockOf(element)
        val resolvedLanguage = LanguageTag.ofText(block?.language, language, element::anchorText)
        return buildTextStyle(
            element = element,
            block = block,
            settings = settings,
            fontSize = fontSize,
            isParagraphStart = isParagraphStart,
            bookFonts = bookFonts,
            resolvedLanguage = resolvedLanguage,
            baseFontFamily = null,
            platformStyle = if (settings.bookStyles) {
                PlatformTextStyle(includeFontPadding = false)
            } else null,
            lineHeightStyle = if (settings.bookStyles) {
                LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.None,
                )
            } else null,
            localeList = resolvedLanguage?.let { LocaleList(it) },
        )
    }

    internal fun buildTextStyle(
        element: ContentElement,
        block: BlockStyle?,
        settings: ReaderSettings,
        fontSize: Float,
        isParagraphStart: Boolean,
        bookFonts: Map<String, FontFamily>,
        resolvedLanguage: String?,
        baseFontFamily: FontFamily?,
        platformStyle: PlatformTextStyle?,
        lineHeightStyle: LineHeightStyle?,
        localeList: LocaleList?,
    ): TextStyle {
        val hyphenate = block?.hyphenates?.takeIf { settings.followsBook(BookChoice.HYPHENATION) } ?: settings.hyphenation
        val base = TextStyle(
            textMotion = LETTER_WIDTHS,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * settings.lineHeight).sp,
            // CSS line boxes include leading above the first and below the
            // last line. Compose's default Trim.Both removes it at each Text
            // boundary, squeezing zero-margin publisher paragraphs together.
            platformStyle = platformStyle,
            lineHeightStyle = lineHeightStyle,
            fontFamily = bookFamilyFor(block, settings, bookFonts, resolvedLanguage)
                ?: baseFontFamily
                ?: fontFamilyFor(settings.font, settings.customFontPath, settings.customFontAxes,
                    settings.customFontAuto, settings.customFontFamilyPaths),
            fontFeatureSettings = block?.fontFeatureSettings.takeIf { settings.bookStyles },
            hyphens = if (hyphenate) Hyphens.Auto else Hyphens.None,
            lineBreak = LineBreak.Paragraph,
            // The book's language picks the hyphenation patterns; without it
            // a Russian book on an en-US device never hyphenates at all.
            localeList = localeList,
            textDirection = when (block?.direction) {
                BookTextDirection.LTR -> TextDirection.Ltr
                BookTextDirection.RTL -> TextDirection.Rtl
                BookTextDirection.AUTO, null -> autoTextDirection(resolvedLanguage)
            },
        )
        val result = when (element) {
            is ContentElement.Paragraph -> paragraphStyle(
                element, settings, fontSize, isParagraphStart, base, resolvedLanguage,
            )

            is ContentElement.Heading -> headingStyle(element, settings, fontSize, base)

            else -> base
        }
        return applyTypography(result, settings, block?.fontTypography)
    }

    /** The book's own font for this block, when the toggle allows it. */
    private fun bookFamilyFor(
        block: BlockStyle?,
        settings: ReaderSettings,
        bookFonts: Map<String, FontFamily>,
        language: String?,
    ): FontFamily? {
        if (!settings.bookStyles) return null
        val name = block?.fontFamily ?: return null
        // A chosen font takes the place of the one for reading, not of handwriting or code.
        val left = if (settings.followsBook(BookChoice.FONT) || bookFonts is ReplacedBookFonts) bookFonts else ReplacedBookFonts(null)
        if (!left.decide(name)) return null
        bookFonts[name]?.let { return it }
        bundledFontFamilyForCss(name)?.let { return it }
        return genericFontFamilyForCss(name, LanguageTag.isEuropean(language), LanguageTag.isLatin(language))
    }

    /** Line height multiplier: the book's own (in publisher mode) or the user's. */
    private fun lineHeightMult(block: BlockStyle?, settings: ReaderSettings): Float =
        if (settings.followsBook(BookChoice.LINE_HEIGHT) && block?.lineHeightMult != null) {
            block.lineHeightMult
        } else {
            settings.lineHeight
        }

    /**
     * Stylesheets written for Latin books say `left` where they mean the normal side. In right-to-left text
     * that is obeyed only where the book also sets the direction itself.
     */
    private fun leftAlign(element: ContentElement): TextAlign =
        if (blockOf(element)?.direction == null && isRtl(element)) TextAlign.Start else TextAlign.Left

    private fun paragraphStyle(
        element: ContentElement.Paragraph,
        settings: ReaderSettings,
        fontSize: Float,
        isParagraphStart: Boolean,
        base: TextStyle,
        language: String?,
    ): TextStyle {
        val block = element.block
        val kind = element.style

        val scale = (block?.fontScale ?: 1f)
        val italic = block?.italic ?: (kind != ParagraphStyle.NORMAL)
        val bold = block?.bold ?: false

        val defaultAlign = when (kind) {
            ParagraphStyle.NORMAL ->
                if (settings.justify) TextAlign.Justify else TextAlign.Start

            else -> TextAlign.Start
        }
        // CENTER/END are structural (epigraphs, signatures) and always win;
        // START/JUSTIFY of body text only win in publisher mode — otherwise
        // the user's justification setting decides.
        val align = when (block?.align) {
            BlockAlign.CENTER -> TextAlign.Center
            BlockAlign.END -> TextAlign.End
            BlockAlign.START -> if (settings.followsBook(BookChoice.JUSTIFY)) TextAlign.Start else defaultAlign
            BlockAlign.JUSTIFY -> if (settings.followsBook(BookChoice.JUSTIFY)) TextAlign.Justify else defaultAlign
            BlockAlign.LEFT -> leftAlign(element)
            BlockAlign.RIGHT -> TextAlign.Right
            null -> defaultAlign
        }

        // First-line indent: the book's explicit wish wins; otherwise normal
        // paragraphs are indented, quotes/poems are not. Centered blocks are
        // never indented — the indent would visually skew them.
        val wantsIndent = when {
            align == TextAlign.Center || align == TextAlign.End -> false
            block?.firstLineIndent != null -> block.firstLineIndent == true
            else -> kind == ParagraphStyle.NORMAL
        }
        // Publisher mode uses the exact indent width the book asked for.
        val authoredIndentEm = block?.firstLineIndentEm.takeIf {
            settings.bookStyles || block?.isCssTextLine == true
        }
        val indentEm = if (authoredIndentEm != null) {
            authoredIndentEm.coerceIn(-8f, 8f)
        } else {
            LanguageTag.paragraphIndentEm(language)
        }

        return base.copy(
            fontSize = (fontSize * scale).sp,
            lineHeight = (fontSize * scale * lineHeightMult(block, settings)).sp,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            fontWeight = block?.fontWeight?.coerceIn(1, 1000)?.let(::FontWeight)
                ?: if (bold) FontWeight.Bold else block?.bold?.let { FontWeight.Normal },
            textAlign = align,
            textIndent = if (isParagraphStart &&
                (wantsIndent || authoredIndentEm != null && authoredIndentEm <= 0f &&
                    align != TextAlign.Center && align != TextAlign.End)
            ) {
                TextIndent(firstLine = (fontSize * indentEm).sp)
            } else {
                TextIndent.None
            },
        )
    }

    private fun headingStyle(
        element: ContentElement.Heading,
        settings: ReaderSettings,
        fontSize: Float,
        base: TextStyle,
    ): TextStyle {
        val block = element.block
        // null means the publisher did not size the heading. An explicit
        // 1em is meaningful and must override the semantic H1-H6 default.
        val scale = block?.fontScale ?: headingScale(element.level)
        val defaultAlign = if (HeadingDefaults.isOrnament(element.text)) {
            TextAlign.Center
        } else TextAlign.Start
        // Heading alignment belongs to the publication in both reading modes.
        val align = when (block?.align) {
            BlockAlign.CENTER -> TextAlign.Center
            BlockAlign.END -> TextAlign.End
            BlockAlign.START -> TextAlign.Start
            BlockAlign.JUSTIFY -> TextAlign.Justify
            BlockAlign.LEFT -> leftAlign(element)
            BlockAlign.RIGHT -> TextAlign.Right
            null -> defaultAlign
        }
        val lineMult = if (settings.bookStyles && block?.lineHeightMult != null) {
            block.lineHeightMult
        } else {
            1.25f
        }
        return base.copy(
            fontSize = (fontSize * scale).sp,
            lineHeight = (fontSize * scale * lineMult).sp,
            fontWeight = block?.fontWeight?.coerceIn(1, 1000)?.let(::FontWeight)
                ?: if (block?.bold == false) FontWeight.Normal else FontWeight.Bold,
            fontStyle = if (block?.italic == true) FontStyle.Italic else FontStyle.Normal,
            textAlign = align,
            hyphens = Hyphens.None,
        )
    }

    /**
     * Reader defaults for the complete HTML/ebook heading hierarchy.
     *
     * Keep every level distinct: EPUB/KF8 expose h1…h6 directly and FB2/MOBI
     * normalize their structural depth to the same range.  The values are
     * deliberately gentler than a browser's desktop UA stylesheet, because
     * the narrow reading column must remain usable at the user's maximum base
     * font size.  They still form a clear hierarchy around body text.
     */
    fun headingScale(level: Int): Float = HeadingDefaults.scale(level)

    /** Height of the divider line itself (padding is added separately). */
    val dividerHeight = 1.dp

    /** Inner padding of a table cell (all four sides). */
    val tableCellPadding = 6.dp

    /**
     * Style of a drop cap glyph (pseudo or explicit float) at an exact,
     * geometry-fitted size. Font padding is stripped so the glyph fills
     * its box instead of hanging above four shortened lines.
     */
    fun dropCapStyle(
        settings: ReaderSettings,
        capFontSizeSp: Float,
        cap: com.example.frogreader.data.model.FirstLetterStyle?,
        bookFonts: Map<String, FontFamily>,
        language: String?,
    ): TextStyle {
        val resolvedLanguage = cap?.language ?: language
        return applyTypography(TextStyle(
            textMotion = LETTER_WIDTHS,
            fontSize = capFontSizeSp.sp,
            lineHeight = capFontSizeSp.sp,
            fontFamily = if (settings.followsBook(BookChoice.FONT)) {
                cap?.fontFamily?.let { family ->
                    bookFonts[family] ?: bundledFontFamilyForCss(family)
                        ?: genericFontFamilyForCss(family, LanguageTag.isEuropean(resolvedLanguage), LanguageTag.isLatin(resolvedLanguage))
                }
            } else {
                null
            } ?: fontFamilyFor(settings.font, settings.customFontPath, settings.customFontAxes,
                    settings.customFontAuto, settings.customFontFamilyPaths),
            fontWeight = cap?.fontWeight?.coerceIn(1, 1000)?.let(::FontWeight)
                ?: when (cap?.bold) { true -> FontWeight.Bold; false -> FontWeight.Normal; null -> null },
            fontStyle = if (cap?.italic == true) FontStyle.Italic else FontStyle.Normal,
            fontFeatureSettings = cap?.fontFeatureSettings.takeIf { settings.bookStyles },
            localeList = resolvedLanguage?.let { LocaleList(it) },
            textDirection = when (cap?.direction) {
                BookTextDirection.LTR -> TextDirection.Ltr
                BookTextDirection.RTL -> TextDirection.Rtl
                BookTextDirection.AUTO, null -> autoTextDirection(resolvedLanguage)
            },
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.Both,
            ),
        ), settings, cap?.fontTypography)
    }

    /**
     * Text style of a table cell. Slightly smaller than body text, no
     * hyphenation (cells are narrow, hyphens would riddle them), [scale]
     * steps down when the columns don't fit. Pagination measures and the
     * renderer draws with the exact same style.
     */
    fun tableCellStyle(
        settings: ReaderSettings,
        fontSize: Float,
        scale: Float,
        header: Boolean,
        language: String?,
        tableBlock: BlockStyle? = null,
        cellBlock: BlockStyle? = null,
        bookFonts: Map<String, FontFamily> = emptyMap(),
        /** CSS horizontal text rows retain the body size rather than table defaults. */
        semanticFontScale: Float = 0.92f,
    ): TextStyle {
        // Table CSS belongs to the grid as a whole; cell AnnotatedString
        // spans then carry only their relative overrides (for example a td
        // at 80% inside a table at 150%).  Applying the table scale here is
        // essential because both pagination and rendering call this exact
        // function.  Previously Table.block affected only outer margins, so
        // publisher font-size/family/line-height silently vanished.
        val blockScale = cellBlock?.fontScale ?: tableBlock?.fontScale ?: 1f
        val resolvedSize = fontSize * semanticFontScale * scale * blockScale
        val publisherLineHeight = cellBlock?.lineHeightMult ?: tableBlock?.lineHeightMult
        val resolvedLineHeight = if (settings.bookStyles && publisherLineHeight != null) {
            publisherLineHeight
        } else {
            1.3f
        }
        val fontBlock = when {
            cellBlock?.fontFamily != null -> cellBlock
            else -> tableBlock
        }
        val resolvedWeight = cellBlock?.fontWeight ?: tableBlock?.fontWeight
        val resolvedBold = cellBlock?.bold ?: tableBlock?.bold
        val resolvedItalic = cellBlock?.italic ?: tableBlock?.italic
        val resolvedLanguage = cellBlock?.language ?: tableBlock?.language ?: language
        val resolvedDirection = cellBlock?.direction ?: tableBlock?.direction
        return applyTypography(TextStyle(
            textMotion = LETTER_WIDTHS,
            fontSize = resolvedSize.sp,
            lineHeight = (resolvedSize * resolvedLineHeight).sp,
            fontFamily = bookFamilyFor(fontBlock, settings, bookFonts, resolvedLanguage)
                ?: fontFamilyFor(settings.font, settings.customFontPath, settings.customFontAxes,
                    settings.customFontAuto, settings.customFontFamilyPaths),
            fontFeatureSettings = (cellBlock?.fontFeatureSettings ?: tableBlock?.fontFeatureSettings)
                .takeIf { settings.bookStyles },
            fontWeight = when {
                resolvedWeight != null -> FontWeight(resolvedWeight.coerceIn(1, 1000))
                resolvedBold == true -> FontWeight.Bold
                resolvedBold == false -> FontWeight.Normal
                header -> FontWeight.Bold
                else -> null
            },
            fontStyle = when (resolvedItalic) {
                true -> FontStyle.Italic
                false -> FontStyle.Normal
                null -> FontStyle.Normal
            },
            hyphens = Hyphens.None,
            lineBreak = LineBreak.Paragraph,
            localeList = resolvedLanguage?.let { LocaleList(it) },
            textDirection = when (resolvedDirection) {
                BookTextDirection.LTR -> TextDirection.Ltr
                BookTextDirection.RTL -> TextDirection.Rtl
                BookTextDirection.AUTO, null -> autoTextDirection(resolvedLanguage)
            },
        ), settings, cellBlock?.fontTypography ?: tableBlock?.fontTypography)
    }

    /** Reader preferences supply defaults; authored properties win in publisher mode. */
    private fun applyTypography(style: TextStyle, settings: ReaderSettings, authored: FontTypography?): TextStyle {
        val family = style.fontFamily ?: return style
        val css = authored.takeIf { settings.followsBook(BookChoice.FONT) }
        val request = FontTypography(
            variationAxes = css?.variationAxes,
            stretchPercent = css?.stretchPercent,
            opticalSizing = css?.opticalSizing,
        )
        return style.copy(fontFamily = resolveFontTypography(family, style.fontSize.value, request))
    }

    private fun autoTextDirection(language: String?): TextDirection =
        if (LanguageTag.isRtl(language)) TextDirection.ContentOrRtl else TextDirection.ContentOrLtr
}

/**
 * Per-pagination-pass cache for [ReaderMetrics.textStyle].
 *
 * Precomputes the base user [FontFamily] and static publisher style objects
 * once per pass, caches [LocaleList] per language tag, and memoizes resolved
 * [TextStyle] instances. Always produces a [TextStyle] equal (`==`) to
 * [ReaderMetrics.textStyle].
 */
internal class ReaderTextStyleCache(
    private val settings: ReaderSettings,
    private val bookFonts: Map<String, FontFamily> = emptyMap(),
    private val defaultLanguage: String? = null,
) {
    private data class StyleKey(
        val block: BlockStyle?,
        val language: String?,
        val paragraphStyle: ParagraphStyle?,
        val headingLevel: Int,
        val isOrnament: Boolean,
        val isParagraphStart: Boolean,
        val fontSizeBits: Int,
    )

    private val baseFontFamily: FontFamily = fontFamilyFor(
        settings.font,
        settings.customFontPath,
        settings.customFontAxes,
        settings.customFontAuto,
        settings.customFontFamilyPaths,
    )
    private val platformStyle: PlatformTextStyle? = if (settings.bookStyles) {
        PlatformTextStyle(includeFontPadding = false)
    } else null
    private val lineHeightStyle: LineHeightStyle? = if (settings.bookStyles) {
        LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        )
    } else null
    private val localeCache = HashMap<String, LocaleList>()
    private val styleCache = HashMap<StyleKey, TextStyle>()

    // Fast path for consecutive identical blocks (zero allocations on hit).
    private var lastBlock: BlockStyle? = null
    private var lastLanguage: String? = null
    private var lastParagraphStyle: ParagraphStyle? = null
    private var lastHeadingLevel: Int = -1
    private var lastOrnament: Boolean = false
    private var lastParagraphStart: Boolean = false
    private var lastFontSizeBits: Int = 0
    private var lastStyle: TextStyle? = null

    fun textStyle(
        element: ContentElement,
        fontSize: Float,
        isParagraphStart: Boolean = true,
    ): TextStyle {
        val block = ReaderMetrics.blockOf(element)
        val paragraphStyle: ParagraphStyle?
        val headingLevel: Int
        val isOrnament: Boolean
        val effectiveParagraphStart: Boolean
        when (element) {
            is ContentElement.Paragraph -> {
                paragraphStyle = element.style
                headingLevel = 0
                isOrnament = false
                effectiveParagraphStart = isParagraphStart
            }
            is ContentElement.Heading -> {
                paragraphStyle = null
                headingLevel = element.level.coerceIn(1, 6)
                isOrnament = block?.align == null && HeadingDefaults.isOrnament(element.text)
                effectiveParagraphStart = false
            }
            else -> {
                paragraphStyle = null
                headingLevel = 0
                isOrnament = false
                effectiveParagraphStart = false
            }
        }
        val fontSizeBits = fontSize.toBits()
        val resolvedLanguage = LanguageTag.ofText(block?.language, defaultLanguage, element::anchorText)
        val recent = lastStyle
        if (recent != null &&
            lastBlock === block &&
            lastLanguage == resolvedLanguage &&
            lastParagraphStyle == paragraphStyle &&
            lastHeadingLevel == headingLevel &&
            lastOrnament == isOrnament &&
            lastParagraphStart == effectiveParagraphStart &&
            lastFontSizeBits == fontSizeBits
        ) {
            return recent
        }
        val key = StyleKey(
            block = block,
            language = resolvedLanguage,
            paragraphStyle = paragraphStyle,
            headingLevel = headingLevel,
            isOrnament = isOrnament,
            isParagraphStart = effectiveParagraphStart,
            fontSizeBits = fontSizeBits,
        )
        val resolved = styleCache[key] ?: run {
            val localeList = resolvedLanguage?.let { tag ->
                localeCache.getOrPut(tag) { LocaleList(tag) }
            }
            ReaderMetrics.buildTextStyle(
                element = element,
                block = block,
                settings = settings,
                fontSize = fontSize,
                isParagraphStart = isParagraphStart,
                bookFonts = bookFonts,
                resolvedLanguage = resolvedLanguage,
                baseFontFamily = baseFontFamily,
                platformStyle = platformStyle,
                lineHeightStyle = lineHeightStyle,
                localeList = localeList,
            ).also { styleCache[key] = it }
        }
        lastBlock = block
        lastLanguage = resolvedLanguage
        lastParagraphStyle = paragraphStyle
        lastHeadingLevel = headingLevel
        lastOrnament = isOrnament
        lastParagraphStart = effectiveParagraphStart
        lastFontSizeBits = fontSizeBits
        lastStyle = resolved
        return resolved
    }
}
