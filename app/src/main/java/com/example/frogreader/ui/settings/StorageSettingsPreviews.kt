package com.example.frogreader.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.StorageBreakdown
import com.example.frogreader.data.StorageOptimizationOpportunity
import com.example.frogreader.data.StorageSnapshot
import com.example.frogreader.ui.theme.FrogReaderTheme

private val PopulatedStorageState = StorageUiState(
    snapshot = StorageSnapshot(
        breakdown = StorageBreakdown(
            booksBytes = 186_400_000L,
            booksCount = 42,
            coversBytes = 19_200_000L,
            coversCount = 40,
            fontsBytes = 8_600_000L,
            fontsCount = 3,
            readerCacheBytes = 44_100_000L,
            databaseBytes = 2_400_000L,
        ),
        optimization = StorageOptimizationOpportunity(
            plainFb2Count = 4,
            plainFb2Bytes = 24_800_000L,
            oversizedCoverCount = 11,
            oversizedCoverBytes = 9_300_000L,
        ),
    ),
)

private val CleanOptimizedStorageState = StorageUiState(
    snapshot = StorageSnapshot(
        breakdown = StorageBreakdown(
            booksBytes = 128_000_000L,
            booksCount = 36,
            coversBytes = 4_800_000L,
            coversCount = 36,
            fontsBytes = 0L,
            fontsCount = 0,
            readerCacheBytes = 0L,
            databaseBytes = 1_900_000L,
        ),
        optimization = StorageOptimizationOpportunity(),
    ),
)

private val OptimizingInProgressState = PopulatedStorageState.copy(
    activeOperation = StorageOperation.Optimizing(done = 6, total = 15),
)

@Preview(name = "Storage · Light · populated", widthDp = 393, heightDp = 920, showSystemUi = true)
@Composable
private fun StorageLightPopulatedPreview() {
    StoragePreviewHost(AppTheme.WHITE, PopulatedStorageState)
}

@Preview(name = "Storage · Beige · populated", widthDp = 393, heightDp = 920, showSystemUi = true)
@Composable
private fun StorageBeigePopulatedPreview() {
    StoragePreviewHost(AppTheme.SEPIA, PopulatedStorageState)
}

@Preview(name = "Storage · Midnight · populated", widthDp = 393, heightDp = 920, showSystemUi = true)
@Composable
private fun StorageMidnightPopulatedPreview() {
    StoragePreviewHost(AppTheme.OLED, PopulatedStorageState)
}

@Preview(name = "Storage · Light · optimized & clean", widthDp = 393, heightDp = 900, showSystemUi = true)
@Composable
private fun StorageLightCleanPreview() {
    StoragePreviewHost(AppTheme.WHITE, CleanOptimizedStorageState)
}

@Preview(name = "Storage · Beige · optimized & clean", widthDp = 393, heightDp = 900, showSystemUi = true)
@Composable
private fun StorageBeigeCleanPreview() {
    StoragePreviewHost(AppTheme.SEPIA, CleanOptimizedStorageState)
}

@Preview(name = "Storage · Light · optimizing", widthDp = 393, heightDp = 900, showSystemUi = true)
@Composable
private fun StorageLightOptimizingPreview() {
    StoragePreviewHost(AppTheme.WHITE, OptimizingInProgressState)
}

@Preview(name = "Storage · Beige · narrow large text", widthDp = 320, heightDp = 920, fontScale = 1.5f)
@Composable
private fun StorageBeigeNarrowLargeTextPreview() {
    StoragePreviewHost(AppTheme.SEPIA, PopulatedStorageState)
}

@Preview(name = "Storage · Light · narrow large text", widthDp = 320, heightDp = 920, fontScale = 1.5f)
@Composable
private fun StorageLightNarrowLargeTextPreview() {
    StoragePreviewHost(AppTheme.WHITE, PopulatedStorageState)
}

@Composable
private fun StoragePreviewHost(theme: AppTheme, state: StorageUiState) {
    FrogReaderTheme(theme) {
        StorageSettingsContent(
            state = state,
            onBack = {},
            onClearCache = {},
            onOptimize = {},
            onRetry = {},
        )
    }
}
