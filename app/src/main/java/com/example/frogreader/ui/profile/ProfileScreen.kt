package com.example.frogreader.ui.profile

import android.graphics.Bitmap
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.ui.components.OnePhrase
import com.example.frogreader.ui.components.showMessage
import com.example.frogreader.ui.components.MessageTone
import com.example.frogreader.ui.components.FrogSnackbarHost
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.dock.DockPage
import com.example.frogreader.ui.library.FrogHeaderContent
import com.example.frogreader.ui.library.libraryHeaderCorner
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.stats.readingTime
import com.example.frogreader.ui.theme.texturedBackground
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.librarySurface
import com.example.frogreader.ui.theme.onHighlightSurface
import java.time.LocalDate
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    contentPadding: PaddingValues = PaddingValues(),
    onOpenSettings: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenAchievements: (() -> Unit)? = null,
    onOpenQuotesAndBookmarks: () -> Unit = {},
    onOpenReadingQueue: () -> Unit = {},
    onOpenReadingLog: () -> Unit = {},
    isActive: Boolean = true,
    settingsHasBadge: Boolean = false,
    viewModel: ProfileViewModel = viewModel(factory = ProfileViewModel.Factory),
) {
    val loadedSettings by viewModel.settings.collectAsStateWithLifecycle()
    val nameSaveError by viewModel.nameSaveError.collectAsStateWithLifecycle()
    val nameSaveErrorMessage = stringResource(R.string.profile_save_error)
    val snackbar = remember { SnackbarHostState() }
    val notificationScope = rememberCoroutineScope()
    LaunchedEffect(nameSaveError, nameSaveErrorMessage) {
        if (nameSaveError) {
            viewModel.dismissNameSaveError()
            notificationScope.launch {
                snackbar.showMessage(nameSaveErrorMessage, MessageTone.PROBLEM, duration = SnackbarDuration.Long)
            }
        }
    }
    val books by viewModel.books.collectAsStateWithLifecycle()
    val readingQueue by viewModel.readingQueue.collectAsStateWithLifecycle()
    val readingLog by viewModel.readingLog.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val nowMillis by viewModel.nowMillis.collectAsStateWithLifecycle()
    val statsLoaded by viewModel.statsLoaded.collectAsStateWithLifecycle()
    val avatar by viewModel.avatar.collectAsStateWithLifecycle()
    val avatarEditor by viewModel.avatarEditor.collectAsStateWithLifecycle()
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(viewModel::chooseAvatar)
    }
    val onPickAvatar = {
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    Box(Modifier.fillMaxSize().texturedBackground(MaterialTheme.colorScheme.surface)) {
        ProfileDashboard(
            settings = loadedSettings ?: AppSettings(), books = books, stats = stats, today = today, avatar = avatar,
            nowMillis = nowMillis,
            readingQueueCount = readingQueue.size,
            readingQueueReadyCount = remember(readingQueue) { readingQueue.count { it.attachment?.fileName != null } },
            readingLogCount = readingLog.size,
            contentPadding = contentPadding,
            isActive = isActive,
            settingsHasBadge = settingsHasBadge,
            onOpenSettings = onOpenSettings,
            onOpenSearch = onOpenSearch,
            onOpenStats = onOpenStats,
            onOpenAchievements = onOpenAchievements,
            onOpenQuotesAndBookmarks = onOpenQuotesAndBookmarks, onOpenReadingQueue = onOpenReadingQueue, onOpenReadingLog = onOpenReadingLog,
            onPickAvatar = onPickAvatar, onSaveGoal = viewModel::saveDailyGoal,
            onSaveName = viewModel::updateName,
            ready = loadedSettings != null && statsLoaded,
        )
        FrogSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)
            .padding(bottom = contentPadding.calculateBottomPadding() + 16.dp))
        DockPage(stringResource(R.string.profile_photo_adjust), avatarEditor.takeIf { it.visible }, viewModel::dismissAvatarEditor) { editing ->
            AvatarEditor(editing, viewModel::dismissAvatarEditor, onPickAvatar, viewModel::saveAvatar)
        }
    }

    // The photo page is dark in every theme, and so is what lies under the status bar.
    val activity = LocalActivity.current
    val light = MaterialTheme.colorScheme.surface.luminance() > .5f
    var darkened by remember { mutableStateOf(false) }
    LaunchedEffect(avatarEditor.visible, light) {
        if (!avatarEditor.visible && !darkened) return@LaunchedEffect
        darkened = avatarEditor.visible
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light && !darkened
            isAppearanceLightNavigationBars = light && !darkened
        }
    }
    val haptics = LocalFrogHaptics.current
    var wasSaving by remember { mutableStateOf(false) }
    LaunchedEffect(avatarEditor) {
        if (wasSaving && !avatarEditor.saving) if (avatarEditor.error == null) haptics.confirm() else haptics.reject()
        wasSaving = avatarEditor.saving
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileDashboard(
    settings: AppSettings,
    books: List<Book>,
    stats: ReadingStats,
    today: LocalDate,
    avatar: Bitmap?,
    nowMillis: Long = System.currentTimeMillis(),
    readingQueueCount: Int = 0,
    readingLogCount: Int? = null,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenSettings: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenAchievements: (() -> Unit)? = null,
    onOpenQuotesAndBookmarks: () -> Unit = {},
    onOpenReadingQueue: () -> Unit = {},
    onOpenReadingLog: () -> Unit = {},
    onPickAvatar: () -> Unit = {},
    onSaveName: (String) -> Unit = {},
    onSaveGoal: suspend (Int) -> Unit = {},
    isActive: Boolean = true,
    settingsHasBadge: Boolean = false,
    readingQueueReadyCount: Int = readingQueueCount,
    ready: Boolean = true,
) {
    val known = animateFloatAsState(if (ready) 1f else 0f, FrogMotion.fadeAlpha, label = "profile known")
    val readSeconds = remember(stats) { stats.dailySeconds.values.sum() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var nameEditorBounds by remember { mutableStateOf<Rect?>(null) }
    var dashboardPosition by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
            .onGloballyPositioned { dashboardPosition = it.positionInRoot() }
            .pointerInput(focusManager, keyboard) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val bounds = nameEditorBounds
                    if (bounds != null && !bounds.contains(down.position + dashboardPosition)) {
                        // Buttons and empty space do not necessarily take focus.
                        // Observe without consuming, so their own action still runs.
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }
                }
            },
    ) {
        val systemPadding = WindowInsets.systemBarsIgnoringVisibility
            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal).asPaddingValues()
        val bottomInset = contentPadding.calculateBottomPadding()
        val compact = maxHeight - systemPadding.calculateTopPadding() - bottomInset < 760.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            FrogHeaderContent(
                query = "",
                onQueryChange = {},
                searchHint = stringResource(R.string.profile_search_hint),
                searchEnabled = false,
                searchShape = RoundedCornerShape(libraryHeaderCorner(settings.viewMode, settings.libraryColumns)),
                onSearchClick = onOpenSearch,
                onOpenSettings = onOpenSettings,
                settingsHasBadge = settingsHasBadge,
                controlColor = MaterialTheme.colorScheme.librarySurface,
            ) {
                ProfileCard(
                    name = settings.profileName,
                    avatar = avatar,
                    readingStyle = remember(stats, today) { profileReadingStyle(stats, today) },
                    lastReadAtMillis = stats.lastReadAtMillis,
                    nowMillis = nowMillis,
                    onPickAvatar = onPickAvatar,
                    onSaveName = onSaveName,
                    onNameEditorBoundsChanged = { nameEditorBounds = it },
                    isActive = isActive,
                    avatarSet = !ready || settings.profileAvatarBase64 != null,
                    contentAlpha = { known.value },
                )
            }
            Column(
                modifier = Modifier.graphicsLayer { alpha = known.value }.padding(WindowInsets.systemBarsIgnoringVisibility
                    .only(WindowInsetsSides.Horizontal).asPaddingValues())
                    .padding(horizontal = 16.dp).padding(top = 3.dp, bottom = 12.dp + bottomInset),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                ReadingActivityCard(
                    stats = stats,
                    today = today,
                    goalMinutes = settings.dailyGoalMinutes,
                    history = settings.goalHistory,
                    onSaveGoal = onSaveGoal,
                    compact = compact,
                    ready = ready,
                )
                val quoteCount = remember(books) { books.sumOf { it.quotes.size } }
                val bookmarkCount = remember(books) { books.sumOf { it.bookmarks.size } }
                val finishedBooks = remember(books) { books.count { it.status == ReadingStatus.FINISHED } }
                val finishedCount = readingLogCount ?: finishedBooks
                ProfileHighlights(readSeconds, finishedBooks,
                    onOpenAchievements, onOpenStats)
                androidx.compose.foundation.layout.Spacer(Modifier.height(5.dp))
                ProfileSectionsCard(
                    quotes = quoteCount,
                    bookmarks = bookmarkCount,
                    toRead = readingQueueCount,
                    finished = finishedCount,
                    onOpenQuotesAndBookmarks = onOpenQuotesAndBookmarks,
                    onOpenReadingQueue = onOpenReadingQueue,
                    onOpenReadingLog = onOpenReadingLog,
                    compact = compact,
                    readyToRead = readingQueueReadyCount,
                )
            }
        }
        if (bottomInset > 0.dp) {
            val canvasSurface = MaterialTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bottomInset + 22.dp)
                    .drawBehind {
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.45f to canvasSurface.copy(alpha = 0.72f),
                                1f to canvasSurface,
                            ),
                        )
                    },
            )
        }
    }
}

// Use completed days only so a few minutes today cannot change the tagline mid-session.
internal fun profileReadingStyle(stats: ReadingStats, today: LocalDate): Int {
    val days = (1L..28L).map { today.minusDays(it) }.filter { stats.secondsOn(it) > 0 }
    if (days.size < 3) return R.string.profile_style_chapter
    val seconds = days.sumOf { stats.secondsOn(it) }
    val weekend = days.filter { it.dayOfWeek.value >= 6 }.sumOf { stats.secondsOn(it) }
    return when {
        weekend > seconds / 2 -> R.string.profile_style_weekend
        seconds / days.size < 15 * 60 -> R.string.profile_style_sprint
        else -> R.string.profile_style_chapter
    }
}

@Composable
internal fun ProfileCard(
    name: String,
    avatar: Bitmap?,
    onSaveName: (String) -> Unit,
    onPickAvatar: () -> Unit,
    readingStyle: Int,
    lastReadAtMillis: Long? = null,
    nowMillis: Long = System.currentTimeMillis(),
    onNameEditorBoundsChanged: (Rect?) -> Unit = {},
    isActive: Boolean = true,
    avatarSet: Boolean = avatar != null,
    contentAlpha: () -> Float = { 1f },
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var nameEditRequested by rememberSaveable { mutableStateOf(false) }
    val changeAvatarLabel = stringResource(R.string.profile_photo_change)
    Surface(
        shape = RoundedCornerShape(24.dp, 24.dp, 6.dp, 6.dp),
        color = scheme.cardSurface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.graphicsLayer { alpha = contentAlpha() }.fillMaxWidth().heightIn(min = 99.dp)
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileAvatar(name, avatar, changeAvatarLabel, known = !avatarSet || avatar != null,
                modifier = Modifier.size(60.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = changeAvatarLabel, onClick = onPickAvatar))
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                ProfileName(
                    name = name,
                    onSave = onSaveName,
                    modifier = Modifier.fillMaxWidth(),
                    maxHeight = 56.dp,
                    editRequested = nameEditRequested,
                    onEditRequestHandled = { nameEditRequested = false },
                    onEditorBoundsChanged = onNameEditorBoundsChanged,
                    isActive = isActive,
                )
                Text(stringResource(readingStyle), color = scheme.primary, fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ProfileLastRead(lastReadAtMillis, nowMillis)
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                    Icon(frogIcon(R.drawable.ic_fr_ellipsis_vertical), stringResource(R.string.profile_more), Modifier.size(19.dp), tint = scheme.onSurfaceVariant)
                }
                ProfileOptionsMenu(menuOpen, { menuOpen = false }, onChangeName = { nameEditRequested = true }, onChangeAvatar = onPickAvatar)
            }
        }
    }
}

@Composable
private fun ProfileHighlights(
    readSeconds: Long,
    finished: Int,
    onOpenAchievements: (() -> Unit)?,
    onOpenStats: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (stats in listOf(false, true)) {
            val action = if (stats) onOpenStats else onOpenAchievements
            val ink = if (action == null) scheme.onSurfaceVariant else scheme.onSurface
            val press = remember { MutableInteractionSource() }
            Column(
                Modifier.weight(1f).fillMaxHeight().pressScale(press)
                    .clip(if (stats) RoundedCornerShape(6.dp, 6.dp, 24.dp, 6.dp)
                        else RoundedCornerShape(6.dp, 6.dp, 6.dp, 24.dp))
                    .background(scheme.cardSurface)
                    .then(if (action == null) Modifier else Modifier.clickable(press, LocalIndication.current, role = Role.Button, onClick = action))
                    .heightIn(min = 126.dp).padding(horizontal = 15.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(
                        Modifier.size(36.dp).background(
                            if (stats) scheme.highlightSurface else scheme.cardInsetSurface,
                            RoundedCornerShape(11.dp),
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            frogIcon(if (stats) R.drawable.ic_fr_chart_column else R.drawable.ic_fr_trophy),
                            null,
                            Modifier.size(19.dp),
                            tint = if (stats) scheme.onHighlightSurface else ink,
                        )
                    }
                    Text(
                        stringResource(if (stats) R.string.profile_stats else R.string.profile_trophies),
                        Modifier.weight(1f),
                        color = ink,
                        fontWeight = if (stats) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(11.sp, 15.sp, .5.sp),
                    )
                    if (stats) {
                        Icon(
                            frogIcon(R.drawable.ic_fr_chevron_right),
                            null,
                            Modifier.size(18.dp),
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (stats) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        OnePhrase { Row(verticalAlignment = Alignment.Bottom) {
                            val total = if (readSeconds >= 3600) stringResource(R.string.profile_goal_hours, readSeconds / 3600)
                                else readingTime(readSeconds)
                            Text(
                                total,
                                Modifier.weight(1f, fill = false),
                                maxLines = 1,
                                autoSize = TextAutoSize.StepBased(14.sp, 24.sp, .5.sp),
                                color = scheme.primary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                            )
                            Text(
                                stringResource(R.string.profile_all_time),
                                Modifier.padding(start = 5.dp, bottom = 2.dp),
                                color = scheme.onSurfaceVariant,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        } }
                        Text(
                            pluralStringResource(R.plurals.profile_finished, finished, finished),
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(
                            Modifier
                                .background(scheme.cardInsetSurface, CircleShape)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(
                                stringResource(R.string.profile_coming_soon),
                                color = scheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        Text(
                            stringResource(R.string.profile_milestones),
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun profileIconColor(): Color = with(MaterialTheme.colorScheme) {
    lerp(cardInsetSurface, primary, .16f)
}
