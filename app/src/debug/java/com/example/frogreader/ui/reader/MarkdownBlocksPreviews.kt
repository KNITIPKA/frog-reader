package com.example.frogreader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.MARKDOWN_SYNTAX_TAG
import com.example.frogreader.data.model.MarkdownBoxKind
import com.example.frogreader.data.model.MarkdownBoxMeta
import com.example.frogreader.data.model.MarkdownPropertyEntry
import com.example.frogreader.data.model.PublisherBoxSpan
import com.example.frogreader.data.model.TableCell
import com.example.frogreader.data.model.TableRow
import com.example.frogreader.ui.theme.FrogReaderTheme

private data class MarkdownPreviewFixture(
    val elements: List<ContentElement>,
    val boxesByElement: List<List<ReaderPublisherBox>>,
)

private fun buildMarkdownBlocksFixture(): MarkdownPreviewFixture {
    val codeLine1 = "fun greet(reader: String): String {"
    val codeLine2 = "    // Keep Stage 2 previews crisp"
    val codeLine3 = "    return \"Hello, \$reader\""
    val codeLine4 = "}"
    val rawCode = listOf(codeLine1, codeLine2, codeLine3, codeLine4).joinToString("\n")

    val highlightedLine1 = buildAnnotatedString {
        append(codeLine1)
        addStringAnnotation(MARKDOWN_SYNTAX_TAG, "keyword", 0, 3)
        addStringAnnotation(MARKDOWN_SYNTAX_TAG, "function", 4, 9)
        addStringAnnotation(MARKDOWN_SYNTAX_TAG, "type", 18, 24)
        addStringAnnotation(MARKDOWN_SYNTAX_TAG, "type", 27, 33)
    }
    val highlightedLine2 = buildAnnotatedString {
        append(codeLine2)
        addStringAnnotation(MARKDOWN_SYNTAX_TAG, "comment", 4, codeLine2.length)
    }
    val highlightedLine3 = buildAnnotatedString {
        append(codeLine3)
        addStringAnnotation(MARKDOWN_SYNTAX_TAG, "keyword", 4, 10)
        addStringAnnotation(MARKDOWN_SYNTAX_TAG, "string", 11, codeLine3.length)
    }
    val highlightedLine4 = AnnotatedString(codeLine4)

    val elements = listOf(
        // 0: Properties card anchor
        ContentElement.Paragraph(AnnotatedString("Properties")),
        // 1: Expanded callout (note)
        ContentElement.Paragraph(AnnotatedString("Callout body with concise guidance for Stage 2 rendering.")),
        // 2: Folded callout (question)
        ContentElement.Paragraph(AnnotatedString("Hidden answer inside folded [!question]- callout.")),
        // 3..5: 3-level nested callouts (info -> tip -> warning)
        ContentElement.Paragraph(AnnotatedString("Level 1 outer [!info] callout.")),
        ContentElement.Paragraph(AnnotatedString("Level 2 nested [!tip] callout.")),
        ContentElement.Paragraph(AnnotatedString("Level 3 deepest [!warning] callout.")),
        // 6: <details> folded
        ContentElement.Paragraph(AnnotatedString("Hidden body inside folded <details>.")),
        // 7: <details open> expanded
        ContentElement.Paragraph(AnnotatedString("Visible body inside <details open>.")),
        // 8..11: Kotlin CODE_BLOCK
        ContentElement.Paragraph(highlightedLine1),
        ContentElement.Paragraph(highlightedLine2),
        ContentElement.Paragraph(highlightedLine3),
        ContentElement.Paragraph(highlightedLine4),
        // 12: Wide scrollable table
        ContentElement.Table(
            rows = listOf(
                TableRow(
                    isHeader = true,
                    cells = listOf(
                        TableCell(AnnotatedString("Feature"), header = true),
                        TableCell(AnnotatedString("Syntax"), header = true),
                        TableCell(AnnotatedString("Collapsible"), header = true),
                        TableCell(AnnotatedString("Nesting"), header = true),
                        TableCell(AnnotatedString("Theme"), header = true),
                        TableCell(AnnotatedString("Notes"), header = true),
                    ),
                ),
                TableRow(
                    isHeader = false,
                    cells = listOf(
                        TableCell(AnnotatedString("Callouts")),
                        TableCell(AnnotatedString("> [!note]+")),
                        TableCell(AnnotatedString("Yes")),
                        TableCell(AnnotatedString("3+ levels")),
                        TableCell(AnnotatedString("Semantic")),
                        TableCell(AnnotatedString("Formatted title & icon")),
                    ),
                ),
                TableRow(
                    isHeader = false,
                    cells = listOf(
                        TableCell(AnnotatedString("Code Block")),
                        TableCell(AnnotatedString("```kotlin")),
                        TableCell(AnnotatedString("No")),
                        TableCell(AnnotatedString("Flat")),
                        TableCell(AnnotatedString("Syntax")),
                        TableCell(AnnotatedString("Copy button & scroll")),
                    ),
                ),
            ),
            allowHorizontalScroll = true,
        ),
    )

    val spans = listOf(
        PublisherBoxSpan(
            id = "md-props",
            startElement = 0,
            endElementExclusive = 1,
            boxMeta = MarkdownBoxMeta(
                kind = MarkdownBoxKind.PROPERTIES,
                collapsible = true,
                defaultFolded = false,
                properties = listOf(
                    MarkdownPropertyEntry("status", "in-progress"),
                    MarkdownPropertyEntry("tags", "markdown, stage-2", valueType = "list"),
                    MarkdownPropertyEntry("rating", "5", valueType = "number"),
                ),
            ),
        ),
        PublisherBoxSpan(
            id = "md-callout-note",
            startElement = 1,
            endElementExclusive = 2,
            boxMeta = MarkdownBoxMeta(
                kind = MarkdownBoxKind.CALLOUT,
                calloutType = "note",
                title = buildAnnotatedString {
                    append("Formatted ")
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append("Note")
                    pop()
                    append(" Callout")
                },
                collapsible = true,
                defaultFolded = false,
            ),
        ),
        PublisherBoxSpan(
            id = "md-callout-folded",
            startElement = 2,
            endElementExclusive = 3,
            boxMeta = MarkdownBoxMeta(
                kind = MarkdownBoxKind.CALLOUT,
                calloutType = "question",
                title = AnnotatedString("Folded by default [!question]-"),
                collapsible = true,
                defaultFolded = true,
            ),
        ),
        PublisherBoxSpan(
            id = "md-callout-l1",
            startElement = 3,
            endElementExclusive = 6,
            boxMeta = MarkdownBoxMeta(
                kind = MarkdownBoxKind.CALLOUT,
                calloutType = "info",
                title = AnnotatedString("Outer Info"),
            ),
        ),
        PublisherBoxSpan(
            id = "md-callout-l2",
            parentId = "md-callout-l1",
            startElement = 4,
            endElementExclusive = 6,
            boxMeta = MarkdownBoxMeta(
                kind = MarkdownBoxKind.CALLOUT,
                calloutType = "tip",
                title = AnnotatedString("Middle Tip"),
            ),
        ),
        PublisherBoxSpan(
            id = "md-callout-l3",
            parentId = "md-callout-l2",
            startElement = 5,
            endElementExclusive = 6,
            boxMeta = MarkdownBoxMeta(
                kind = MarkdownBoxKind.CALLOUT,
                calloutType = "warning",
                title = AnnotatedString("Inner Warning"),
            ),
        ),
        PublisherBoxSpan(
            id = "md-details-folded",
            startElement = 6,
            endElementExclusive = 7,
            boxMeta = MarkdownBoxMeta(
                kind = MarkdownBoxKind.DETAILS,
                title = AnnotatedString("HTML details (folded)"),
                collapsible = true,
                defaultFolded = true,
            ),
        ),
        PublisherBoxSpan(
            id = "md-details-open",
            startElement = 7,
            endElementExclusive = 8,
            boxMeta = MarkdownBoxMeta(
                kind = MarkdownBoxKind.DETAILS,
                title = AnnotatedString("HTML details open"),
                collapsible = true,
                defaultFolded = false,
            ),
        ),
        PublisherBoxSpan(
            id = "md-code-kotlin",
            startElement = 8,
            endElementExclusive = 12,
            boxMeta = MarkdownBoxMeta(
                kind = MarkdownBoxKind.CODE_BLOCK,
                codeLanguage = "kotlin",
                rawCopyText = rawCode,
            ),
        ),
    )

    val planned = planPublisherChapter(elements, spans)
    return MarkdownPreviewFixture(elements = elements, boxesByElement = planned.boxesByElement)
}

@Composable
private fun MarkdownBlocksPreviewSurface(theme: AppTheme) {
    val fixture = remember { buildMarkdownBlocksFixture() }
    val settings = remember { ReaderSettings(bookStyles = true, fontSizeSp = 16f, lineHeight = 1.35f) }
    var toggledCollapsibleIds by remember { mutableStateOf(emptySet<String>()) }
    val onToggleCollapsible: (String, Int) -> Unit = { boxId, _ ->
        toggledCollapsibleIds = if (boxId in toggledCollapsibleIds) {
            toggledCollapsibleIds - boxId
        } else {
            toggledCollapsibleIds + boxId
        }
    }

    FrogReaderTheme(theme) {
        val colors = readerColors(theme)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background),
        ) {
            val contentWidth = maxWidth - ReaderMetrics.horizontalPadding(settings.pageMargins) * 2
            val viewportHeight = maxHeight
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
            ) {
                fixture.elements.forEachIndexed { index, element ->
                    val boxes = fixture.boxesByElement[index]
                    if (!boxes.isHiddenByMarkdownCollapsible(
                            toggledCollapsibleIds = toggledCollapsibleIds,
                            showMarkdownProperties = settings.showMarkdownProperties,
                        )
                    ) {
                        RenderPart(
                            element = element,
                            textOverride = null,
                            isParagraphStart = true,
                            imageHeightPx = null,
                            settings = settings,
                            appSettings = AppSettings(theme = theme),
                            fontSize = settings.fontSizeSp,
                            colors = colors,
                            contentWidth = contentWidth,
                            viewportHeight = viewportHeight,
                            language = "en-US",
                            itemIndex = index,
                            publisherBoxes = boxes,
                            toggledCollapsibleIds = toggledCollapsibleIds,
                            onToggleCollapsible = onToggleCollapsible,
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "Markdown Blocks · Light", widthDp = 393, heightDp = 1200)
@Composable
private fun MarkdownBlocksLightPreview() = MarkdownBlocksPreviewSurface(AppTheme.WHITE)

@Preview(name = "Markdown Blocks · Beige", widthDp = 393, heightDp = 1200)
@Composable
private fun MarkdownBlocksBeigePreview() = MarkdownBlocksPreviewSurface(AppTheme.SEPIA)

@Preview(name = "Markdown Blocks · Midnight", widthDp = 393, heightDp = 1200)
@Composable
private fun MarkdownBlocksMidnightPreview() = MarkdownBlocksPreviewSurface(AppTheme.OLED)

@Preview(name = "Markdown Blocks · Narrow 360dp Beige", widthDp = 360, heightDp = 1280)
@Composable
private fun MarkdownBlocksNarrowBeigePreview() = MarkdownBlocksPreviewSurface(AppTheme.SEPIA)

@Preview(name = "Markdown Blocks · Large Text 1.3x Light", widthDp = 360, heightDp = 1500, fontScale = 1.3f)
@Composable
private fun MarkdownBlocksLargeTextPreview() = MarkdownBlocksPreviewSurface(AppTheme.WHITE)
