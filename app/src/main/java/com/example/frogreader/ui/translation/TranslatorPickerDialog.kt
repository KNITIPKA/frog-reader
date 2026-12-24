package com.example.frogreader.ui.translation

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.frogreader.R
import com.example.frogreader.data.translation.EXTERNAL_TEXT_ASK_EVERY_TIME
import com.example.frogreader.data.translation.ExternalTextAction
import com.example.frogreader.data.translation.ExternalTextApp
import com.example.frogreader.data.translation.queryExternalTextApps
import com.example.frogreader.data.translation.resolveExternalTextApp
import com.example.frogreader.ui.components.EditorLabel
import com.example.frogreader.ui.components.SheetQuestion
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.sheetRowShape
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.Unfolding
import com.example.frogreader.ui.motion.turnedWhen
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.slideAway
import com.example.frogreader.ui.reader.sheetMaxContentHeight
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@get:StringRes
val ExternalTextAction.titleRes: Int
    get() = when (this) {
        ExternalTextAction.TRANSLATE -> R.string.settings_default_translator
        ExternalTextAction.DEFINE -> R.string.settings_default_dictionary
        ExternalTextAction.SEARCH -> R.string.settings_default_search_app
    }

@get:StringRes
val ExternalTextAction.descriptionRes: Int
    get() = when (this) {
        ExternalTextAction.TRANSLATE -> R.string.external_text_translate_description
        ExternalTextAction.DEFINE -> R.string.external_text_define_description
        ExternalTextAction.SEARCH -> R.string.external_text_search_description
    }

@get:StringRes
val ExternalTextAction.emptyRes: Int
    get() = when (this) {
        ExternalTextAction.TRANSLATE -> R.string.external_text_translate_empty
        ExternalTextAction.DEFINE -> R.string.external_text_define_empty
        ExternalTextAction.SEARCH -> R.string.external_text_search_empty
    }

internal val ExternalTextAction.icon: ImageVector
    @Composable get() = when (this) {
        ExternalTextAction.TRANSLATE -> frogIcon(R.drawable.ic_fr_languages)
        ExternalTextAction.DEFINE -> frogIcon(R.drawable.ic_fr_book_open)
        ExternalTextAction.SEARCH -> frogIcon(R.drawable.ic_fr_search)
    }

@Composable
private fun rememberPackageChangeRevision(context: Context): Int {
    var revision by remember(context) { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                revision++
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        // These are system package broadcasts; RECEIVER_EXPORTED also receives them on API 33+.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return revision
}

private fun queryExternalTextAppsSafe(context: Context, action: ExternalTextAction): List<ExternalTextApp> =
    try {
        queryExternalTextApps(context, action)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: RuntimeException) {
        // Package information can disappear during uninstall or replacement.
        emptyList()
    }

/**
 * Refresh all external text actions together with one shared package receiver and a single IO pass
 * so multi-action settings pages never register duplicate receivers or duplicate PackageManager sweeps.
 */
@Composable
fun rememberAllExternalTextApps(): Map<ExternalTextAction, List<ExternalTextApp>>? {
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val revision = rememberPackageChangeRevision(context)
    var appsByAction by remember(context) {
        mutableStateOf<Map<ExternalTextAction, List<ExternalTextApp>>?>(null)
    }
    LaunchedEffect(context, lifecycle, revision) {
        if (lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
            appsByAction = withContext(Dispatchers.IO) {
                buildMap(ExternalTextAction.entries.size) {
                    for (action in ExternalTextAction.entries) {
                        put(action, queryExternalTextAppsSafe(context, action))
                    }
                }
            }
        }
    }
    return appsByAction
}

/** Refresh on return from another app and while a package changes with this screen open. */
@Composable
fun rememberExternalTextApps(action: ExternalTextAction): List<ExternalTextApp>? {
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val revision = rememberPackageChangeRevision(context)
    var apps by remember(context, action) { mutableStateOf<List<ExternalTextApp>?>(null) }
    LaunchedEffect(context, action, lifecycle, revision) {
        if (lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
            apps = withContext(Dispatchers.IO) {
                queryExternalTextAppsSafe(context, action)
            }
        }
    }
    return apps
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExternalTextAppPickerDialog(
    action: ExternalTextAction,
    selected: String?,
    onChoose: (ExternalTextApp) -> Unit,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    onReset: (() -> Unit)? = null,
    onAskEveryTime: (() -> Unit)? = null,
    apps: List<ExternalTextApp>? = rememberExternalTextApps(action),
) {
    val currentBusy by rememberUpdatedState(busy)
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { target -> target != SheetValue.Hidden || !currentBusy },
    )
    val scope = rememberCoroutineScope()
    var dismissing by remember { mutableStateOf(false) }
    val dismissAnimated: () -> Unit = {
        if (!currentBusy && !dismissing) {
            dismissing = true
            scope.slideAway(sheetState, onDismiss)
        }
    }
    ModalBottomSheet(
        onDismissRequest = { if (!currentBusy) onDismiss() },
        sheetState = sheetState,
        sheetGesturesEnabled = !busy,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.floatingSurface,
        tonalElevation = 0.dp,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = .55f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .35f)),
            )
        },
    ) {
        ExternalTextAppPickerSheetContent(
            action = action,
            apps = apps,
            selected = selected,
            onChoose = onChoose,
            onDismiss = dismissAnimated,
            busy = busy,
            onReset = onReset,
            onAskEveryTime = onAskEveryTime,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = sheetMaxContentHeight())
                .navigationBarsPadding(),
        )
    }
}

/** Shared sheet body so both the live ModalBottomSheet and Compose previews render the exact same layout. */
@Composable
internal fun ExternalTextAppPickerSheetContent(
    action: ExternalTextAction,
    apps: List<ExternalTextApp>?,
    selected: String?,
    onChoose: (ExternalTextApp) -> Unit,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    onReset: (() -> Unit)? = null,
    onAskEveryTime: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    initialOtherAppsExpanded: Boolean = false,
    appIcon: @Composable (ExternalTextApp, Boolean) -> Unit = { app, isSelected ->
        ExternalTextAppIconTile(app = app, fallbackIcon = action.icon, selected = isSelected)
    },
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    val primaryApps = remember(apps) { apps?.filterNot { it.isSecondary }.orEmpty() }
    val secondaryApps = remember(apps) { apps?.filter { it.isSecondary }.orEmpty() }
    val selectedIsSecondary = remember(secondaryApps, selected) {
        secondaryApps.any { resolveExternalTextApp(listOf(it), selected) != null }
    }
    var otherAppsExpanded by remember(action) {
        mutableStateOf(initialOtherAppsExpanded || selectedIsSecondary)
    }
    LaunchedEffect(selectedIsSecondary) {
        if (selectedIsSecondary) otherAppsExpanded = true
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 16.dp),
    ) {
        SheetQuestion(stringResource(action.titleRes), stringResource(action.descriptionRes)) { if (!busy) onDismiss() }

        // Scrollable choices body so expanding "Other apps" or large text sizes never clip items.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .selectableGroup(),
        ) {
            Swap(apps, Modifier.fillMaxWidth(), Alignment.TopStart, contentKey = { it != null }) { apps -> if (apps == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(scheme.sheetControl)
                        .padding(vertical = 28.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 3.dp,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.external_text_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            } else Column {
                if (onAskEveryTime != null) {
                    ExternalTextAskEveryTimeRow(
                        selected = selected == EXTERNAL_TEXT_ASK_EVERY_TIME,
                        enabled = !busy,
                        onClick = {
                            if (selected != EXTERNAL_TEXT_ASK_EVERY_TIME) haptics.tick()
                            onAskEveryTime()
                        },
                    )
                }

                if (apps.isEmpty()) {
                    if (onAskEveryTime != null) Spacer(Modifier.height(12.dp))
                    ExternalTextEmptyCard(action = action)
                } else {
                    val visiblePrimary = primaryApps.ifEmpty { secondaryApps }
                    val collapsibleSecondary = if (primaryApps.isEmpty()) emptyList() else secondaryApps

                    EditorLabel(stringResource(R.string.external_text_installed_apps_section),
                        Modifier.padding(start = 2.dp, top = if (onAskEveryTime != null) 16.dp else 4.dp, bottom = 8.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        visiblePrimary.forEachIndexed { index, app ->
                            val selectedApp = resolveExternalTextApp(listOf(app), selected)
                            val isSelected = selectedApp != null
                            ExternalTextAppChoiceRow(
                                label = app.label,
                                actionLabel = app.actionLabel.takeIf { it != app.label },
                                selected = isSelected,
                                enabled = !busy,
                                onClick = {
                                    if (!isSelected) haptics.tick()
                                    onChoose(selectedApp ?: app)
                                },
                                shape = sheetRowShape(index == 0, index == visiblePrimary.lastIndex),
                                leading = { appIcon(app, isSelected) },
                            )
                        }
                    }

                    if (collapsibleSecondary.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        ExternalTextOtherAppsToggleRow(
                            count = collapsibleSecondary.size,
                            expanded = otherAppsExpanded,
                            onToggle = { otherAppsExpanded = !otherAppsExpanded },
                        )
                        AnimatedVisibility(
                            visible = otherAppsExpanded,
                            enter = FrogMotion.unfold(),
                            exit = FrogMotion.fold(),
                        ) {
                            Column(
                                modifier = Modifier.padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                collapsibleSecondary.forEachIndexed { index, app ->
                                    val selectedApp = resolveExternalTextApp(listOf(app), selected)
                                    val isSelected = selectedApp != null
                                    ExternalTextAppChoiceRow(
                                        label = app.label,
                                        actionLabel = app.actionLabel.takeIf { it != app.label },
                                        selected = isSelected,
                                        enabled = !busy,
                                        onClick = {
                                            if (!isSelected) haptics.tick()
                                            onChoose(selectedApp ?: app)
                                        },
                                        shape = sheetRowShape(index == 0, index == collapsibleSecondary.lastIndex),
                                        leading = { appIcon(app, isSelected) },
                                    )
                                }
                            }
                        }
                    }

                    if (action == ExternalTextAction.TRANSLATE) {
                        Text(
                            text = stringResource(R.string.external_text_process_text_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp),
                        )
                    }
                }
            } }
        }

        Unfolding(onReset != null && selected != null) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = scheme.outlineVariant)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = !busy, role = Role.Button) {
                        haptics.tick()
                        onReset?.invoke()
                    }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_rotate_ccw),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.translator_reset),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = scheme.primary,
                )
            }
        }
    }
}

@Composable
private fun ExternalTextSelectionIndicator(selected: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Swap(selected) { chosen ->
        if (chosen) {
            Icon(
                imageVector = frogIcon(R.drawable.ic_fr_circle_check),
                contentDescription = null,
                tint = scheme.onHighlightSurface,
                modifier = Modifier.size(22.dp),
            )
        } else Spacer(Modifier.size(22.dp))
    }
}

@Composable
private fun ExternalTextAskEveryTimeRow(
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (selected) scheme.highlightSurface else scheme.sheetControl,
        animationSpec = FrogMotion.fade(),
        label = "askEveryTimeContainer",
    )
    val titleColor by animateColorAsState(if (selected) scheme.onHighlightSurface else scheme.onSurface, FrogMotion.fade(), label = "titleColor")
    val subtitleColor by animateColorAsState(if (selected) scheme.onHighlightSurface else scheme.onSurfaceVariant, FrogMotion.fade(), label = "subtitleColor")
    val iconContainer by animateColorAsState(
        if (selected) scheme.onHighlightSurface.copy(alpha = 0.14f) else scheme.highlightSurface,
        FrogMotion.fade(),
        label = "iconContainer",
    )
    val iconTint by animateColorAsState(if (selected) scheme.onHighlightSurface else scheme.onHighlightSurface, FrogMotion.fade(), label = "iconTint")
    val shape = RoundedCornerShape(18.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 58.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = frogIcon(R.drawable.ic_fr_layout_grid),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.external_text_ask_every_time),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = stringResource(R.string.external_text_ask_every_time_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        ExternalTextSelectionIndicator(selected = selected)
    }
}

@Composable
private fun ExternalTextAppChoiceRow(
    label: String,
    actionLabel: String?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    shape: Shape,
    leading: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (selected) scheme.highlightSurface else scheme.sheetControl,
        animationSpec = FrogMotion.fade(),
        label = "appChoiceContainer",
    )
    val titleColor by animateColorAsState(if (selected) scheme.onHighlightSurface else scheme.onSurface, FrogMotion.fade(), label = "titleColor")
    val subtitleColor by animateColorAsState(if (selected) scheme.onHighlightSurface else scheme.onSurfaceVariant, FrogMotion.fade(), label = "subtitleColor")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (actionLabel != null) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        ExternalTextSelectionIndicator(selected = selected)
    }
}

@Composable
private fun ExternalTextOtherAppsToggleRow(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.sheetControl)
            .clickable(role = Role.Button, onClick = onToggle)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = frogIcon(R.drawable.ic_fr_ellipsis),
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.external_text_other_apps, count),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = frogIcon(R.drawable.ic_fr_chevron_down),
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier
                .size(20.dp)
                .turnedWhen(expanded),
        )
    }
}

@Composable
private fun ExternalTextEmptyCard(action: ExternalTextAction) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.sheetControl)
            .padding(horizontal = 20.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(scheme.highlightSurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = null,
                tint = scheme.onHighlightSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(action.emptyRes),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun ExternalTextAppIconTile(
    app: ExternalTextApp,
    fallbackIcon: ImageVector,
    selected: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val manager = LocalContext.current.packageManager
    val pixels = with(LocalDensity.current) { 30.dp.roundToPx() }
    val bitmap by produceState<ImageBitmap?>(null, manager, app.component, pixels) {
        value = withContext(Dispatchers.IO) {
            try {
                val component = requireNotNull(ComponentName.unflattenFromString(app.component))
                manager.getActivityIcon(component).toBitmap(pixels, pixels).asImageBitmap()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) scheme.surfaceContainerLowest else scheme.floatingSurface),
        contentAlignment = Alignment.Center,
    ) {
        Swap(bitmap) { loaded -> if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = null,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(7.dp)),
            )
        } else {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        } }
    }
}
