package com.example.frogreader.ui.library

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Surface
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.sheetRowShape
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.profile.ReadingLogChoice
import com.example.frogreader.ui.theme.cardSurface

/** Whether the folder is added as one vault or as separate files. */
@Composable
internal fun ScanImportModeSelector(
    isVault: Boolean,
    selectedMode: ScanImportMode,
    enabled: Boolean,
    onSelect: (ScanImportMode) -> Unit,
    modifier: Modifier = Modifier,
) = ReadingLogChoice(
    labels = listOf(
        stringResource(if (isVault) R.string.markdown_vault_format_label else R.string.markdown_bundle_format_label),
        stringResource(R.string.scan_mode_files_title),
    ),
    selected = if (selectedMode == ScanImportMode.COLLECTION) 0 else 1,
    enabled = enabled,
    onSelect = { onSelect(if (it == 0) ScanImportMode.COLLECTION else ScanImportMode.SEPARATE_FILES) },
    modifier = modifier,
    icons = listOf(R.drawable.ic_fr_folders, R.drawable.ic_fr_book_open),
    track = MaterialTheme.colorScheme.cardSurface,
)

@Composable
internal fun ScanCollectionBody(
    state: ScanFolderState,
    folderName: String,
    companionRows: List<ScanRow>,
    enabled: Boolean,
    onSelectMode: (ScanImportMode) -> Unit,
    onToggleCollection: () -> Unit,
    onToggleIncludePdfs: () -> Unit,
    onToggleRow: (String) -> Unit,
    onSelectAllCompanions: (Boolean) -> Unit,
    onRetry: (String) -> Unit,
) {
    val summary = state.rootSummary
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item(key = "mode") {
            ScanImportModeSelector(state.rootIsObsidianVault, state.importMode, enabled, onSelectMode, Modifier.padding(bottom = 11.dp))
        }
        item(key = "vault") { FoundVault(state, folderName, enabled, onToggleCollection, onToggleIncludePdfs) }
        if (summary != null && summary.oversizedCount > 0) item(key = "oversized") {
            Row(moving().fillMaxWidth().padding(horizontal = 3.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(frogIcon(R.drawable.ic_fr_info), null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(pluralStringResource(R.plurals.scan_oversized_skipped, summary.oversizedCount, summary.oversizedCount),
                    fontSize = 13.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (companionRows.isNotEmpty()) {
            item(key = "books") {
                Column(moving().padding(start = 3.dp, top = 8.dp, bottom = 7.dp)) {
                    ScanHeading(stringResource(R.string.scan_companion_books_section), companionRows, enabled, onSelectAll = onSelectAllCompanions)
                    Text(stringResource(R.string.scan_companion_books_hint), fontSize = 13.sp, lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            itemsIndexed(companionRows, key = { _, row -> row.id }, contentType = { _, _ -> "row" }) { index, row ->
                ScanRowCard(row, index == 0, index == companionRows.lastIndex, enabled, { onToggleRow(row.id) }, { onRetry(row.id) }, moving())
            }
        }
    }
}

/** The vault the picked folder makes: its cover, what is in it, and whether its PDFs come along. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FoundVault(state: ScanFolderState, folderName: String, enabled: Boolean, onToggle: () -> Unit, onTogglePdfs: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val summary = state.rootSummary
    val origin = state.rootCollectionOrigin
    val withPdfs = state.includePdfsInCollection
    val files = if (summary == null) 0 else if (withPdfs) summary.totalAttachmentCount else summary.otherAttachmentCount
    val pdfs = (summary?.pdfCount ?: 0) > 0
    Column {
        FoundPart(first = true, last = !pdfs, enabled = enabled && summary != null, onClick = onToggle) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(56.dp, 84.dp).clip(RoundedCornerShape(9.dp))) {
                    VaultCover(summary?.let { MarkdownBundleSummary(it.noteCount, files) }, origin)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(folderName, fontSize = 18.sp, lineHeight = 22.sp, letterSpacing = (-.3).sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (summary != null) {
                        val bytes = if (withPdfs) summary.totalBytes else summary.totalBytesWithoutPdfs
                        Text(listOfNotNull(vaultFacts(origin, summary.noteCount, files), formatFileSize(bytes).takeIf { bytes > 0L }).joinToString(" · "),
                            fontSize = 13.sp, lineHeight = 17.sp, color = scheme.onSurfaceVariant)
                    } else if (state.scanning) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LoadingIndicator(Modifier.size(16.dp))
                        Text(stringResource(R.string.scan_state_reading), fontSize = 13.sp, lineHeight = 17.sp, color = scheme.onSurfaceVariant)
                    }
                    if (state.collectionExistingBookId != null) Text(stringResource(R.string.scan_collection_already_added), fontSize = 13.sp,
                        lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary)
                }
                SelectionCheck(selected = state.collectionSelected, enabled = enabled && summary != null)
            }
            Text(stringResource(if (origin == MarkdownBundleOrigin.VAULT) R.string.scan_collection_vault_hint else R.string.scan_collection_bundle_hint),
                Modifier.padding(top = 12.dp), fontSize = 13.sp, lineHeight = 18.sp, color = scheme.onSurfaceVariant)
            val error = state.collectionError?.takeIf { it.isNotBlank() }
            Unfolding(error != null, 8.dp) {
                Text(rememberLast(error).orEmpty(), fontSize = 13.sp, lineHeight = 18.sp, color = scheme.error)
            }
        }
        Unfolding(pdfs, 3.dp) {
            val count = rememberLast(summary?.pdfCount?.takeIf { it > 0 }) ?: 0
            FoundPart(first = false, last = true, enabled = enabled, onClick = onTogglePdfs) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(pluralStringResource(R.plurals.scan_include_pdfs_title, count, count), fontSize = 15.sp, lineHeight = 19.sp,
                            letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.scan_include_pdfs_hint), fontSize = 13.sp, lineHeight = 17.sp, color = scheme.onSurfaceVariant)
                    }
                    SelectionCheck(selected = withPdfs, enabled = enabled)
                }
            }
        }
    }
}

@Composable
private fun FoundPart(first: Boolean, last: Boolean, enabled: Boolean, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val press = remember { MutableInteractionSource() }
    Surface(onClick, Modifier.fillMaxWidth().pressScale(press, 2.dp), enabled, sheetRowShape(first, last),
        MaterialTheme.colorScheme.cardSurface, MaterialTheme.colorScheme.onSurface, interactionSource = press) {
        Column(Modifier.padding(14.dp), content = content)
    }
}
