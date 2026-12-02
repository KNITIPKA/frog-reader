package com.example.frogreader.ui.settings

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.GitHubReleaseEntry
import com.example.frogreader.data.model.GitHubUpdate
import com.example.frogreader.data.model.ReaderChromeStyle
import com.example.frogreader.data.update.DebugUpdateControls
import com.example.frogreader.data.update.UpdateCheckStatus
import com.example.frogreader.data.update.UpdateFailure
import com.example.frogreader.data.update.UpdateState
import com.example.frogreader.data.update.UpdateTransfer
import com.example.frogreader.ui.reader.ReaderTopBar
import com.example.frogreader.ui.reader.ReaderUpdateLayout
import com.example.frogreader.ui.reader.ReaderUpdateNotice
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.theme.FrogReaderTheme

private val multiReleaseExample = GitHubUpdate(
    assetId = 42,
    versionCode = 12,
    minSdk = 28,
    title = "v2.4.0",
    versionName = "v2.4.0",
    publishedAt = "2026-12-01T18:30:00Z",
    prerelease = false,
    notes = """
        ### New Features
        - Added expressive update timeline with categorized highlights (#214)
        - Added wavy progress hero for background APK downloads (#215)
        - Added Library header update banner and Reader overlay pill (#216)
        - Added Debug Update Lab for local 2-APK testing (#217)
        - Added automatic install handoff after Unknown Sources approval (#218)

        ### Performance
        - Reduced cold library startup latency by 22% (#219)
        - Streamed SHA-256 verification without buffering entire APKs (#220)

        ### Bug Fixes
        - Fixed Reader viewport shifting when update notice appears (#221)
        - Fixed Beige theme contrast on secondary metadata pills (#222)
    """.trimIndent(),
    size = 42_500_000,
    sha256 = "",
    url = "",
    releases = listOf(
        GitHubReleaseEntry(
            tagName = "v2.4.0",
            title = "v2.4.0 — Expressive Updates",
            notes = """
                ### New Features
                - Added expressive update timeline with categorized highlights (#214)
                - Added wavy progress hero for background APK downloads (#215)
                - Added Library header update banner and Reader overlay pill (#216)
                - Added Debug Update Lab for local 2-APK testing (#217)
                - Added automatic install handoff after Unknown Sources approval (#218)

                ### Performance
                - Reduced cold library startup latency by 22% (#219)

                ### Bug Fixes
                - Fixed Reader viewport shifting when update notice appears (#221)
            """.trimIndent(),
            publishedAt = "2026-12-01T18:30:00Z",
            prerelease = false,
            versionCode = 12,
            isInstalled = false,
        ),
        GitHubReleaseEntry(
            tagName = "v2.3.1-beta.2",
            title = "v2.3.1 Beta 2",
            notes = """
                ### Improvements
                - Refined EPUB footnote popover layout (#209)
                - Polished PDF search highlight contrast (#211)
            """.trimIndent(),
            publishedAt = "2026-11-24T12:00:00Z",
            prerelease = true,
            versionCode = 11,
            isInstalled = false,
        ),
        GitHubReleaseEntry(
            tagName = "v2.3.0",
            title = "v2.3.0",
            notes = """
                ### Highlights
                - Currently installed baseline release
            """.trimIndent(),
            publishedAt = "2026-11-10T09:15:00Z",
            prerelease = false,
            versionCode = 10,
            isInstalled = true,
        ),
    ),
)

private val downloadSample64 = UpdateTransfer.Downloading(
    update = multiReleaseExample,
    bytes = 27_200_000,
    bytesPerSecond = 4_800_000,
)

private val previewDebugControls = object : DebugUpdateControls {
    override fun scanLocalDirectory() {}
    override fun importLocalApk(uri: Uri) {}
    override fun clearLocalApk() {}
    override fun setSimulatedSpeedMbps(mbps: Float) {}
    override fun simulateFailure(failure: UpdateFailure) {}
    override fun simulateCheckStatus(status: UpdateCheckStatus) {}
    override fun resetAllState() {}
}

@Preview(name = "Updates · Light · Multi-release", widthDp = 393, heightDp = 852)
@Composable
private fun LightUpdatesPreview() = UpdatesPreview(AppTheme.WHITE)

@Preview(name = "Updates · Beige · Multi-release", widthDp = 393, heightDp = 852)
@Composable
private fun BeigeUpdatesPreview() = UpdatesPreview(AppTheme.SEPIA)

@Preview(name = "Updates · Midnight · Downloading 64%", widthDp = 393, heightDp = 852)
@Composable
private fun MidnightDownloadingPreview() = UpdatesPreview(AppTheme.OLED, downloadSample64)

@Preview(name = "Updates · Light · Downloading 64%", widthDp = 393, heightDp = 852)
@Composable
private fun LightDownloadingPreview() = UpdatesPreview(AppTheme.WHITE, downloadSample64)

@Preview(name = "Updates · Beige · Verifying", widthDp = 393, heightDp = 852)
@Composable
private fun BeigeVerifyingPreview() = UpdatesPreview(
    AppTheme.SEPIA,
    UpdateTransfer.Verifying(multiReleaseExample),
)

@Preview(name = "Updates · Light · Ready", widthDp = 393, heightDp = 852)
@Composable
private fun LightReadyPreview() = UpdatesPreview(
    AppTheme.WHITE,
    UpdateTransfer.Ready(multiReleaseExample),
    hasInstallPermission = true,
)

@Preview(name = "Updates · Beige · Permission required", widthDp = 393, heightDp = 852)
@Composable
private fun BeigePermissionPreview() = UpdatesPreview(
    AppTheme.SEPIA,
    UpdateTransfer.Ready(multiReleaseExample, installError = UpdateFailure.PERMISSION),
    hasInstallPermission = false,
)

@Preview(name = "Updates · Midnight · Installing", widthDp = 393, heightDp = 852)
@Composable
private fun MidnightInstallingPreview() = UpdatesPreview(
    AppTheme.OLED,
    UpdateTransfer.Installing(multiReleaseExample),
)

@Preview(name = "Updates · Light · Error", widthDp = 393, heightDp = 852)
@Composable
private fun LightErrorPreview() = UpdatesPreview(
    AppTheme.WHITE,
    UpdateTransfer.Failed(multiReleaseExample, UpdateFailure.NETWORK),
)

@Preview(name = "Updates · Beige · Up to date", widthDp = 393, heightDp = 852)
@Composable
private fun BeigeCurrentPreview() = UpdatesPreview(AppTheme.SEPIA, current = true)

@Preview(name = "Updates · Material You · 320dp Large text", widthDp = 320, heightDp = 740, fontScale = 1.5f, apiLevel = 35)
@Composable
private fun DynamicCompactLargeTextPreview() = UpdatesPreview(AppTheme.WHITE, dynamic = true)

@Preview(name = "Updates · Beige · 360dp Large text · Debug Lab", widthDp = 360, heightDp = 780, fontScale = 1.5f)
@Composable
private fun BeigeCompactDebugPreview() = UpdatesPreview(
    AppTheme.SEPIA,
    debug = true,
)

@Preview(name = "Library Update Banners · Light", widthDp = 393, heightDp = 420)
@Composable
private fun LibraryBannerLightPreview() = LibraryBannersPreview(AppTheme.WHITE)

@Preview(name = "Library Update Banners · Beige", widthDp = 393, heightDp = 420)
@Composable
private fun LibraryBannerBeigePreview() = LibraryBannersPreview(AppTheme.SEPIA)

@Preview(name = "Library Update Banners · Midnight", widthDp = 393, heightDp = 420)
@Composable
private fun LibraryBannerMidnightPreview() = LibraryBannersPreview(AppTheme.OLED)

@Preview(name = "Reader update · Classic", widthDp = 393, heightDp = 852)
@Composable
private fun ClassicUpdateReaderPreview() = UpdateReaderFixture(ReaderChromeStyle.REGULAR)

@Preview(name = "Reader update · Floating", widthDp = 393, heightDp = 852)
@Composable
private fun FloatingUpdateReaderPreview() = UpdateReaderFixture(ReaderChromeStyle.FLOATING)

@Composable
private fun LibraryBannersPreview(theme: AppTheme) {
    FrogReaderTheme(theme) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LibraryUpdateBanner(
                    offerTitle = "v2.4.0",
                    statusLabel = "Update available",
                    isReady = false,
                    downloadProgress = null,
                    isFailed = false,
                    onClick = {},
                    onDismiss = {},
                )
                LibraryUpdateBanner(
                    offerTitle = "v2.4.0",
                    statusLabel = "Downloading · 64%",
                    isReady = false,
                    downloadProgress = 0.64f,
                    isFailed = false,
                    onClick = {},
                    onDismiss = null,
                )
                LibraryUpdateBanner(
                    offerTitle = "v2.4.0",
                    statusLabel = "Ready to install",
                    isReady = true,
                    downloadProgress = null,
                    isFailed = false,
                    onClick = {},
                    onDismiss = {},
                )
                LibraryUpdateBanner(
                    offerTitle = "v2.4.0",
                    statusLabel = "Update failed",
                    isReady = false,
                    downloadProgress = null,
                    isFailed = true,
                    onClick = {},
                    onDismiss = {},
                )
            }
        }
    }
}

@Composable
private fun UpdateReaderFixture(style: ReaderChromeStyle) {
    FrogReaderTheme(AppTheme.SEPIA) {
        val colors = readerColors(AppTheme.SEPIA, MaterialTheme.colorScheme)
        var notice by remember { mutableStateOf(true) }
        var header by remember { mutableStateOf(true) }
        ReaderUpdateLayout(
            if (notice) ReaderUpdateNotice(multiReleaseExample.title, {}, { notice = false }) else null,
            colors,
            style,
        ) {
            Surface(onClick = { header = !header }, color = colors.background, contentColor = colors.text) {
                Text(
                    "The Time Traveller (for so it will be convenient to speak of him) was expounding a recondite matter to us. " +
                        "His grey eyes shone and twinkled, and his usually pale face was flushed and animated.",
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 100.dp, bottom = 20.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            ReaderTopBar(
                visible = header,
                title = "The Time Machine",
                author = "H. G. Wells",
                colors = colors,
                chromeStyle = style,
                searchVisible = false,
                searchInput = TextFieldValue(),
                onSearchInputChange = {},
                onSearch = {},
                onBack = {},
                onCloseSearch = {},
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

@Composable
private fun UpdatesPreview(
    theme: AppTheme,
    transfer: UpdateTransfer = UpdateTransfer.Idle,
    dynamic: Boolean = false,
    current: Boolean = false,
    hasInstallPermission: Boolean = true,
    debug: Boolean = false,
) {
    FrogReaderTheme(theme, dynamicColor = dynamic) {
        UpdateSettingsPage(
            state = UpdateState(
                installedVersion = "v2.3.0",
                installedVersionCode = 10L,
                initialized = true,
                check = if (current) UpdateCheckStatus.UP_TO_DATE else UpdateCheckStatus.AVAILABLE,
                checkedAt = 1_795_912_800_000L,
                offer = if (current) null else multiReleaseExample,
                transfer = transfer,
                isDebugMode = debug,
                debugLocalApkName = if (debug) "frogreader-debug-v2.4.0.apk" else null,
                debugSimulatedSpeedMbps = 2f,
            ),
            onBack = {},
            onCheck = {},
            onAutoCheck = {},
            onDownload = {},
            onCancel = {},
            onInstall = {},
            onMinimize = {},
            debugControls = if (debug) previewDebugControls else null,
            hasInstallPermissionOverride = hasInstallPermission,
        )
    }
}
