package com.example.frogreader.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.example.frogreader.R
import com.example.frogreader.data.model.GitHubUpdate
import com.example.frogreader.data.update.DebugUpdateControls
import com.example.frogreader.data.update.GitHubUpdates
import com.example.frogreader.data.update.UpdateCheckStatus
import com.example.frogreader.data.update.UpdateFailure
import com.example.frogreader.data.update.UpdateState
import com.example.frogreader.data.update.UpdateTransfer
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun rememberInstallUpdate(updates: GitHubUpdates, canPresent: Boolean): () -> Unit {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val state by updates.state.collectAsStateWithLifecycle()
    val confirmation by updates.confirmation.collectAsStateWithLifecycle()
    var permissionReturned by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        permissionReturned = true
    }
    val foreground = canPresent && lifecycle == Lifecycle.State.RESUMED
    LaunchedEffect(foreground, permissionReturned, confirmation, state.autoInstallToken) {
        if (!foreground) return@LaunchedEffect
        if (state.autoInstallToken > 0L) {
            updates.consumeAutoInstallToken()
            if (context.packageManager.canRequestPackageInstalls()) {
                updates.install()
            }
        }
        if (permissionReturned) {
            permissionReturned = false
            if (context.packageManager.canRequestPackageInstalls()) {
                updates.install()
            }
        }
        val intent = updates.takeConfirmation() ?: return@LaunchedEffect
        try {
            context.startActivity(intent)
        } catch (_: RuntimeException) {
            updates.confirmationUnavailable()
        }
    }
    return {
        if (foreground) {
            if (context.packageManager.canRequestPackageInstalls()) {
                updates.install()
            } else {
                try {
                    permissionLauncher.launch(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null)),
                    )
                } catch (_: RuntimeException) {
                    updates.installPermissionUnavailable()
                }
            }
        }
    }
}

private enum class UpdatePageMode {
    ACTIVE_TRANSFER,
    OFFER,
    STATUS,
}

private enum class StickyCtaKind {
    DOWNLOAD,
    ALLOW_AND_INSTALL,
    INSTALL,
    RETRY,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpdateSettingsPage(
    state: UpdateState,
    onBack: () -> Unit,
    onCheck: () -> Unit,
    onAutoCheck: (Boolean) -> Unit,
    onDownload: (GitHubUpdate) -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onMinimize: () -> Unit = onBack,
    debugControls: DebugUpdateControls? = null,
    hasInstallPermissionOverride: Boolean? = null,
) {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val hasInstallPermission = hasInstallPermissionOverride ?: remember(context, lifecycle) {
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    }

    val transfer = state.transfer
    val primaryUpdate = state.primaryUpdate
    val pageMode = when {
        transfer is UpdateTransfer.Downloading ||
            transfer is UpdateTransfer.Verifying ||
            transfer is UpdateTransfer.Installing -> UpdatePageMode.ACTIVE_TRANSFER
        primaryUpdate != null -> UpdatePageMode.OFFER
        else -> UpdatePageMode.STATUS
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val colors = MaterialTheme.colorScheme

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.background,
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.updates_title),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 34.sp,
                            lineHeight = 40.sp,
                            letterSpacing = (-0.2).sp,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = pageMode == UpdatePageMode.OFFER && primaryUpdate != null,
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    initialOffsetY = { it },
                ) + fadeIn(tween(180)),
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    targetOffsetY = { it },
                ) + fadeOut(tween(120)),
            ) {
                val targetUpdate = primaryUpdate ?: return@AnimatedVisibility
                StickyUpdateBottomBar(
                    update = targetUpdate,
                    newerOffer = state.offer?.takeIf {
                        it.versionCode > targetUpdate.versionCode &&
                            (transfer is UpdateTransfer.Ready || transfer is UpdateTransfer.Failed)
                    },
                    transfer = transfer,
                    hasInstallPermission = hasInstallPermission,
                    onDownload = onDownload,
                    onInstall = onInstall,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AnimatedContent(
                targetState = pageMode,
                transitionSpec = {
                    expressiveExpandEnter().togetherWith(expressiveExpandExit())
                },
                label = "updatePageMode",
            ) { mode ->
                when (mode) {
                    UpdatePageMode.ACTIVE_TRANSFER -> {
                        ActiveTransferSection(
                            transfer = transfer,
                            hasInstallPermission = hasInstallPermission,
                            onMinimize = onMinimize,
                            onCancel = onCancel,
                            onInstall = onInstall,
                            onRetry = { primaryUpdate?.let(onDownload) },
                        )
                    }

                    UpdatePageMode.OFFER -> {
                        val update = primaryUpdate
                        if (update != null) {
                            OfferDetailsSection(
                                state = state,
                                update = update,
                                transfer = transfer,
                                hasInstallPermission = hasInstallPermission,
                                onMinimize = onMinimize,
                                onCancel = onCancel,
                                onInstall = onInstall,
                                onDownload = onDownload,
                            )
                        }
                    }

                    UpdatePageMode.STATUS -> {
                        StatusOverviewSection(
                            state = state,
                            onCheck = onCheck,
                        )
                    }
                }
            }

            if (pageMode != UpdatePageMode.ACTIVE_TRANSFER) {
                UpdateSettingsCard(
                    state = state,
                    onCheck = onCheck,
                    onAutoCheck = onAutoCheck,
                )
            }

            if (debugControls != null) {
                DebugUpdateLabCard(
                    state = state,
                    debugControls = debugControls,
                )
            }

            if (pageMode == UpdatePageMode.OFFER && state.installedVersion.isNotBlank()) {
                Text(
                    text = stringResource(R.string.updates_installed_detail, state.installedVersion),
                    modifier = Modifier.padding(start = 8.dp),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ActiveTransferSection(
    transfer: UpdateTransfer,
    hasInstallPermission: Boolean,
    onMinimize: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onRetry: () -> Unit,
) {
    AnimatedContent(
        targetState = transfer,
        contentKey = { current ->
            when (current) {
                is UpdateTransfer.Downloading -> 0
                is UpdateTransfer.Verifying -> 1
                is UpdateTransfer.Installing -> 2
                is UpdateTransfer.Ready -> 3
                is UpdateTransfer.Failed -> 4
                UpdateTransfer.Idle -> 5
            }
        },
        transitionSpec = { fadeIn(tween(200)).togetherWith(fadeOut(tween(150))) },
        label = "activeTransferHero",
    ) { animatedTransfer ->
        UpdateTransferHero(
            transfer = animatedTransfer,
            hasInstallPermission = hasInstallPermission,
            onMinimize = onMinimize,
            onCancel = onCancel,
            onInstall = onInstall,
            onRetry = onRetry,
        )
    }
}

@Composable
private fun OfferDetailsSection(
    state: UpdateState,
    update: GitHubUpdate,
    transfer: UpdateTransfer,
    hasInstallPermission: Boolean,
    onMinimize: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onDownload: (GitHubUpdate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val headerLabel = when (transfer) {
        is UpdateTransfer.Ready -> R.string.updates_ready
        is UpdateTransfer.Failed -> R.string.updates_banner_failed
        else -> R.string.updates_available
    }
    val timelineEntries = remember(update) { buildTimelineItems(update) }
    val newReleases = remember(update.releases) { update.releases.filter { !it.isInstalled } }
    val releaseCount = if (newReleases.isNotEmpty()) newReleases.size else 1
    val categoryCounts = remember(update, newReleases) {
        aggregateCategoryCounts(
            if (newReleases.isNotEmpty()) newReleases.map { it.notes } else listOf(update.notes),
        )
    }
    val fromVersion = state.installedVersion.ifBlank {
        if (state.installedVersionCode > 0L) "v${state.installedVersionCode}" else ""
    }
    val toVersion = update.versionName.ifBlank { update.title }
    val isReadyAndVerified = transfer is UpdateTransfer.Ready && hasInstallPermission && transfer.installError == null
    val needsInlineCallout = (transfer is UpdateTransfer.Ready && !isReadyAndVerified) ||
        transfer is UpdateTransfer.Failed

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsCard {
            ReleaseHeading(
                label = stringResource(headerLabel),
                title = update.title,
                detail = formatReleaseDate(update.publishedAt),
                verifiedBadge = if (isReadyAndVerified) {
                    stringResource(R.string.updates_verified_ready)
                } else {
                    null
                },
                badgeContainer = colors.primaryContainer,
                badgeContent = colors.onPrimaryContainer,
            )
        }

        AnimatedVisibility(
            visible = needsInlineCallout,
            enter = expressiveExpandEnter(),
            exit = expressiveExpandExit(),
        ) {
            if (needsInlineCallout) {
                // Single CTA lives in StickyUpdateBottomBar, so omit duplicate action buttons here.
                UpdateTransferHero(
                    transfer = transfer,
                    hasInstallPermission = hasInstallPermission,
                    onMinimize = onMinimize,
                    onCancel = onCancel,
                    onInstall = onInstall,
                    onRetry = { onDownload(update) },
                    showActionButton = false,
                )
            }
        }

        VersionTransitionCard(
            fromVersion = fromVersion,
            toVersion = toVersion,
            releaseCount = releaseCount,
            categoryCounts = categoryCounts,
        )

        if (timelineEntries.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSectionLabel(stringResource(R.string.updates_timeline_title))
                ReleaseTimelineList(releases = timelineEntries)
            }
        }
    }
}

@Composable
private fun StatusOverviewSection(
    state: UpdateState,
    onCheck: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val checkMessage = checkStatus(state)
    val isError = state.check == UpdateCheckStatus.NETWORK ||
        state.check == UpdateCheckStatus.UNAVAILABLE ||
        state.check == UpdateCheckStatus.RATE_LIMITED

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard {
            val headingLabel = when (state.check) {
                UpdateCheckStatus.CHECKING -> stringResource(R.string.updates_checking)
                UpdateCheckStatus.UP_TO_DATE -> stringResource(R.string.app_name)
                else -> stringResource(R.string.updates_installed_version)
            }
            val headingTitle = when (state.check) {
                UpdateCheckStatus.UP_TO_DATE -> stringResource(R.string.updates_current)
                UpdateCheckStatus.CHECKING -> stringResource(R.string.updates_title)
                else -> state.installedVersion.ifBlank { stringResource(R.string.updates_installed_version) }
            }
            val detail = when (state.check) {
                UpdateCheckStatus.UP_TO_DATE -> state.installedVersion.takeIf { it.isNotBlank() }?.let {
                    stringResource(R.string.updates_up_to_date_detail, it)
                }
                else -> state.installedVersion.takeIf { it.isNotBlank() }
            }
            ReleaseHeading(
                label = headingLabel,
                title = headingTitle,
                detail = detail,
            )
            if (state.check == UpdateCheckStatus.CHECKING) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                )
            }
        }

        if (isError && checkMessage != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = SettingsCardShape,
                color = colors.errorContainer,
                contentColor = colors.onErrorContainer,
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsIconCircle(
                            icon = Icons.Rounded.CloudOff,
                            containerColor = colors.error,
                            tint = colors.onError,
                        )
                        Text(
                            text = checkMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onErrorContainer,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    Button(
                        onClick = onCheck,
                        enabled = state.initialized && state.check != UpdateCheckStatus.CHECKING,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.updates_try_again))
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateSettingsCard(
    state: UpdateState,
    onCheck: () -> Unit,
    onAutoCheck: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SettingsSectionLabel(stringResource(R.string.updates_settings_section))
        SettingsCard {
            val lastChecked = state.checkedAt?.let { stringResource(R.string.updates_last_checked, formatTime(it)) }
                ?: stringResource(R.string.updates_never_checked)
            SettingsNavigationRow(
                icon = Icons.Rounded.Refresh,
                title = stringResource(R.string.updates_check),
                subtitle = lastChecked,
                onClick = onCheck,
                enabled = state.initialized && state.check != UpdateCheckStatus.CHECKING,
                showChevron = false,
            )
            if (state.check == UpdateCheckStatus.CHECKING) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            SettingsDivider()
            SettingsSwitchRow(
                icon = Icons.Rounded.Schedule,
                title = stringResource(R.string.updates_auto_check),
                subtitle = stringResource(R.string.updates_auto_check_summary),
                checked = state.autoCheck,
                onCheckedChange = onAutoCheck,
                enabled = state.initialized,
            )
        }
    }
}

@Composable
private fun StickyUpdateBottomBar(
    update: GitHubUpdate,
    newerOffer: GitHubUpdate?,
    transfer: UpdateTransfer,
    hasInstallPermission: Boolean,
    onDownload: (GitHubUpdate) -> Unit,
    onInstall: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme

    val ctaKind = when (transfer) {
        is UpdateTransfer.Ready -> {
            if (!hasInstallPermission || transfer.installError == UpdateFailure.PERMISSION) {
                StickyCtaKind.ALLOW_AND_INSTALL
            } else {
                StickyCtaKind.INSTALL
            }
        }
        is UpdateTransfer.Failed -> StickyCtaKind.RETRY
        else -> StickyCtaKind.DOWNLOAD
    }
    val ctaAction: () -> Unit = when (ctaKind) {
        StickyCtaKind.ALLOW_AND_INSTALL, StickyCtaKind.INSTALL -> onInstall
        StickyCtaKind.RETRY, StickyCtaKind.DOWNLOAD -> ({ onDownload(update) })
    }
    val ctaLabel = when (ctaKind) {
        StickyCtaKind.ALLOW_AND_INSTALL -> stringResource(R.string.updates_allow_and_install)
        StickyCtaKind.INSTALL -> stringResource(R.string.updates_install_update)
        StickyCtaKind.RETRY -> stringResource(R.string.updates_retry)
        StickyCtaKind.DOWNLOAD -> {
            val size = formatUpdateBytes(update.size)
            stringResource(R.string.updates_download_size, size)
        }
    }
    val ctaIcon: ImageVector = when (ctaKind) {
        StickyCtaKind.ALLOW_AND_INSTALL -> Icons.Rounded.Security
        StickyCtaKind.INSTALL -> Icons.Rounded.SystemUpdate
        StickyCtaKind.RETRY -> Icons.Rounded.Refresh
        StickyCtaKind.DOWNLOAD -> Icons.Rounded.Download
    }

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "stickyCtaScale",
    )
    val buttonCorner by animateDpAsState(
        targetValue = if (pressed) 16.dp else 26.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "stickyCtaCorner",
    )

    Surface(
        color = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = colors.outlineVariant)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = ctaAction,
                    interactionSource = interactionSource,
                    shape = RoundedCornerShape(buttonCorner),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .graphicsLayer {
                            scaleX = buttonScale
                            scaleY = buttonScale
                        },
                ) {
                    AnimatedContent(
                        targetState = ctaKind to ctaLabel,
                        transitionSpec = {
                            fadeIn(tween(180)).togetherWith(fadeOut(tween(120)))
                        },
                        label = "stickyCtaContent",
                    ) { (_, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = ctaIcon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(label)
                        }
                    }
                }
                if (newerOffer != null) {
                    val newerSize = formatUpdateBytes(newerOffer.size)
                    OutlinedButton(
                        onClick = { onDownload(newerOffer) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text("${newerOffer.title} · ${stringResource(R.string.updates_download_size, newerSize)}")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DebugUpdateLabCard(
    state: UpdateState,
    debugControls: DebugUpdateControls,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = ExpressiveChevronSpring,
        label = "debugLabChevronRotation",
    )
    val expandState = stringResource(if (expanded) R.string.updates_expanded else R.string.updates_collapsed)
    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(debugControls::importLocalApk)
    }
    val folderPath = remember(context) {
        context.getExternalFilesDir("debug-updates")?.absolutePath
            ?: "Android/data/${context.packageName}/files/debug-updates"
    }

    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = expandState }
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsIconCircle(
                icon = Icons.Rounded.BugReport,
                containerColor = colors.tertiaryContainer,
                tint = colors.onTertiaryContainer,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.updates_debug_lab_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                )
                Text(
                    text = state.debugLocalApkName?.let {
                        stringResource(R.string.updates_debug_detected_apk, it)
                    } ?: stringResource(R.string.updates_debug_lab_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.rotate(chevronRotation),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expressiveExpandEnter(),
            exit = expressiveExpandExit(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                HorizontalDivider(color = colors.outlineVariant)

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceContainerLow,
                    tonalElevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.updates_debug_folder, folderPath),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = state.debugLocalApkName?.let {
                                    stringResource(R.string.updates_debug_detected_apk, it)
                                } ?: stringResource(R.string.updates_debug_no_apk),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.debugLocalApkName != null) {
                                TextButton(onClick = debugControls::clearLocalApk) {
                                    Text(stringResource(R.string.updates_debug_clear_apk))
                                }
                            }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.updates_debug_pick_apk))
                    }
                    OutlinedButton(
                        onClick = debugControls::scanLocalDirectory,
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.updates_debug_scan_folder))
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.updates_debug_speed),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val speedOptions = listOf(
                            0f to stringResource(R.string.updates_debug_speed_instant),
                            2f to stringResource(R.string.updates_debug_speed_2),
                            8f to stringResource(R.string.updates_debug_speed_8),
                        )
                        speedOptions.forEach { (speed, label) ->
                            FilterChip(
                                selected = abs(state.debugSimulatedSpeedMbps - speed) < 0.1f,
                                onClick = { debugControls.setSimulatedSpeedMbps(speed) },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.updates_debug_simulate_status),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val statuses = listOf(
                            UpdateCheckStatus.AVAILABLE to "Available",
                            UpdateCheckStatus.UP_TO_DATE to "Up to date",
                            UpdateCheckStatus.NETWORK to "Offline",
                            UpdateCheckStatus.RATE_LIMITED to "Rate limit",
                            UpdateCheckStatus.UNAVAILABLE to "Error",
                        )
                        statuses.forEach { (status, label) ->
                            FilterChip(
                                selected = state.check == status,
                                onClick = { debugControls.simulateCheckStatus(status) },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.updates_debug_simulate_error),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        UpdateFailure.entries.forEach { failure ->
                            AssistChip(
                                onClick = { debugControls.simulateFailure(failure) },
                                label = { Text(failure.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = debugControls::resetAllState,
                    border = BorderStroke(1.dp, colors.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp),
                ) {
                    Text(stringResource(R.string.updates_debug_reset))
                }
            }
        }
    }
}

@Composable
private fun ReleaseHeading(
    label: String,
    title: String,
    detail: String? = null,
    verifiedBadge: String? = null,
    badgeContainer: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primaryContainer,
    badgeContent: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, top = 20.dp, end = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = colors.primary)
            Text(
                title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onSurface,
            )
            if (!detail.isNullOrEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (!verifiedBadge.isNullOrEmpty()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeContainer,
                    contentColor = badgeContent,
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = verifiedBadge,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
            }
        }
        // The adaptive launcher artwork has transparent safety margins around the frog.
        Image(painterResource(R.mipmap.ic_frogus_foreground), null, Modifier.size(70.dp).scale(1.6f))
    }
}

@Composable
private fun checkStatus(state: UpdateState): String? = when (state.check) {
    UpdateCheckStatus.IDLE -> null
    UpdateCheckStatus.CHECKING -> stringResource(R.string.updates_checking)
    UpdateCheckStatus.UP_TO_DATE, UpdateCheckStatus.AVAILABLE -> null
    UpdateCheckStatus.NETWORK -> stringResource(R.string.updates_check_network_error)
    UpdateCheckStatus.UNAVAILABLE -> stringResource(R.string.updates_check_error)
    UpdateCheckStatus.RATE_LIMITED -> stringResource(
        R.string.updates_rate_limited,
        formatTime(state.retryAt ?: state.checkedAt ?: 0L),
    )
}

private fun formatTime(millis: Long, locale: Locale = appUiLocale()): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(millis))

private fun buildTimelineItems(update: GitHubUpdate): List<TimelineReleaseItem> {
    if (update.releases.isEmpty()) {
        return listOf(
            TimelineReleaseItem(
                key = "single-${update.assetId}-${update.versionCode}",
                title = update.versionName.ifBlank { update.title },
                notes = update.notes,
                publishedAt = update.publishedAt,
                isLatest = true,
                isPrerelease = update.prerelease,
                isInstalled = false,
            ),
        )
    }
    return update.releases.mapIndexed { index, entry ->
        TimelineReleaseItem(
            key = "${entry.tagName}-${entry.versionCode ?: index}",
            title = entry.title.ifBlank { entry.tagName },
            notes = entry.notes,
            publishedAt = entry.publishedAt,
            isLatest = index == 0 && !entry.isInstalled,
            isPrerelease = entry.prerelease,
            isInstalled = entry.isInstalled,
        )
    }
}

private fun aggregateCategoryCounts(notesList: List<String>): Map<ReleaseCategory, Int> {
    val totals = mutableMapOf<ReleaseCategory, Int>()
    notesList.forEach { notes ->
        val parsed = UpdateChangelogParser.parse(notes)
        parsed.sections.forEach { section ->
            totals[section.category] = (totals[section.category] ?: 0) + section.items.size
        }
    }
    return totals
}
