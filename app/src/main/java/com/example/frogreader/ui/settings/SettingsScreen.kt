package com.example.frogreader.ui.settings

import com.example.frogreader.ui.components.FrogSnackbarHost
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.AppLockDelay
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.BackupFrequency
import com.example.frogreader.data.StorageBreakdown
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.ui.theme.displayNameRes
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class SettingsDestination {
    ROOT,
    THEME,
    READING,
    PRIVACY,
    BACKUP,
    STORAGE,
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
    backupViewModel: BackupViewModel? = null,
    storageViewModel: StorageViewModel? = null,
    onOpenUpdates: (() -> Unit)? = null,
    updateSubtitle: String? = null,
    updateBadgeLabel: String? = null,
    updateBanner: (@Composable () -> Unit)? = null,
    onDismissUpdateBanner: () -> Unit = {},
) {
    val context = LocalContext.current
    val settingsRepository = remember(context) {
        (context.applicationContext as? FrogReaderApp)?.settingsRepository
    }
    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val backupFrequencyFlow = remember(backupViewModel, settingsRepository) {
        backupViewModel?.frequency ?: settingsRepository?.backupFrequency ?: emptyFlow()
    }
    val lastBackupAtFlow = remember(backupViewModel, settingsRepository) {
        backupViewModel?.lastBackupAt ?: settingsRepository?.lastBackupAt ?: emptyFlow()
    }
    val backupFrequency by backupFrequencyFlow.collectAsStateWithLifecycle(initialValue = BackupFrequency.OFF)
    val lastBackupAt by lastBackupAtFlow.collectAsStateWithLifecycle(initialValue = null)
    val injectedStorageState = storageViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    var latestStorageBreakdown by remember { mutableStateOf<StorageBreakdown?>(null) }
    val storageBreakdown = injectedStorageState?.snapshot?.breakdown ?: latestStorageBreakdown
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val externalAppSaveFailed = stringResource(R.string.external_text_save_failed)
    var destination by rememberSaveable { mutableStateOf(SettingsDestination.ROOT) }
    var showAbout by rememberSaveable { mutableStateOf(false) }

    BackHandler(destination != SettingsDestination.ROOT) {
        destination = SettingsDestination.ROOT
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = destination,
            transitionSpec = { settingsTransition() },
            label = "settingsPage",
        ) { page ->
            when (page) {
                SettingsDestination.ROOT -> SettingsEntryPage(
                    settings = settings,
                    backupFrequency = backupFrequency,
                    lastBackupAt = lastBackupAt,
                    storageBreakdown = storageBreakdown,
                    onBack = onBack,
                    onOpenTheme = { destination = SettingsDestination.THEME },
                    onOpenReading = { destination = SettingsDestination.READING },
                    onOpenPrivacy = { destination = SettingsDestination.PRIVACY },
                    onOpenBackup = { destination = SettingsDestination.BACKUP },
                    onOpenStorage = { destination = SettingsDestination.STORAGE },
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
                        scope.launch { snackbarHostState.showSnackbar(externalAppSaveFailed) }
                    },
                    onBack = { destination = SettingsDestination.ROOT },
                )

                SettingsDestination.PRIVACY -> PrivacySettingsPage(
                    settings = settings,
                    onUpdate = viewModel::update,
                    onBack = { destination = SettingsDestination.ROOT },
                )

                SettingsDestination.BACKUP -> {
                    val activeBackupViewModel = backupViewModel ?: viewModel(factory = BackupViewModel.Factory)
                    LaunchedEffect(activeBackupViewModel) {
                        activeBackupViewModel.activate()
                    }
                    BackupSettingsPage(
                        settings = settings,
                        onUpdate = viewModel::update,
                        viewModel = activeBackupViewModel,
                        onBack = { destination = SettingsDestination.ROOT },
                    )
                }

                SettingsDestination.STORAGE -> {
                    val activeStorageViewModel = storageViewModel ?: viewModel(factory = StorageViewModel.Factory)
                    StorageSettingsPage(
                        viewModel = activeStorageViewModel,
                        onBack = { destination = SettingsDestination.ROOT },
                        onShowMessage = { message ->
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                        onSnapshotMeasured = { snapshot ->
                            latestStorageBreakdown = snapshot.breakdown
                        },
                    )
                }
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
        AboutDialog(
            onDismiss = { showAbout = false },
            onOpenFailed = { message ->
                showAbout = false
                scope.launch { snackbarHostState.showSnackbar(message) }
            },
        )
    }
}

private fun AnimatedContentTransitionScope<SettingsDestination>.settingsTransition(): ContentTransform {
    val forward = targetState != SettingsDestination.ROOT
    val direction = if (forward) {
        AnimatedContentTransitionScope.SlideDirection.Left
    } else {
        AnimatedContentTransitionScope.SlideDirection.Right
    }
    return (slideIntoContainer(towards = direction) + fadeIn()) togetherWith
        (slideOutOfContainer(towards = direction) + fadeOut())
}

@Composable
internal fun SettingsEntryPage(
    settings: AppSettings,
    backupFrequency: BackupFrequency,
    lastBackupAt: Long?,
    onBack: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenReading: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAbout: () -> Unit,
    storageBreakdown: StorageBreakdown? = null,
    onOpenStorage: () -> Unit = {},
    onOpenUpdates: (() -> Unit)? = null,
    updateSubtitle: String? = null,
    updateBadgeLabel: String? = null,
    updateBanner: (@Composable () -> Unit)? = null,
    onDismissUpdateBanner: () -> Unit = {},
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveTheme = settings.effectiveTheme(systemDark)
    val versionName = installedVersionName()
    var lastBanner by remember { mutableStateOf(updateBanner) }
    if (updateBanner != null) lastBanner = updateBanner
    val dragOffsetY = remember { Animatable(0f) }
    var bannerHeightPx by remember { mutableIntStateOf(0) }
    var isFlyingOut by remember { mutableStateOf(false) }
    val bannerScope = rememberCoroutineScope()
    val latestOnDismissBanner by rememberUpdatedState(onDismissUpdateBanner)
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 28.dp.toPx() }
    val dismissVelocityPxPerSec = with(density) { 450.dp.toPx() }
    val maxDownRubberBandPx = with(density) { 8.dp.toPx() }
    val minFlyOutPx = with(density) { 120.dp.toPx() }
    val flyOutExtraPx = with(density) { 36.dp.toPx() }

    LaunchedEffect(updateBanner != null) {
        if (updateBanner != null) {
            isFlyingOut = false
            dragOffsetY.snapTo(0f)
        }
    }

    SettingsPageScaffold(
        title = stringResource(R.string.settings_title),
        onBack = onBack,
    ) {
        AnimatedVisibility(
            visible = updateBanner != null,
            enter = expandVertically(
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + fadeIn(tween(200)),
            exit = shrinkVertically(
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeOut(tween(140)),
        ) {
            val fadeRangePx = bannerHeightPx.toFloat().coerceAtLeast(minFlyOutPx)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { bannerHeightPx = it.height }
                    .graphicsLayer {
                        val currentDragY = dragOffsetY.value
                        translationY = currentDragY
                        alpha = if (currentDragY < 0f) {
                            (1f + currentDragY / fadeRangePx).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                    }
                    .pointerInput(Unit) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                if (!isFlyingOut) velocityTracker.resetTracking()
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (isFlyingOut) return@detectVerticalDragGestures
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                bannerScope.launch {
                                    dragOffsetY.snapTo(
                                        (dragOffsetY.value + dragAmount).coerceAtMost(maxDownRubberBandPx),
                                    )
                                }
                            },
                            onDragEnd = {
                                if (isFlyingOut) return@detectVerticalDragGestures
                                val velocityY = velocityTracker.calculateVelocity().y
                                if (dragOffsetY.value < -dismissThresholdPx || velocityY < -dismissVelocityPxPerSec) {
                                    isFlyingOut = true
                                    val targetY = -(bannerHeightPx.toFloat() + flyOutExtraPx).coerceAtLeast(minFlyOutPx)
                                    bannerScope.launch {
                                        dragOffsetY.animateTo(
                                            targetValue = targetY,
                                            initialVelocity = velocityY.coerceAtMost(0f),
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMedium,
                                            ),
                                        )
                                        latestOnDismissBanner()
                                    }
                                } else {
                                    bannerScope.launch {
                                        dragOffsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                if (isFlyingOut) return@detectVerticalDragGestures
                                bannerScope.launch {
                                    dragOffsetY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                }
                            },
                        )
                    },
            ) {
                lastBanner?.invoke()
                Spacer(Modifier.height(16.dp))
            }
        }
        SettingsCard {
            SettingsNavigationRow(
                icon = Icons.Rounded.Palette,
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
                trailing = { ThemeSwatch() },
            )
            SettingsDivider()
            SettingsNavigationRow(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                title = stringResource(R.string.settings_reading_title),
                subtitle = readingSummary(settings),
                onClick = onOpenReading,
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingsCard {
            SettingsNavigationRow(
                icon = Icons.Rounded.Fingerprint,
                title = stringResource(R.string.settings_app_lock_title),
                subtitle = lockSummary(settings),
                onClick = onOpenPrivacy,
            )
            SettingsDivider()
            SettingsNavigationRow(
                icon = Icons.Rounded.CloudUpload,
                title = stringResource(R.string.settings_backup_title),
                subtitle = backupSummary(lastBackupAt, backupFrequency),
                onClick = onOpenBackup,
            )
            SettingsDivider()
            SettingsNavigationRow(
                icon = Icons.Rounded.Storage,
                title = stringResource(R.string.settings_storage_title),
                subtitle = storageSummary(storageBreakdown),
                onClick = onOpenStorage,
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingsCard {
            if (onOpenUpdates != null) {
                SettingsNavigationRow(
                    icon = Icons.Rounded.SystemUpdate,
                    title = stringResource(R.string.updates_title),
                    subtitle = updateSubtitle ?: stringResource(R.string.updates_summary),
                    onClick = onOpenUpdates,
                    trailing = updateBadgeLabel?.let { label ->
                        { UpdateBadgePill(label) }
                    },
                )
                SettingsDivider()
            }
            SettingsNavigationRow(
                icon = Icons.Rounded.Info,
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
    return lastBackupAt?.let {
        stringResource(
            R.string.settings_backup_summary,
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)),
            schedule.lowercase(),
        )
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
private fun ThemeSwatch() {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(scheme.surface),
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(scheme.primary),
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
