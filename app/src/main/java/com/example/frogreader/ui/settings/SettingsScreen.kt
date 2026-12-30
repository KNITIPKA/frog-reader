package com.example.frogreader.ui.settings

import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.components.MessageTone
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.AppLockDelay
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BackupFrequency
import com.example.frogreader.data.StorageBreakdown
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.nav.InnerPages
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.displayNameRes
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SettingsDestination {
    ROOT,
    THEME,
    READING,
    PRIVACY,
    BACKUP,
    STORAGE,
    REMOVED,
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
    backupViewModel: BackupViewModel = viewModel(factory = BackupViewModel.Factory),
    storageViewModel: StorageViewModel = viewModel(factory = StorageViewModel.Factory),
    onOpenUpdates: (() -> Unit)? = null,
    updateSubtitle: String? = null,
    updateBadgeLabel: String? = null,
    updateBanner: (@Composable () -> Unit)? = null,
    onDismissUpdateBanner: () -> Unit = {},
    onOpenReading: (String) -> Unit = {},
    onOpenPassages: (String) -> Unit = {},
    openBackup: Boolean = false,
) {
    val context = LocalContext.current
    val saved by viewModel.state.collectAsStateWithLifecycle()
    // Read within a frame or two. Until then nothing is shown: defaults would visibly flip to the real choices.
    val state = saved ?: return
    val settings = state.app
    val storage by storageViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val externalAppSaveFailed = stringResource(R.string.external_text_save_failed)
    var destination by rememberSaveable { mutableStateOf(if (openBackup) SettingsDestination.BACKUP else SettingsDestination.ROOT) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var storageSeen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(destination) {
        // Named in the list from the next visit on, not while the page is still sliding over it.
        if (destination != SettingsDestination.STORAGE) return@LaunchedEffect
        delay(600)
        storageSeen = true
    }
    LaunchedEffect(storageViewModel) {
        // Measured ahead, so Storage opens with its numbers. After the page has arrived: this reads a lot of files.
        delay(600)
        if (storageViewModel.uiState.value.snapshot == null) storageViewModel.refresh()
    }

    Box(Modifier.fillMaxSize()) {
        InnerPages(listOf(SettingsDestination.ROOT, destination).distinct(), onBack = { destination = SettingsDestination.ROOT }) { page ->
            when (page) {
                SettingsDestination.ROOT -> SettingsEntryPage(
                    settings = settings,
                    backupFrequency = state.backupFrequency,
                    lastBackupAt = state.lastBackupAt,
                    backupFailed = state.backupProblem != null,
                    storageBreakdown = storage.snapshot?.breakdown?.takeIf { storageSeen },
                    onBack = onBack,
                    onOpenTheme = { destination = SettingsDestination.THEME },
                    onOpenReading = { destination = SettingsDestination.READING },
                    onOpenPrivacy = { destination = SettingsDestination.PRIVACY },
                    onOpenBackup = { destination = SettingsDestination.BACKUP },
                    onOpenStorage = { destination = SettingsDestination.STORAGE },
                    onOpenRemoved = { destination = SettingsDestination.REMOVED },
                    onOpenAbout = { showAbout = true },
                    onOpenUpdates = onOpenUpdates,
                    updateSubtitle = updateSubtitle,
                    updateBadgeLabel = updateBadgeLabel,
                    updateBanner = updateBanner,
                    onDismissUpdateBanner = onDismissUpdateBanner,
                )

                SettingsDestination.THEME -> ThemeSettingsPage(
                    settings = settings,
                    onUpdate = viewModel::update,
                    onBack = { destination = SettingsDestination.ROOT },
                )

                SettingsDestination.READING -> ReadingSettingsPage(
                    settings = settings,
                    onUpdate = viewModel::update,
                    saveExternalApp = viewModel::saveExternalApp,
                    onExternalAppSaveFailed = {
                        scope.launch { snackbarHostState.showMessage(externalAppSaveFailed, MessageTone.PROBLEM) }
                    },
                    onBack = { destination = SettingsDestination.ROOT },
                )

                SettingsDestination.PRIVACY -> PrivacySettingsPage(
                    settings = settings,
                    onUpdate = viewModel::update,
                    onBack = { destination = SettingsDestination.ROOT },
                )

                SettingsDestination.BACKUP -> {
                    LaunchedEffect(backupViewModel) { backupViewModel.activate() }
                    BackupSettingsPage(
                        settings = settings,
                        onUpdate = viewModel::update,
                        viewModel = backupViewModel,
                        onBack = { destination = SettingsDestination.ROOT },
                    )
                }

                SettingsDestination.REMOVED -> RemovedBooksPage(
                    onBack = { destination = SettingsDestination.ROOT },
                    onOpenReading = onOpenReading,
                    onOpenPassages = onOpenPassages,
                    onShowMessage = { message, tone ->
                        scope.launch { snackbarHostState.showMessage(message, tone) }
                    },
                )
                SettingsDestination.STORAGE -> StorageSettingsPage(
                    viewModel = storageViewModel,
                    onBack = { destination = SettingsDestination.ROOT },
                    onShowMessage = { message, tone ->
                        scope.launch { snackbarHostState.showMessage(message, tone) }
                    },
                )
            }
        }

        FrogSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        )
    }

    if (showAbout) {
        AboutSheet(
            onDismiss = { showAbout = false },
            onOpenFailed = { message ->
                showAbout = false
                scope.launch { snackbarHostState.showMessage(message, MessageTone.PROBLEM) }
            },
        )
    }
}

@Composable
internal fun SettingsEntryPage(
    settings: AppSettings,
    backupFrequency: BackupFrequency,
    lastBackupAt: Long?,
    backupFailed: Boolean = false,
    onBack: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenReading: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAbout: () -> Unit,
    storageBreakdown: StorageBreakdown? = null,
    onOpenStorage: () -> Unit = {},
    onOpenRemoved: () -> Unit = {},
    onOpenUpdates: (() -> Unit)? = null,
    updateSubtitle: String? = null,
    updateBadgeLabel: String? = null,
    updateBanner: (@Composable () -> Unit)? = null,
    onDismissUpdateBanner: () -> Unit = {},
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveTheme = settings.effectiveTheme(systemDark)
    val versionName = installedVersionName()
    SettingsPageScaffold(
        title = stringResource(R.string.settings_title),
        onBack = onBack,
    ) {
        UpdateBannerSlot(updateBanner, onDismissUpdateBanner)
        SettingsCard {
            SettingsNavigationRow(
                icon = frogIcon(R.drawable.ic_fr_palette),
                title = stringResource(R.string.settings_theme_title),
                subtitle = if (settings.followSystemTheme) {
                    stringResource(
                        R.string.settings_theme_summary_system,
                        stringResource(effectiveTheme.displayNameRes),
                    )
                } else {
                    stringResource(
                        R.string.settings_theme_summary_fixed,
                        stringResource(settings.theme.displayNameRes),
                    )
                },
                onClick = onOpenTheme,
                trailing = { ThemeSwatch(MaterialTheme.colorScheme, 26.dp) },
            )
            SettingsDivider()
            SettingsNavigationRow(
                icon = frogIcon(R.drawable.ic_fr_book_open),
                title = stringResource(R.string.settings_reading_title),
                subtitle = readingSummary(settings),
                onClick = onOpenReading,
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingsCard {
            SettingsNavigationRow(
                icon = frogIcon(R.drawable.ic_fr_fingerprint_pattern),
                title = stringResource(R.string.settings_app_lock_title),
                subtitle = lockSummary(settings),
                onClick = onOpenPrivacy,
            )
            SettingsDivider()
            SettingsNavigationRow(
                icon = frogIcon(if (backupFailed) R.drawable.ic_fr_cloud_off else R.drawable.ic_fr_cloud_upload),
                title = stringResource(R.string.settings_backup_title),
                subtitle = if (backupFailed) stringResource(R.string.backup_problem_title) else backupSummary(lastBackupAt, backupFrequency),
                onClick = onOpenBackup,
                iconContainer = if (backupFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.highlightSurface,
                iconTint = if (backupFailed) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onHighlightSurface,
            )
            SettingsDivider()
            SettingsNavigationRow(
                icon = frogIcon(R.drawable.ic_fr_hard_drive),
                title = stringResource(R.string.settings_storage_title),
                subtitle = storageSummary(storageBreakdown),
                onClick = onOpenStorage,
            )
            SettingsDivider()
            SettingsNavigationRow(
                icon = frogIcon(R.drawable.ic_fr_archive_restore),
                title = stringResource(R.string.fr_archive),
                subtitle = stringResource(R.string.fr_archive_summary),
                onClick = onOpenRemoved,
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingsCard {
            if (onOpenUpdates != null) {
                SettingsNavigationRow(
                    icon = frogIcon(R.drawable.ic_fr_circle_arrow_up),
                    title = stringResource(R.string.updates_title),
                    subtitle = updateSubtitle ?: stringResource(R.string.updates_summary),
                    onClick = onOpenUpdates,
                    trailing = rememberLast(updateBadgeLabel)?.let {
                        {
                            Swap(updateBadgeLabel, contentKey = { it != null }) { label ->
                                if (label != null) UpdateBadgePill(label)
                            }
                        }
                    },
                )
                SettingsDivider()
            }
            SettingsNavigationRow(
                icon = frogIcon(R.drawable.ic_fr_info),
                title = stringResource(R.string.app_name),
                subtitle = stringResource(R.string.settings_about_summary, versionName),
                onClick = onOpenAbout,
            )
        }
    }
}

@Composable
private fun UpdateBadgePill(label: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        tonalElevation = 0.dp,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun readingSummary(settings: AppSettings): String {
    val enabled = buildList {
        if (settings.keepScreenOn) add(stringResource(R.string.settings_summary_screen))
        if (settings.volumeKeyPaging) add(stringResource(R.string.settings_summary_volume))
        if (settings.haptics) add(stringResource(R.string.settings_summary_vibration))
    }
    return enabled.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        ?: stringResource(R.string.settings_summary_helpers_off)
}

@Composable
private fun lockSummary(settings: AppSettings): String {
    if (!settings.appLock) return stringResource(R.string.settings_lock_off)
    val delay = when (settings.appLockDelay) {
        AppLockDelay.IMMEDIATE -> stringResource(R.string.settings_lock_delay_immediate)
        AppLockDelay.ONE_MINUTE -> stringResource(R.string.settings_lock_delay_one_minute)
        AppLockDelay.FIFTEEN_MINUTES -> stringResource(R.string.settings_lock_delay_fifteen_minutes)
    }
    return stringResource(R.string.settings_lock_on_summary, delay)
}

@Composable
private fun backupSummary(lastBackupAt: Long?, frequency: BackupFrequency): String {
    val schedule = when (frequency) {
        BackupFrequency.OFF -> stringResource(R.string.backup_schedule_off)
        BackupFrequency.DAILY -> stringResource(R.string.backup_schedule_daily)
        BackupFrequency.WEEKLY -> stringResource(R.string.backup_schedule_weekly)
    }
    val date = remember(lastBackupAt) { lastBackupAt?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) } }
    return date?.let {
        stringResource(R.string.settings_backup_summary, it, schedule.lowercase())
    } ?: stringResource(R.string.settings_backup_summary_never, schedule.lowercase())
}

@Composable
private fun storageSummary(breakdown: StorageBreakdown?): String {
    if (breakdown == null) return stringResource(R.string.settings_storage_summary_default)
    return if (breakdown.readerCacheBytes > 0L) {
        stringResource(
            R.string.settings_storage_summary_with_cache,
            formatBytes(breakdown.totalBytes),
            formatBytes(breakdown.readerCacheBytes),
        )
    } else {
        stringResource(
            R.string.settings_storage_summary_total_only,
            formatBytes(breakdown.totalBytes),
        )
    }
}

@Composable
private fun installedVersionName(): String {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
    }
}
