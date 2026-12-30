package com.example.frogreader.ui.settings

import androidx.compose.ui.graphics.Color
import com.example.frogreader.ui.components.ButtonTone
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.components.NoteSheet
import com.example.frogreader.ui.components.SheetConfirm
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.highlightSurface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BackupFrequency
import com.example.frogreader.data.backup.BackupRepository
import com.example.frogreader.data.model.BackupManifest
import com.example.frogreader.data.model.BackupMode
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.sheetControl
import java.text.DateFormat
import java.util.Date

@Composable
internal fun BackupSettingsPage(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    viewModel: BackupViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pendingRestore by viewModel.pending.collectAsStateWithLifecycle()
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    val frequency by viewModel.frequency.collectAsStateWithLifecycle()
    val lastBackupAt by viewModel.lastBackupAt.collectAsStateWithLifecycle()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val librarySummary by viewModel.librarySummary.collectAsStateWithLifecycle()
    val snapshots by viewModel.snapshots.collectAsStateWithLifecycle()
    val snapshotsLoading by viewModel.snapshotsLoading.collectAsStateWithLifecycle()
    val snapshotsError by viewModel.snapshotsError.collectAsStateWithLifecycle()
    val snapshotsFolderUri by viewModel.snapshotsFolderUri.collectAsStateWithLifecycle()
    val operationInProgress by viewModel.operationInProgress.collectAsStateWithLifecycle()
    val folderChanging by viewModel.folderChanging.collectAsStateWithLifecycle()
    val controlsEnabled = !operationInProgress && !folderChanging
    val haptics = LocalFrogHaptics.current
    val stateOnOpening = remember { state }
    LaunchedEffect(state) {
        if (state === stateOnOpening) return@LaunchedEffect
        when (state) {
            is BackupViewModel.State.ExportDone, is BackupViewModel.State.RestoreDone -> haptics.confirm()
            is BackupViewModel.State.Failed -> haptics.reject()
            else -> Unit
        }
    }
    val createBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> uri?.let { viewModel.export(it, settings.backupMode) } }
    val pickBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::inspect) }
    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let(viewModel::setFolder) }

    SettingsPageScaffold(
        title = stringResource(R.string.settings_backup_title),
        onBack = onBack,
    ) {
        val lastProblem = rememberLast(problem)
        Unfolding(problem != null) {
            if (lastProblem != null) Column {
                BackupProblemCard(
                    problem = lastProblem.reason,
                    enabled = controlsEnabled,
                    onChooseFolder = { pickFolder.launch(null) },
                    onRetry = { viewModel.exportToFolder(BackupMode.DATA) },
                )
                Spacer(Modifier.height(16.dp))
            }
        }
        BackupHero(
            state = state,
            lastBackupAt = lastBackupAt,
            summary = librarySummary,
            enabled = controlsEnabled,
            onBackup = {
                if (folder != null) {
                    viewModel.exportToFolder(settings.backupMode)
                } else {
                    createBackup.launch(viewModel.suggestedFileName())
                }
            },
            onRestore = {
                pickBackup.launch(arrayOf("application/zip", "application/octet-stream"))
            },
        )
        Spacer(Modifier.height(24.dp))
        SettingsSectionLabel(stringResource(R.string.backup_include_now_section))
        SettingsCard(modifier = Modifier.selectableGroup()) {
            BackupScopeRow(
                selected = settings.backupMode == BackupMode.DATA,
                title = stringResource(R.string.backup_mode_data_short),
                subtitle = stringResource(R.string.backup_mode_data_compact_desc),
                estimate = stringResource(R.string.backup_size_small),
                enabled = controlsEnabled,
                onClick = { onUpdate { it.copy(backupMode = BackupMode.DATA) } },
            )
            BackupScopeRow(
                selected = settings.backupMode == BackupMode.FULL,
                title = stringResource(R.string.backup_mode_full_short),
                subtitle = stringResource(R.string.backup_mode_full_compact_desc),
                estimate = librarySummary?.let {
                    stringResource(R.string.backup_size_approximate, formatBytes(it.fullBackupEstimatedBytes))
                }.orEmpty(),
                enabled = controlsEnabled,
                onClick = { onUpdate { it.copy(backupMode = BackupMode.FULL) } },
            )
        }
        SettingsHelper(stringResource(R.string.backup_automatic_data_only_helper))

        Spacer(Modifier.height(24.dp))
        SettingsSectionLabel(stringResource(R.string.backup_automatic_section))
        SettingsCard {
            BackupFolderRow(
                folder = folder,
                enabled = controlsEnabled,
                onChange = { pickFolder.launch(null) },
            )
            SettingsDivider()
            SettingsControlRow(
                icon = frogIcon(R.drawable.ic_fr_clock),
                title = stringResource(R.string.backup_frequency_title),
                subtitle = pluralText(R.plurals.backup_frequency_subtitle, BackupRepository.DEFAULT_KEEP, BackupRepository.DEFAULT_KEEP),
                selected = frequency,
                options = listOf(
                    BackupFrequency.OFF to stringResource(R.string.backup_schedule_off),
                    BackupFrequency.DAILY to stringResource(R.string.backup_frequency_daily_short),
                    BackupFrequency.WEEKLY to stringResource(R.string.backup_frequency_weekly_short),
                ),
                onSelected = viewModel::setFrequency,
                enabled = folder != null && controlsEnabled,
            )
        }
        Unfolding(folder == null) {
            SettingsHelper(stringResource(R.string.backup_folder_hint))
        }

        Unfolding(folder != null, gap = 24.dp) {
            SnapshotHeader(count = snapshots.size)
            val list = when {
                (snapshotsLoading || snapshotsFolderUri != folder) && snapshots.isEmpty() -> SnapshotList(loading = true)
                snapshotsError != null -> SnapshotList(error = snapshotsError)
                else -> SnapshotList(snapshots)
            }
            Swap(list, Modifier.fillMaxWidth(), Alignment.TopStart, contentKey = SnapshotList::key) { shown -> when {
                shown.loading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(88.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                }

                shown.error != null -> SnapshotError(
                    message = shown.error,
                    onRetry = viewModel::refreshSnapshots,
                )

                shown.snapshots.isEmpty() -> SettingsHelper(stringResource(R.string.backup_snapshots_empty))

                else -> SettingsCard {
                    shown.snapshots.forEachIndexed { index, snapshot ->
                        SnapshotRow(
                            snapshot = snapshot,
                            enabled = controlsEnabled &&
                                !snapshotsLoading &&
                                snapshotsFolderUri == folder,
                            onRestore = { viewModel.inspect(snapshot) },
                        )
                        if (index != shown.snapshots.lastIndex) SettingsDivider(start = 54.dp)
                    }
                }
            } }
            SettingsHelper(stringResource(R.string.backup_restore_warning))
        }
    }

    pendingRestore?.let { pending ->
        RestoreQuestion(
            manifest = pending.manifest,
            onDismiss = viewModel::cancelPending,
            onConfirm = viewModel::confirmRestore,
        )
    }
    BackupResult(state = state, onDismiss = viewModel::dismissResult)
}

private data class SnapshotList(
    val snapshots: List<BackupViewModel.Snapshot> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
) {
    val key get() = Triple(loading, error, snapshots.map { it.ref.id })
}

@Composable
internal fun BackupHero(
    state: BackupViewModel.State,
    lastBackupAt: Long?,
    summary: BackupViewModel.LibrarySummary?,
    enabled: Boolean,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
) {
    val working = state as? BackupViewModel.State.Working
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 156.dp),
        shape = SettingsCardShape,
        color = MaterialTheme.colorScheme.cardSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = frogIcon(if (lastBackupAt == null) R.drawable.ic_fr_cloud_off else R.drawable.ic_fr_cloud_check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    val lastBackup = remember(lastBackupAt) {
                        lastBackupAt?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) }
                    }
                    Swap(lastBackup, Modifier.fillMaxWidth(), Alignment.TopStart) { date ->
                        Text(
                            text = date?.let { stringResource(R.string.backup_last_compact, it) }
                                ?: stringResource(R.string.backup_last_never_compact),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 18.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                    Swap(summary, Modifier.fillMaxWidth(), Alignment.TopStart) { counted ->
                        Text(
                            // An empty line until the library is counted: zeros would be a lie.
                            text = if (counted == null) " " else stringResource(
                                R.string.backup_library_summary,
                                pluralText(R.plurals.shelf_books_count, counted.bookCount, counted.bookCount),
                                pluralText(R.plurals.quotes_bookmarks_quotes_count, counted.quoteCount, counted.quoteCount),
                                pluralText(R.plurals.backup_log_entries_count, counted.readingLogCount, counted.readingLogCount),
                            ),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Swap(working, Modifier.fillMaxWidth(), contentKey = { it != null }) { running -> if (running != null) {
                BackupProgress(running)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FrogButton(
                        onClick = onBackup,
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                    ) {
                        Icon(frogIcon(R.drawable.ic_fr_cloud_upload), contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_export))
                    }
                    FrogButton(
                        onClick = onRestore,
                        enabled = enabled,
                        modifier = Modifier.height(52.dp),
                        tone = ButtonTone.QUIET,
                    ) {
                        Icon(
                            imageVector = frogIcon(R.drawable.ic_fr_rotate_ccw),
                            contentDescription = stringResource(R.string.backup_restore),
                        )
                    }
                }
            } }
        }
    }
}

@Composable
private fun BackupProgress(working: BackupViewModel.State.Working) {
    val progress = if (working.total > 0) {
        (working.done.toFloat() / working.total).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = stringResource(
                    if (working.restoring) {
                        R.string.backup_working_restore
                    } else {
                        R.string.backup_working_export
                    },
                ) + if (working.total > 0) " ${working.done} / ${working.total}" else "",
                style = MaterialTheme.typography.labelLarge,
            )
            if (working.total > 0) {
                Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
            }
        }
        val shown = animateFloatAsState(progress, FrogMotion.fill(.001f), label = "backupProgress")
        Swap(working.total > 0) { known -> if (known) {
            LinearProgressIndicator(
                progress = { shown.value },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
            )
        } }
    }
}

@Composable
internal fun BackupScopeRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    estimate: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val haptics = LocalFrogHaptics.current
    val scheme = MaterialTheme.colorScheme
    val fill = animateColorAsState(if (selected) scheme.primaryContainer else scheme.cardSurface, FrogMotion.fade(), label = "scopeFill")
    Row(
        modifier = Modifier
            .padding(8.dp)
            .fillMaxWidth()
            .clip(SettingsRowShape)
            .drawBehind { drawRect(fill.value) }
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = {
                    if (!selected) {
                        haptics.tick()
                        onClick()
                    }
                },
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.dimmed(!enabled),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackupScopeRowContent(
                selected = selected,
                title = title,
                subtitle = subtitle,
                estimate = estimate,
            )
        }
    }
}

@Composable
private fun BackupScopeRowContent(
    selected: Boolean,
    title: String,
    subtitle: String,
    estimate: String,
) {
    val scheme = MaterialTheme.colorScheme
    val titleColor by animateColorAsState(if (selected) scheme.onPrimaryContainer else scheme.onSurface, FrogMotion.fade(), label = "scopeTitle")
    val captionColor by animateColorAsState(if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant, FrogMotion.fade(), label = "scopeCaption")
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Swap(selected) { chosen ->
            Icon(
                imageVector = if (chosen) frogIcon(R.drawable.ic_fr_circle_check) else frogIcon(R.drawable.ic_fr_circle),
                contentDescription = null,
                tint = if (chosen) scheme.onPrimaryContainer else scheme.outline,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = titleColor)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = captionColor,
            )
        }
        Spacer(Modifier.width(10.dp))
        Swap(estimate) { size ->
            Text(
                size,
                style = MaterialTheme.typography.labelSmall,
                color = captionColor,
            )
        }
    }
}

@Composable
internal fun BackupFolderRow(folder: String?, enabled: Boolean, onChange: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconCircle(
            icon = frogIcon(R.drawable.ic_fr_folder),
            containerColor = MaterialTheme.colorScheme.highlightSurface,
            tint = MaterialTheme.colorScheme.onHighlightSurface,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.backup_folder_short), style = MaterialTheme.typography.titleMedium)
            Swap(folder, Modifier.fillMaxWidth(), Alignment.TopStart) { shown ->
                Text(
                    text = shown?.let(::folderDisplayName)
                        ?: stringResource(R.string.backup_folder_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FrogButton(onClick = onChange, enabled = enabled, tone = ButtonTone.QUIET) {
            Text(stringResource(R.string.backup_folder_change))
        }
    }
}

@Composable
private fun SnapshotHeader(count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.backup_snapshots_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(R.string.backup_snapshots_count, count, BackupRepository.DEFAULT_KEEP),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SnapshotRow(
    snapshot: BackupViewModel.Snapshot,
    enabled: Boolean,
    onRestore: () -> Unit,
) {
    val timestamp = snapshot.manifest?.createdAtMillis?.takeIf { it > 0L }
        ?: snapshot.ref.modifiedAtMillis
    val mode = when (snapshot.manifest?.mode) {
        BackupMode.FULL -> stringResource(R.string.backup_scope_full_label)
        BackupMode.DATA -> stringResource(R.string.backup_scope_data_label)
        null -> stringResource(R.string.backup_scope_unknown_label)
    }
    val timestampLabel = remember(timestamp, snapshot.ref.name) {
        if (timestamp > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))
        } else {
            snapshot.ref.name
        }
    }
    val restoreDescription = stringResource(
        R.string.backup_restore_snapshot_description,
        timestampLabel,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = frogIcon(R.drawable.ic_fr_folder_archive),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = timestampLabel,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            Text(
                text = "$mode · ${formatBytes(snapshot.ref.sizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FrogButton(
            onClick = onRestore,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = restoreDescription },
            tone = ButtonTone.QUIET,
        ) {
            Text(stringResource(R.string.backup_restore_short))
        }
    }
}

@Composable
private fun SnapshotError(message: String, onRetry: () -> Unit) {
    SettingsCard {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.backup_snapshots_error, message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.backup_retry))
            }
        }
    }
}

@Composable
internal fun RestoreQuestion(
    manifest: BackupManifest,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val made = remember(manifest.createdAtMillis) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(manifest.createdAtMillis))
    }
    FrogSheet(onDismiss) { close ->
        SheetQuestion(
            stringResource(R.string.backup_restore_title),
            stringResource(R.string.backup_restore_details, made,
                pluralText(R.plurals.shelf_books_count, manifest.bookCount, manifest.bookCount),
                pluralText(R.plurals.quotes_bookmarks_quotes_count, manifest.quoteCount, manifest.quoteCount)),
        ) { close(onDismiss) }
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        @Composable fun line(text: String, color: Color = quiet) =
            Text(text, Modifier.padding(bottom = 10.dp), fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp, color = color)
        if (manifest.readingQueueCount > 0) line(stringResource(R.string.backup_reading_queue_count, manifest.readingQueueCount))
        if (manifest.readingLogCount > 0) line(stringResource(R.string.backup_reading_log_count, manifest.readingLogCount))
        line(stringResource(if (manifest.mode == BackupMode.FULL) R.string.backup_restore_with_files else R.string.backup_restore_data_only))
        line(stringResource(R.string.backup_restore_warning), MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(6.dp))
        // Replaces everything in the app, so it looks like what it is.
        SheetConfirm(stringResource(R.string.backup_cancel), stringResource(R.string.backup_restore_confirm), onCancel = { close(onDismiss) },
            onConfirm = { close(onConfirm) }, cancelColor = MaterialTheme.colorScheme.sheetControl, icon = null)
    }
}

@Composable
internal fun BackupResult(state: BackupViewModel.State, onDismiss: () -> Unit) {
    val message = when (state) {
        is BackupViewModel.State.ExportDone -> pluralText(R.plurals.backup_export_done, state.books, state.books)
        is BackupViewModel.State.RestoreDone -> if (state.booksWithoutFile > 0) {
            pluralText(
                R.plurals.backup_restore_done_missing,
                state.booksWithoutFile,
                pluralText(R.plurals.shelf_books_count, state.books, state.books),
                pluralText(R.plurals.quotes_bookmarks_quotes_count, state.quotes, state.quotes),
                state.booksWithoutFile,
            )
        } else {
            stringResource(
                R.string.backup_restore_done,
                pluralText(R.plurals.shelf_books_count, state.books, state.books),
                pluralText(R.plurals.quotes_bookmarks_quotes_count, state.quotes, state.quotes),
            )
        }
        is BackupViewModel.State.Failed -> stringResource(
            if (state.restoring) R.string.backup_restore_failed else R.string.backup_failed,
            state.message,
        )
        else -> return
    }
    val title = when (state) {
        is BackupViewModel.State.ExportDone -> R.string.backup_result_saved
        is BackupViewModel.State.RestoreDone -> R.string.backup_result_restored
        is BackupViewModel.State.Failed -> if (state.restoring) R.string.backup_result_not_restored else R.string.backup_result_not_saved
        else -> return
    }
    NoteSheet(stringResource(title), onDismiss) {
        Text(message)
        if (state is BackupViewModel.State.RestoreDone && state.readingQueueCount > 0)
            Text(stringResource(R.string.backup_reading_queue_count, state.readingQueueCount))
        if (state is BackupViewModel.State.RestoreDone && state.readingLogCount > 0)
            Text(stringResource(R.string.backup_reading_log_count, state.readingLogCount))
    }
}

private fun folderDisplayName(uri: String): String = Uri.decode(uri.substringAfterLast('/'))
    .substringAfter(':')
    .ifBlank { uri }

internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    val pattern = if (value >= 10.0 || unit == 0) "%.0f %s" else "%.1f %s"
    return String.format(appUiLocale(), pattern, value, units[unit])
}
