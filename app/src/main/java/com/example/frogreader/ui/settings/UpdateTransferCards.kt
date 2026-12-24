package com.example.frogreader.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.update.UpdateFailure
import com.example.frogreader.data.update.UpdateTransfer
import com.example.frogreader.ui.components.ButtonTone
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.problemSurface
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UpdateTransferHero(
    transfer: UpdateTransfer,
    hasInstallPermission: Boolean,
    onMinimize: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    showActionButton: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val heroStroke = remember(density) {
        Stroke(width = with(density) { 8.dp.toPx() }, cap = StrokeCap.Round)
    }
    val heroTrackStroke = remember(density) {
        Stroke(width = with(density) { 8.dp.toPx() }, cap = StrokeCap.Round)
    }

    when (transfer) {
        is UpdateTransfer.Downloading -> {
            val rawProgress = if (transfer.update.size > 0L) {
                (transfer.bytes.toFloat() / transfer.update.size.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val shownProgress = animateFloatAsState(rawProgress, FrogMotion.fill(.001f), label = "updateDownloadProgress")
            val percent = (rawProgress * 100f).roundToInt().coerceIn(0, 100)
            val downloaded = formatUpdateBytes(transfer.bytes)
            val total = formatUpdateBytes(transfer.update.size)
            val detail = transfer.bytesPerSecond?.takeIf { it > 0L }?.let { speed ->
                stringResource(R.string.updates_progress_speed, downloaded, total, formatUpdateBytes(speed))
            } ?: stringResource(R.string.updates_progress, downloaded, total)

            Surface(
                modifier = modifier.fillMaxWidth(),
                shape = SettingsCardShape,
                color = colors.cardSurface,
                contentColor = colors.onSurface,
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.updates_downloading),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = transfer.update.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )

                    Box(
                        modifier = Modifier.size(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularWavyProgressIndicator(
                            progress = { shownProgress.value },
                            modifier = Modifier.size(180.dp),
                            color = colors.primary,
                            trackColor = colors.surfaceContainerHighest,
                            stroke = heroStroke,
                            trackStroke = heroTrackStroke,
                        )
                        Text(
                            text = stringResource(R.string.updates_download_percent, percent),
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }

                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FrogButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            tone = ButtonTone.PLAIN,
                        ) {
                            Text(stringResource(R.string.updates_cancel_short))
                        }
                        FrogButton(
                            onClick = onMinimize,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            tone = ButtonTone.QUIET,
                        ) {
                            Text(stringResource(R.string.updates_minimize))
                        }
                    }
                }
            }
        }

        is UpdateTransfer.Verifying -> {
            IndeterminateTransferCard(
                title = stringResource(R.string.updates_verifying),
                subtitle = stringResource(R.string.updates_verifying_detail),
                versionTitle = transfer.update.title,
                stroke = heroStroke,
                trackStroke = heroTrackStroke,
                modifier = modifier,
            )
        }

        is UpdateTransfer.Installing -> {
            IndeterminateTransferCard(
                title = stringResource(R.string.updates_waiting_installer),
                subtitle = stringResource(R.string.updates_waiting_installer_detail),
                versionTitle = transfer.update.title,
                stroke = heroStroke,
                trackStroke = heroTrackStroke,
                modifier = modifier,
            )
        }

        is UpdateTransfer.Ready -> {
            val needsPermission = !hasInstallPermission || transfer.installError == UpdateFailure.PERMISSION
            val otherError = transfer.installError?.takeIf { it != UpdateFailure.PERMISSION }

            when {
                otherError != null -> {
                    FailedTransferCard(
                        title = transfer.update.title,
                        message = stringResource(updateFailureMessageRes(otherError)),
                        actionLabel = stringResource(R.string.updates_try_again),
                        onAction = onInstall,
                        showActionButton = showActionButton,
                        modifier = modifier,
                    )
                }
                needsPermission -> {
                    Surface(
                        modifier = modifier.fillMaxWidth(),
                        shape = SettingsCardShape,
                        color = colors.cardSurface,
                        contentColor = colors.onSurface,
                        tonalElevation = 0.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsIconCircle(
                                    icon = frogIcon(R.drawable.ic_fr_shield),
                                    containerColor = colors.primaryContainer,
                                    tint = colors.onPrimaryContainer,
                                )
                                Text(
                                    text = stringResource(R.string.updates_permission_title),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                text = stringResource(R.string.updates_permission_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                            if (showActionButton) {
                                FrogButton(
                                    onClick = onInstall,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.updates_allow_and_install))
                                }
                            }
                        }
                    }
                }
                else -> {
                    Surface(
                        modifier = modifier.fillMaxWidth(),
                        shape = SettingsCardShape,
                        color = colors.cardSurface,
                        contentColor = colors.onSurface,
                        tonalElevation = 0.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsIconCircle(
                                    icon = frogIcon(R.drawable.ic_fr_circle_check),
                                    containerColor = colors.primaryContainer,
                                    tint = colors.onPrimaryContainer,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.updates_ready),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.primary,
                                    )
                                    Text(
                                        text = transfer.update.title,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface,
                                    )
                                }
                            }
                            if (showActionButton) {
                                FrogButton(
                                    onClick = onInstall,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.updates_install_update))
                                }
                            }
                        }
                    }
                }
            }
        }

        is UpdateTransfer.Failed -> {
            FailedTransferCard(
                title = transfer.update.title,
                message = stringResource(updateFailureMessageRes(transfer.reason)),
                actionLabel = stringResource(R.string.updates_retry),
                onAction = onRetry,
                showActionButton = showActionButton,
                modifier = modifier,
            )
        }

        UpdateTransfer.Idle -> Unit
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IndeterminateTransferCard(
    title: String,
    subtitle: String,
    versionTitle: String,
    stroke: Stroke,
    trackStroke: Stroke,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SettingsCardShape,
        color = colors.cardSurface,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = versionTitle,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            CircularWavyProgressIndicator(
                modifier = Modifier.size(140.dp),
                color = colors.primary,
                trackColor = colors.surfaceContainerHighest,
                stroke = stroke,
                trackStroke = trackStroke,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun FailedTransferCard(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    showActionButton: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SettingsCardShape,
        color = colors.problemSurface,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsIconCircle(
                    icon = frogIcon(R.drawable.ic_fr_circle_alert),
                    containerColor = colors.error,
                    tint = colors.onError,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            if (showActionButton) {
                FrogButton(
                    onClick = onAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    tone = ButtonTone.DANGER,
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
