package com.example.frogreader.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.problemSurface

@Composable
internal fun LibraryUpdateBanner(
    offerTitle: String,
    statusLabel: String,
    isReady: Boolean,
    downloadProgress: Float?,
    isFailed: Boolean,
    onClick: () -> Unit,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val lastProgress = rememberLast(downloadProgress) ?: 0f
    val shownProgress = animateFloatAsState(lastProgress.coerceIn(0f, 1f), FrogMotion.fill(.001f), label = "bannerProgress")
    val containerColor by animateColorAsState(if (isFailed) colors.problemSurface else colors.cardSurface, FrogMotion.fade(), label = "containerColor")
    val contentColor = colors.onSurface
    val accentColor by animateColorAsState(if (isFailed) colors.error else colors.primary, FrogMotion.fade(), label = "accentColor")
    val badgeBg by animateColorAsState(when {
        isFailed -> colors.error
        isReady -> colors.primary
        else -> colors.primaryContainer
    }, FrogMotion.fade(), label = "badgeBg")
    val badgeFg by animateColorAsState(when {
        isFailed -> colors.onError
        isReady -> colors.onPrimary
        else -> colors.onPrimaryContainer
    }, FrogMotion.fade(), label = "badgeFg")
    val chevronColor = colors.onSurfaceVariant

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interactionSource),
        shape = SettingsCardShape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 14.dp,
                    top = 10.dp,
                    end = if (onDismiss != null) 4.dp else 14.dp,
                    bottom = 10.dp,
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(badgeBg),
                    contentAlignment = Alignment.Center,
                ) {
                    val mark = when {
                        downloadProgress != null -> null
                        isFailed -> frogIcon(R.drawable.ic_fr_circle_alert)
                        isReady -> frogIcon(R.drawable.ic_fr_circle_arrow_up)
                        else -> frogIcon(R.drawable.ic_fr_download)
                    }
                    Swap(mark) { icon -> when (icon) {
                        null -> {
                            CircularProgressIndicator(
                                progress = { shownProgress.value },
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = badgeFg,
                                trackColor = colors.surfaceContainerHighest,
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = offerTitle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_chevron_right),
                    contentDescription = null,
                    tint = chevronColor,
                    modifier = Modifier.size(20.dp),
                )

                if (onDismiss != null) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(colors.outlineVariant),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = frogIcon(R.drawable.ic_fr_x),
                            contentDescription = stringResource(R.string.updates_close_notice),
                            tint = chevronColor,
                        )
                    }
                }
            }

            Unfolding(downloadProgress != null, gap = 8.dp) {
                LinearProgressIndicator(
                    progress = { shownProgress.value },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = if (onDismiss != null) 10.dp else 0.dp),
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest,
                )
            }
        }
    }
}
