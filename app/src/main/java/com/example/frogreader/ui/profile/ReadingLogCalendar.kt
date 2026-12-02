package com.example.frogreader.ui.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.floatingSurface
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private val fullDateFormatters = ConcurrentHashMap<Locale, DateTimeFormatter>()

private fun fullDateFormatter(locale: Locale): DateTimeFormatter =
    fullDateFormatters.computeIfAbsent(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(it)
    }

internal enum class ReadingCalendarPanel { DAYS, MONTHS, YEARS }

internal val readingLogCalendarMonths: List<List<Int>> = (1..12).chunked(3)

@Composable
internal fun ReadingLogCalendar(
    year: Int,
    month: Int,
    selectedDate: ReadingLogDate?,
    panel: ReadingCalendarPanel,
    changePanel: (ReadingCalendarPanel) -> Unit,
    changePeriod: (Int, Int) -> Unit,
    changeDay: (ReadingLogDate) -> Unit,
    today: LocalDate = LocalDate.now(),
    anchorDate: ReadingLogDate? = null,
    isEndDate: Boolean = false,
) {
    val regionLocale = LocalLocale.current.platformLocale
    val locale = readingLogUiLocale(regionLocale)
    val monthNames = remember(locale) { Month.entries.map { it.getDisplayName(TextStyle.FULL_STANDALONE, locale) } }
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val gridHeight = (292.dp * fontScale).coerceAtLeast(288.dp)

    val minYm = remember(year) { YearMonth.of(minOf(1900, year), 1) }
    val maxYm = remember(today) { YearMonth.from(today) }
    val pageCount = remember(minYm, maxYm) {
        (ChronoUnit.MONTHS.between(minYm, maxYm).toInt() + 1).coerceAtLeast(1)
    }
    val targetPage = remember(year, month, minYm, pageCount) {
        ChronoUnit.MONTHS.between(minYm, YearMonth.of(year, month)).toInt().coerceIn(0, pageCount - 1)
    }
    val pagerState = rememberPagerState(initialPage = targetPage) { pageCount }

    LaunchedEffect(targetPage, panel) {
        if (panel == ReadingCalendarPanel.DAYS && pagerState.currentPage != targetPage) {
            pagerState.scrollToPage(targetPage)
        }
    }

    val currentYear by rememberUpdatedState(year)
    val currentMonth by rememberUpdatedState(month)
    val currentChangePeriod by rememberUpdatedState(changePeriod)
    LaunchedEffect(pagerState, minYm, panel) {
        if (panel != ReadingCalendarPanel.DAYS) return@LaunchedEffect
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val settledYm = minYm.plusMonths(settled.toLong())
                if (settledYm.year != currentYear || settledYm.monthValue != currentMonth) {
                    currentChangePeriod(settledYm.year, settledYm.monthValue)
                }
            }
    }

    val visibleYm = if (panel == ReadingCalendarPanel.DAYS) {
        minYm.plusMonths(pagerState.currentPage.toLong())
    } else {
        YearMonth.of(year, month)
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PeriodChip(
                    text = monthNames[visibleYm.monthValue - 1],
                    expanded = panel == ReadingCalendarPanel.MONTHS,
                    onClick = {
                        if (panel == ReadingCalendarPanel.DAYS && (visibleYm.year != year || visibleYm.monthValue != month)) {
                            changePeriod(visibleYm.year, visibleYm.monthValue)
                        }
                        changePanel(if (panel == ReadingCalendarPanel.MONTHS) ReadingCalendarPanel.DAYS else ReadingCalendarPanel.MONTHS)
                    },
                    modifier = Modifier.weight(1f, fill = false),
                )
                PeriodChip(
                    text = visibleYm.year.toString(),
                    expanded = panel == ReadingCalendarPanel.YEARS,
                    onClick = {
                        if (panel == ReadingCalendarPanel.DAYS && (visibleYm.year != year || visibleYm.monthValue != month)) {
                            changePeriod(visibleYm.year, visibleYm.monthValue)
                        }
                        changePanel(if (panel == ReadingCalendarPanel.YEARS) ReadingCalendarPanel.DAYS else ReadingCalendarPanel.YEARS)
                    },
                )
            }

            if (panel == ReadingCalendarPanel.DAYS) {
                val canPrev = pagerState.currentPage > 0
                val canNext = pagerState.currentPage < pageCount - 1
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PeriodStepButton(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        description = stringResource(R.string.reading_log_previous_month),
                        enabled = canPrev,
                        onClick = {
                            if (canPrev) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                            }
                        },
                    )
                    PeriodStepButton(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        description = stringResource(R.string.reading_log_next_month),
                        enabled = canNext,
                        onClick = {
                            if (canNext) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            }
                        },
                    )
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(gridHeight)) {
            when (panel) {
                ReadingCalendarPanel.MONTHS -> {
                    Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.TopCenter) {
                        ReadingLogMonthGrid(
                            year = year,
                            selectedMonth = month,
                            today = today,
                            locale = locale,
                            onSelectMonth = { selected ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                changePeriod(year, selected)
                                changePanel(ReadingCalendarPanel.DAYS)
                            },
                        )
                    }
                }
                ReadingCalendarPanel.YEARS -> {
                    ReadingLogYearWheel(
                        selectedYear = year,
                        currentYear = today.year,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp),
                        onYearChanged = { chosenYear ->
                            val period = readingLogCalendarPeriod(chosenYear, month, today)
                            changePeriod(period.year, period.monthValue)
                        },
                        onYearConfirmed = { chosenYear ->
                            val period = readingLogCalendarPeriod(chosenYear, month, today)
                            changePeriod(period.year, period.monthValue)
                            changePanel(ReadingCalendarPanel.DAYS)
                        },
                    )
                }
                ReadingCalendarPanel.DAYS -> {
                    val firstWeekday = remember(regionLocale) { WeekFields.of(regionLocale).firstDayOfWeek }
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val dayCellWidth = ((maxWidth - 32.dp) / 7).coerceAtLeast(0.dp)
                        val markerSize = minOf(dayCellWidth, 38.dp * fontScale)
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            beyondViewportPageCount = 1,
                            key = { page -> minYm.plusMonths(page.toLong()).let { it.year * 12 + it.monthValue } },
                        ) { page ->
                            val pageYm = minYm.plusMonths(page.toLong())
                            CalendarDays(
                                year = pageYm.year,
                                month = pageYm.monthValue,
                                selectedDate = selectedDate,
                                anchorDate = anchorDate,
                                isEndDate = isEndDate,
                                locale = locale,
                                firstDay = firstWeekday,
                                today = today,
                                fontScale = fontScale,
                                markerSize = markerSize,
                                changeDay = { day ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    changeDay(day)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodChip(
    text: String,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(180),
        label = "CalendarPeriodChevron",
    )
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 36.dp)
            .semantics { selected = expanded },
        shape = CircleShape,
        color = if (expanded) colors.primaryContainer else logColors.noteContainer,
        contentColor = if (expanded) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(1.dp, if (expanded) colors.primary else logColors.noteBorder),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, end = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
    }
}

@Composable
private fun PeriodStepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(36.dp),
        shape = CircleShape,
        color = logColors.noteContainer,
        contentColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.34f),
        border = BorderStroke(1.dp, if (enabled) logColors.noteBorder else logColors.noteBorder.copy(alpha = 0.45f)),
        tonalElevation = 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, description, Modifier.size(20.dp))
        }
    }
}

/** Twelve months arranged chronologically in four three-month rows. */
@Composable
internal fun ReadingLogMonthGrid(
    year: Int,
    selectedMonth: Int,
    today: LocalDate,
    locale: Locale,
    onSelectMonth: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val shortNames = remember(locale) { Month.entries.map { it.getDisplayName(TextStyle.SHORT_STANDALONE, locale) } }
    val fullNames = remember(locale) { Month.entries.map { it.getDisplayName(TextStyle.FULL_STANDALONE, locale) } }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        readingLogCalendarMonths.forEach { monthsInRow ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                monthsInRow.forEach { m ->
                    val enabled = readingLogMonthSelectable(ReadingLogDate(year, m), today)
                    val isSelected = m == selectedMonth
                    val fullName = fullNames[m - 1]
                    Surface(
                        onClick = { onSelectMonth(m) },
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .semantics {
                                contentDescription = fullName
                                selected = isSelected
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) colors.primary else logColors.noteContainer,
                        contentColor = when {
                            !enabled -> colors.onSurface.copy(alpha = 0.34f)
                            isSelected -> colors.onPrimary
                            else -> colors.onSurface
                        },
                        border = if (isSelected) null else BorderStroke(
                            1.dp,
                            if (enabled) logColors.noteBorder else logColors.noteBorder.copy(alpha = 0.38f),
                        ),
                        tonalElevation = 0.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = shortNames[m - 1],
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Apple-style single-column snapping wheel for rapid year selection. */
@Composable
internal fun ReadingLogYearWheel(
    selectedYear: Int,
    currentYear: Int,
    modifier: Modifier = Modifier,
    onYearChanged: (Int) -> Unit,
    onYearConfirmed: ((Int) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val years = remember(currentYear) { readingLogPickerYears(currentYear) }
    val itemHeight = 46.dp
    val initialIndex = remember(selectedYear, years) { years.indexOf(selectedYear).coerceAtLeast(0) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val snapFling = rememberSnapFlingBehavior(lazyListState = listState)

    LaunchedEffect(selectedYear, years) {
        val target = years.indexOf(selectedYear)
        if (target >= 0 && !listState.isScrollInProgress && listState.firstVisibleItemIndex != target) {
            listState.scrollToItem(target)
        }
    }

    val centeredIndex by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val items = layout.visibleItemsInfo
            if (items.isEmpty()) initialIndex
            else {
                val viewportCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
                items.minByOrNull { abs((it.offset + it.size / 2) - viewportCenter) }?.index ?: initialIndex
            }
        }
    }

    val currentSelected by rememberUpdatedState(selectedYear)
    val currentOnYearChanged by rememberUpdatedState(onYearChanged)
    LaunchedEffect(listState, years) {
        var lastEmitted = currentSelected
        snapshotFlow { centeredIndex }
            .distinctUntilChanged()
            .collect { idx ->
                val yearValue = years.getOrNull(idx) ?: return@collect
                if (yearValue != lastEmitted) {
                    lastEmitted = yearValue
                    if (listState.isScrollInProgress) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    currentOnYearChanged(yearValue)
                }
            }
    }

    BoxWithConstraints(modifier = modifier) {
        val verticalPad = ((maxHeight - itemHeight) / 2).coerceAtLeast(0.dp)
        val density = LocalDensity.current
        val itemHeightPx = with(density) { itemHeight.toPx() }
        val fadeHeight = minOf(48.dp, verticalPad)
        val fadeColor = colors.floatingSurface

        Surface(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(itemHeight),
            shape = RoundedCornerShape(14.dp),
            color = colors.primaryContainer,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
            tonalElevation = 0.dp,
        ) {}

        LazyColumn(
            state = listState,
            flingBehavior = snapFling,
            contentPadding = PaddingValues(vertical = verticalPad),
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            itemsIndexed(years, key = { _, y -> y }, contentType = { _, _ -> "year" }) { index, candidate ->
                val isCentered = index == centeredIndex
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .graphicsLayer {
                            val layout = listState.layoutInfo
                            val info = layout.visibleItemsInfo.firstOrNull { it.index == index }
                            if (info != null) {
                                val vpCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
                                val itemCenter = info.offset + info.size / 2f
                                val distanceSlots = (abs(itemCenter - vpCenter) / itemHeightPx).coerceIn(0f, 2.5f)
                                val scale = 1.06f - (distanceSlots * 0.10f).coerceAtMost(0.24f)
                                scaleX = scale
                                scaleY = scale
                                alpha = (1f - distanceSlots * 0.34f).coerceIn(0.22f, 1f)
                            }
                        }
                        .clickable(role = Role.Button) {
                            if (isCentered) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onYearConfirmed?.invoke(candidate)
                            } else {
                                scope.launch { listState.animateScrollToItem(index) }
                            }
                        }
                        .semantics { selected = isCentered },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = candidate.toString(),
                        fontSize = 19.sp,
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = if (isCentered) FontWeight.Bold else FontWeight.Medium,
                        color = if (isCentered) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    )
                }
            }
        }

        if (fadeHeight > 0.dp) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(fadeHeight)
                    .background(Brush.verticalGradient(listOf(fadeColor, fadeColor.copy(alpha = 0f)))),
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(fadeHeight)
                    .background(Brush.verticalGradient(listOf(fadeColor.copy(alpha = 0f), fadeColor))),
            )
        }
    }
}

@Composable
private fun CalendarDays(
    year: Int,
    month: Int,
    selectedDate: ReadingLogDate?,
    anchorDate: ReadingLogDate?,
    isEndDate: Boolean,
    locale: Locale,
    firstDay: DayOfWeek,
    today: LocalDate,
    fontScale: Float,
    markerSize: Dp,
    changeDay: (ReadingLogDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val weekdays = remember(firstDay) { (0..6).map { firstDay.plus(it.toLong()) } }
    val weekdayShortNames = remember(weekdays, locale) { weekdays.map { it.getDisplayName(TextStyle.NARROW_STANDALONE, locale) } }
    val weekdayFullNames = remember(weekdays, locale) { weekdays.map { it.getDisplayName(TextStyle.FULL, locale) } }
    val days = remember(year, month, firstDay) { readingCalendarDays(year, month, firstDay) }
    val weeks = remember(days) { days.chunked(7) }
    val formatter = remember(locale) { fullDateFormatter(locale) }
    val dayLabels = remember(year, month, locale) { arrayOfNulls<String>(32) }

    val selectedLocal = remember(selectedDate) {
        selectedDate?.takeIf { it.isValid() && it.day != null }?.toLocalDate()
    }
    val anchorLocal = remember(anchorDate) {
        anchorDate?.takeIf { it.isValid() && it.day != null }?.toLocalDate()
    }
    val rangeStart = if (isEndDate) anchorLocal else selectedLocal
    val rangeEnd = if (isEndDate) selectedLocal else anchorLocal
    val hasValidRange = rangeStart != null && rangeEnd != null && !rangeStart.isAfter(rangeEnd) && rangeStart != rangeEnd
    val rangeFill = colors.primaryContainer.copy(alpha = 0.5f)
    val cellHeight = 42.dp * fontScale

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row {
            weekdays.indices.forEach { index ->
                val fullName = weekdayFullNames[index]
                Text(
                    text = weekdayShortNames[index],
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp * fontScale)
                        .semantics { contentDescription = fullName },
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        weeks.forEach { week ->
            Row {
                week.forEach { day ->
                    if (day == null) {
                        Spacer(Modifier.weight(1f).height(cellHeight))
                    } else {
                        val isSelected = selectedLocal == day
                        val isAnchor = !isSelected && anchorLocal == day
                        val enabled = !day.isAfter(today)
                        val inRange = hasValidRange && !day.isBefore(rangeStart) && !day.isAfter(rangeEnd)
                        val isRangeStart = hasValidRange && day == rangeStart
                        val isRangeEnd = hasValidRange && day == rangeEnd

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(cellHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (inRange) {
                                Row(Modifier.fillMaxWidth().height(markerSize)) {
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .background(if (!isRangeStart) rangeFill else Color.Transparent),
                                    )
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .background(if (!isRangeEnd) rangeFill else Color.Transparent),
                                    )
                                }
                            }
                            Surface(
                                onClick = { changeDay(ReadingLogDate(day.year, day.monthValue, day.dayOfMonth)) },
                                enabled = enabled,
                                modifier = Modifier
                                    .size(markerSize)
                                    .semantics {
                                        contentDescription = dayLabels[day.dayOfMonth]
                                            ?: formatter.format(day).also { dayLabels[day.dayOfMonth] = it }
                                        selected = isSelected
                                    },
                                shape = CircleShape,
                                color = when {
                                    isSelected -> colors.primary
                                    isAnchor -> colors.primaryContainer
                                    else -> Color.Transparent
                                },
                                contentColor = when {
                                    !enabled -> colors.onSurface.copy(alpha = 0.30f)
                                    isSelected -> colors.onPrimary
                                    isAnchor -> colors.onPrimaryContainer
                                    day == today -> colors.primary
                                    else -> colors.onSurface
                                },
                                border = when {
                                    isAnchor -> BorderStroke(1.dp, colors.primary)
                                    day == today && !isSelected -> BorderStroke(1.5.dp, colors.primary)
                                    else -> null
                                },
                                tonalElevation = 0.dp,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = day.dayOfMonth.toString(),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = if (isSelected || isAnchor || day == today) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Six stable calendar rows, aligned to the locale's first weekday. */
internal fun readingCalendarDays(year: Int, month: Int, firstWeekday: DayOfWeek): List<LocalDate?> {
    val first = LocalDate.of(year, month, 1)
    val offset = (first.dayOfWeek.value - firstWeekday.value + 7) % 7
    val length = first.lengthOfMonth()
    return List(42) { index -> (index - offset + 1).takeIf { it in 1..length }?.let { first.withDayOfMonth(it) } }
}

internal fun adjacentCalendarMonth(year: Int, month: Int, offset: Int): YearMonth? =
    YearMonth.of(year, month).plusMonths(offset.toLong()).takeIf { it.year in 1..9999 }

/** Future periods cannot be reached by arrows, swipes or choosing the current year. */
internal fun readingLogAdjacentCalendarMonth(year: Int, month: Int, offset: Int, today: LocalDate): YearMonth? =
    adjacentCalendarMonth(year, month, offset)?.takeUnless { it.isAfter(YearMonth.from(today)) }

internal fun readingLogCalendarPeriod(year: Int, month: Int, today: LocalDate): YearMonth =
    YearMonth.of(year, month).let { if (it.isAfter(YearMonth.from(today))) YearMonth.from(today) else it }

internal fun readingLogMonthSelectable(date: ReadingLogDate, today: LocalDate): Boolean =
    date.isValid() && date.month != null && !YearMonth.of(date.year, date.month).isAfter(YearMonth.from(today))

internal fun readingLogExactDateSelectable(date: ReadingLogDate, today: LocalDate): Boolean =
    date.isValid() && date.month != null && date.day != null && !date.toLocalDate().isAfter(today)

/** Left moves forward, right moves back; a short drag or a cancelled gesture does nothing. */
internal fun readingCalendarSwipeOffset(distance: Float, threshold: Float): Int? = when {
    threshold <= 0f -> null
    distance <= -threshold -> 1
    distance >= threshold -> -1
    else -> null
}
