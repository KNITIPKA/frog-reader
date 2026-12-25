package com.example.frogreader.ui.stats

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frogreader.R
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.model.GoalHistory
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.components.NoteSheet
import com.example.frogreader.ui.components.StatsPeriodBar
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.rememberDirectPages
import com.example.frogreader.ui.dock.DockAccessory
import com.example.frogreader.ui.dock.DockItem
import com.example.frogreader.ui.dock.DockSpec
import com.example.frogreader.ui.dock.ScreenDock
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.TickOnSwipe
import com.example.frogreader.ui.motion.rememberReadyPages
import com.example.frogreader.ui.theme.texturedBackground
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun StatsScreen(
    onBack: () -> Unit,
    onOpenBookReading: ((bookId: String, readingId: String?) -> Unit)? = null,
    viewModel: StatsViewModel = viewModel(factory = StatsViewModel.Factory),
) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val log by viewModel.readingLog.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val goals = settings
    if (goals == null) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
    else Statistics(
        stats = stats,
        log = log,
        today = today,
        history = goals.goalHistory ?: GoalHistory(goals.dailyGoalMinutes, today.toEpochDay()),
        onBack = onBack,
        onOpenBookReading = onOpenBookReading,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Statistics(
    stats: ReadingStats,
    log: List<ReadingLogEntry>,
    today: LocalDate,
    history: GoalHistory,
    onBack: () -> Unit,
    initialPeriod: Period = Period.WEEK,
    initialTab: Int = if (initialPeriod != Period.WEEK) 1 else 0,
    onOpenBookReading: ((bookId: String, readingId: String?) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = initialTab) { 3 }
    val pages = rememberDirectPages(pagerState)
    val tab by remember(pages) { derivedStateOf { pages.target } }
    TickOnSwipe(pagerState)
    var period by rememberSaveable { mutableStateOf(initialPeriod) }
    var selection by rememberSaveable { mutableStateOf<Long?>(null) }

    val defaultTimelineEpoch = remember(stats, today) {
        val latestIso = stats.dailySeconds.entries
            .asSequence()
            .filter { (k, v) -> v > 0L && k <= today.toString() }
            .maxByOrNull { it.key }
            ?.key
        val parsed = latestIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        (parsed ?: today).toEpochDay()
    }
    var timelineRange by rememberSaveable { mutableStateOf(TimelineRange.DAY) }
    var timelineSelection by rememberSaveable { mutableStateOf<Long?>(null) }
    var timelineGrouped by rememberSaveable { mutableStateOf(false) }

    val date = selection?.let(LocalDate::ofEpochDay)?.coerceAtMost(today) ?: today
    val timelineDate = (timelineSelection ?: defaultTimelineEpoch).let(LocalDate::ofEpochDay).coerceAtMost(today)
    val start = period.start(date)
    val summary = remember(stats, log, today, history, period, start) {
        readingSummary(period, start, today, stats, history, log)
    }
    val finished = remember(log) { log.count { it.status == ReadingLogStatus.FINISHED } }
    val locale = Locale.ENGLISH
    val medium = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val shortMonthDay = remember(locale) { DateTimeFormatter.ofPattern("MMM d", locale) }
    val heading = remember(period, start, summary.end, today, locale) {
        val endDisplay = minOf(summary.end, today)
        when (period) {
            Period.WEEK -> {
                val yearSuffix = if (summary.end.year != today.year) ", ${summary.end.year}" else ""
                if (start.month == summary.end.month) {
                    start.format(shortMonthDay) + "–${summary.end.dayOfMonth}" + yearSuffix
                } else {
                    start.format(shortMonthDay) + " – " + summary.end.format(shortMonthDay) + yearSuffix
                }
            }
            Period.MONTH -> start.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
            Period.YEAR -> {
                if (summary.end > today) {
                    "${start.year} · Jan 1 – ${endDisplay.format(shortMonthDay)}"
                } else {
                    start.year.toString()
                }
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    val sessionHistory = rememberStatsHistory(stats, today)

    fun moveActivity(offset: Long) {
        if (offset > 0 && summary.end >= today) return
        val target = period.shift(date, offset)
        selection = if (period.start(target) == period.start(today)) null else target.toEpochDay()
        haptics.detent()
    }

    fun moveTimeline(offset: Long) {
        if (offset > 0 && timelineRange.end(timelineDate) >= today) return
        val target = timelineRange.shift(timelineDate, offset).coerceAtMost(today)
        timelineSelection = target.toEpochDay()
        haptics.detent()
    }

    fun openTimelineAt(targetDay: LocalDate, range: TimelineRange = TimelineRange.DAY, grouped: Boolean = false) {
        timelineRange = range
        timelineSelection = targetDay.coerceAtMost(today).toEpochDay()
        timelineGrouped = grouped
        scope.launch { pages.goTo(2) }
        haptics.tick()
    }

    val density = LocalDensity.current.density
    var drag by remember { mutableFloatStateOf(0f) }
    val swipe = Modifier.draggable(
        orientation = Orientation.Horizontal,
        reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
        state = rememberDraggableState { drag += it },
        onDragStarted = { drag = 0f },
        onDragStopped = { velocity ->
            val offset = swipeOffset(drag / density, velocity / density)
            if (offset != 0L) moveActivity(offset)
        },
    )
    val overviewScroll = rememberScrollState()
    val activityScroll = rememberScrollState()
    val readyPages = rememberReadyPages(pagerState) { overviewScroll.isScrollInProgress || activityScroll.isScrollInProgress }
    fun goToTop() {
        scope.launch { activityScroll.animateScrollTo(0) }
    }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    if (showInfo) {
        val since = LocalDate.ofEpochDay(history.startedOn)
        val earlier = remember(stats, since) { stats.dailySeconds.keys.any { it < since.toString() } }
        val note = if (earlier) stringResource(R.string.stats_goal_estimate, since.format(medium), history.initialMinutes)
        else stringResource(R.string.stats_goal_note)
        NoteSheet(stringResource(R.string.stats_info), onDismiss = { showInfo = false }) {
            Text(stringResource(R.string.stats_log_note))
            Text(stringResource(R.string.stats_comparison))
            Text(note)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.texturedBackground(colors.surface),
            containerColor = Color.Transparent,
            contentColor = colors.onSurface,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                    title = {
                        Text(
                            stringResource(R.string.stats_title),
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(frogIcon(R.drawable.ic_fr_arrow_left), stringResource(R.string.reader_back), Modifier.size(22.dp))
                        }
                    },
                    actions = {
                        AnimatedVisibility(
                            tab == 1 && date != today && (period != Period.YEAR || date.year != today.year),
                            enter = FrogMotion.appear(),
                            exit = FrogMotion.vanish(),
                        ) {
                            TextButton(onClick = {
                                selection = null
                                haptics.detent()
                                goToTop()
                            }) {
                                Text(stringResource(R.string.stats_today))
                            }
                        }
                        IconButton(onClick = { showInfo = true }) {
                            Icon(
                                frogIcon(R.drawable.ic_fr_info),
                                stringResource(R.string.stats_info),
                                Modifier.size(20.dp),
                                tint = colors.onSurfaceVariant,
                            )
                        }
                    },
                )
            },
        ) { padding ->
            // A sideways drag over a chart stays with the chart; anywhere else it turns the page.
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.padding(padding).fillMaxSize(),
                beyondViewportPageCount = readyPages,
                key = { slot -> pages.pageAt(slot) },
            ) { slot ->
                val page = pages.pageAt(slot)
                Box(Modifier.fillMaxSize()) {
                    if (page == 2) Timeline(
                        history = sessionHistory,
                        days = stats.dailySeconds,
                        today = today,
                        range = timelineRange,
                        anchorDate = timelineDate,
                        grouped = timelineGrouped,
                        onGroupedChange = {
                            timelineGrouped = it
                            haptics.tick()
                        },
                        onJumpToDate = { target ->
                            timelineSelection = target.toEpochDay()
                            haptics.detent()
                        },
                        onOpenBookReading = onOpenBookReading,
                    ) else Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(if (page == 0) overviewScroll else activityScroll)
                            .wrapContentWidth()
                            .widthIn(max = 600.dp)
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (page == 0) {
                            Overview(
                                stats = stats,
                                log = log,
                                today = today,
                                records = remember(stats, today, history) { readingRecords(stats, today, history) },
                                finished = finished,
                                history = sessionHistory,
                                onOpenBookReading = onOpenBookReading,
                            )
                            Spacer(Modifier.height(84.dp))
                        } else {
                            ActivitySection(
                                period = period,
                                heading = heading,
                                summary = summary,
                                date = date,
                                today = today,
                                stats = stats,
                                history = history,
                                sessions = sessionHistory?.sessions,
                                swipe = swipe,
                                onDrillIntoMonth = { monthDay ->
                                    selection = monthDay.toEpochDay()
                                    period = Period.MONTH
                                    goToTop()
                                    haptics.tick()
                                },
                                onSelectDay = { tappedDay ->
                                    if (stats.secondsOn(tappedDay) > 0L) {
                                        openTimelineAt(tappedDay, TimelineRange.DAY, grouped = false)
                                    } else if (tappedDay != date) {
                                        selection = if (tappedDay == today) null else tappedDay.toEpochDay()
                                        haptics.tick()
                                    }
                                },
                                onOpenWeekBooks = { weekDay ->
                                    openTimelineAt(weekDay, TimelineRange.WEEK, grouped = true)
                                },
                            )
                            Spacer(Modifier.height(142.dp))
                        }
                    }
                }
            }
        }

        val labels = listOf(R.string.fr_overview, R.string.fr_activity, R.string.fr_timeline)
        val icons = listOf(R.drawable.ic_fr_sparkles, R.drawable.ic_fr_chart_no_axes_column, R.drawable.ic_fr_history)
        ScreenDock(DockSpec(
            items = labels.mapIndexed { index, label ->
                DockItem("stats:$index", frogIcon(icons[index]), stringResource(label), selected = tab == index) {
                    scope.launch { pages.goTo(index) }
                }
            },
            accessory = when (tab) {
                1 -> DockAccessory("activity") {
                    StatsPeriodBar(
                        labels = listOf(
                            stringResource(R.string.stats_week),
                            stringResource(R.string.stats_month),
                            stringResource(R.string.stats_year),
                        ),
                        selected = Period.entries.indexOf(period),
                        onSelect = { idx ->
                            if (period != Period.entries[idx]) haptics.tick()
                            period = Period.entries[idx]
                        },
                        onPrevious = { moveActivity(-1) },
                        onNext = { moveActivity(1) },
                        canNext = summary.end < today,
                        previousDescription = stringResource(R.string.stats_previous),
                        nextDescription = stringResource(R.string.stats_next),
                    )
                }
                2 -> DockAccessory("timeline") {
                    StatsPeriodBar(
                        labels = listOf(
                            stringResource(R.string.stats_day),
                            stringResource(R.string.stats_week),
                            stringResource(R.string.stats_month),
                        ),
                        selected = TimelineRange.entries.indexOf(timelineRange),
                        onSelect = { idx ->
                            if (timelineRange != TimelineRange.entries[idx]) haptics.tick()
                            timelineRange = TimelineRange.entries[idx]
                        },
                        onPrevious = { moveTimeline(-1) },
                        onNext = { moveTimeline(1) },
                        canNext = timelineRange.end(timelineDate) < today,
                        previousDescription = stringResource(R.string.stats_previous),
                        nextDescription = stringResource(R.string.stats_next),
                    )
                }
                else -> null
            },
        ))
    }
}
