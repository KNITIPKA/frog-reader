package com.example.frogreader.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_METADATA_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_NOTE_COUNT_KEY
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.MarkdownBundleInventory
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.librarySurface

private val previewBundleBook = Book(
    id = "md-bundle-preview",
    title = "Frog-Markdown-Test",
    format = BookFormat.MD,
    fileName = "frog-markdown-test.mdzip",
    addedAtMillis = 1_700_000_000_000L,
    lastOpenedAtMillis = 1_700_000_100_000L,
    progress = ReadingProgress(
        chapterIndex = 1,
        elementIndex = 42,
        fraction = 0.64f,
        pagesLeftInChapter = 4,
    ),
    additionalMetadata = mapOf(
        MARKDOWN_BUNDLE_METADATA_KEY to "1",
        MARKDOWN_BUNDLE_NOTE_COUNT_KEY to "2",
    ),
)

private val previewBundleSummary = MarkdownBundleSummary(
    noteCount = 2,
    otherFileCount = 15,
)

private val previewLargeVaultSummary = MarkdownBundleSummary(
    noteCount = 839,
    otherFileCount = 14,
)

private val previewNotesOnlySummary = MarkdownBundleSummary(
    noteCount = 3,
    otherFileCount = 0,
)

private val previewBundleInventory = MarkdownBundleInventory(
    notes = listOf(
        "Frog-Markdown-Test/Companion Note.md",
        "Frog-Markdown-Test/Obsidian-Parity-Test.md",
    ),
    files = listOf(
        MarkdownBundleFileEntry("Frog-Markdown-Test/Companion Note.md", 2_480, MarkdownBundleFileKind.NOTE),
        MarkdownBundleFileEntry("Frog-Markdown-Test/Obsidian-Parity-Test.md", 28_600, MarkdownBundleFileKind.NOTE),
        MarkdownBundleFileEntry("Frog-Markdown-Test/assets/architecture.png", 184_000, MarkdownBundleFileKind.IMAGE),
        MarkdownBundleFileEntry("Frog-Markdown-Test/assets/reference.pdf", 1_450_000, MarkdownBundleFileKind.PDF),
        MarkdownBundleFileEntry("Frog-Markdown-Test/assets/voice-memo.m4a", 620_000, MarkdownBundleFileKind.AUDIO),
        MarkdownBundleFileEntry("Frog-Markdown-Test/roadmap.canvas", 8_192, MarkdownBundleFileKind.CANVAS),
    ),
)

@Composable
private fun MarkdownBundleLibrarySpecimen(theme: AppTheme) {
    FrogReaderTheme(theme) {
        val scheme = MaterialTheme.colorScheme
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VaultGridTile(
                    id = "Frog-Markdown-Test",
                    title = "Frog-Markdown-Test",
                    summary = previewBundleSummary,
                    columns = 3,
                    selecting = false,
                    selected = false,
                    onClick = {},
                    onLongClick = {},
                    modifier = Modifier.weight(1f),
                    origin = MarkdownBundleOrigin.MDZIP,
                )
                VaultGridTile(
                    id = "Notebook",
                    title = "Notebook",
                    summary = previewLargeVaultSummary,
                    columns = 3,
                    selecting = false,
                    selected = false,
                    onClick = {},
                    onLongClick = {},
                    modifier = Modifier.weight(1f),
                    origin = MarkdownBundleOrigin.VAULT,
                )
                VaultGridTile(
                    id = "Quick Notes",
                    title = "Quick Notes",
                    summary = previewNotesOnlySummary,
                    columns = 3,
                    selecting = true,
                    selected = true,
                    onClick = {},
                    onLongClick = {},
                    modifier = Modifier.weight(1f),
                    origin = MarkdownBundleOrigin.BUNDLE,
                )
            }

            VaultListRow(
                id = "Frog-Markdown-Test",
                title = "Frog-Markdown-Test",
                summary = previewBundleSummary,
                compact = false,
                shape = libraryRowShape(true, true),
                color = MaterialTheme.colorScheme.librarySurface,
                selecting = false,
                selected = false,
                onClick = {},
                onLongClick = {},
                origin = MarkdownBundleOrigin.MDZIP,
            )

            VaultListRow(
                id = "Notebook",
                title = "Notebook",
                summary = previewLargeVaultSummary,
                compact = false,
                shape = libraryRowShape(true, true),
                color = MaterialTheme.colorScheme.librarySurface,
                selecting = false,
                selected = false,
                onClick = {},
                onLongClick = {},
                origin = MarkdownBundleOrigin.VAULT,
            )

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun MarkdownBundlePanelSpecimen(theme: AppTheme, initialFolder: String? = null) {
    FrogReaderTheme(theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            MarkdownBundleFolder(
                book = previewBundleBook,
                inventory = previewBundleInventory,
                failed = false,
                expanded = true,
                startExpanded = true,
                onOpenNote = {},
                onBundleMenu = {},
                onDismiss = {},
                initialFolder = initialFolder,
            )
        }
    }
}

@Preview(name = "MD Bundle · Library / Light", widthDp = 393, heightDp = 760)
@Composable fun MarkdownBundleLibraryLight() = MarkdownBundleLibrarySpecimen(AppTheme.WHITE)

@Preview(name = "MD Bundle · Library / Beige", widthDp = 360, heightDp = 760)
@Composable fun MarkdownBundleLibraryBeige() = MarkdownBundleLibrarySpecimen(AppTheme.SEPIA)

@Preview(name = "MD Bundle · Library / Dusk", widthDp = 393, heightDp = 760)
@Composable fun MarkdownBundleLibraryDusk() = MarkdownBundleLibrarySpecimen(AppTheme.DUSK)

@Preview(name = "MD Bundle · Library / Midnight", widthDp = 393, heightDp = 760)
@Composable fun MarkdownBundleLibraryMidnight() = MarkdownBundleLibrarySpecimen(AppTheme.OLED)

@Preview(name = "MD Bundle · Library / Beige narrow large text", widthDp = 320, heightDp = 820, fontScale = 1.4f)
@Composable fun MarkdownBundleLibraryBeigeLargeText() = MarkdownBundleLibrarySpecimen(AppTheme.SEPIA)

@Preview(name = "MD Bundle · Panel / Light", widthDp = 393, heightDp = 720)
@Composable fun MarkdownBundlePanelLight() = MarkdownBundlePanelSpecimen(AppTheme.WHITE)

@Preview(name = "MD Bundle · Panel / Beige", widthDp = 360, heightDp = 720)
@Composable fun MarkdownBundlePanelBeige() = MarkdownBundlePanelSpecimen(AppTheme.SEPIA)

@Preview(name = "MD Bundle · Panel / Dusk", widthDp = 393, heightDp = 720)
@Composable fun MarkdownBundlePanelDusk() = MarkdownBundlePanelSpecimen(AppTheme.DUSK)

@Preview(name = "MD Bundle · Panel / Midnight", widthDp = 393, heightDp = 720)
@Composable fun MarkdownBundlePanelMidnight() = MarkdownBundlePanelSpecimen(AppTheme.OLED)

@Preview(name = "MD Bundle · Panel assets / Dusk", widthDp = 393, heightDp = 640)
@Composable fun MarkdownBundlePanelAssetsDusk() =
    MarkdownBundlePanelSpecimen(AppTheme.DUSK, initialFolder = "Frog-Markdown-Test/assets")

@Composable
private fun MarkdownBundleInfoSpecimen(theme: AppTheme) {
    FrogReaderTheme(theme) {
        BookInfoContent(
            state = BookInfoState(
                book = previewBundleBook,
                loading = false,
                fileLoading = false,
                fileAvailable = true,
                bundleInventory = previewBundleInventory,
                sizeBytes = 68_608L,
            ),
            onBack = {},
            onEdit = {},
            onRename = {},
            onShare = {},
            onOpenBook = {},
            onOpenMarkdownNote = {},
        )
    }
}

@Preview(name = "MD Bundle · Info / Light", widthDp = 393, heightDp = 880)
@Composable fun MarkdownBundleInfoLight() = MarkdownBundleInfoSpecimen(AppTheme.WHITE)

@Preview(name = "MD Bundle · Info / Beige", widthDp = 360, heightDp = 880)
@Composable fun MarkdownBundleInfoBeige() = MarkdownBundleInfoSpecimen(AppTheme.SEPIA)

@Preview(name = "MD Bundle · Info / Dusk", widthDp = 393, heightDp = 880)
@Composable fun MarkdownBundleInfoDusk() = MarkdownBundleInfoSpecimen(AppTheme.DUSK)

@Preview(name = "MD Bundle · Info / Midnight", widthDp = 393, heightDp = 880)
@Composable fun MarkdownBundleInfoMidnight() = MarkdownBundleInfoSpecimen(AppTheme.OLED)
