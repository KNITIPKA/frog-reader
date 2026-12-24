package com.example.frogreader.ui.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.material3.*
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.components.rememberDirectPages
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.TickOnSwipe
import com.example.frogreader.ui.motion.turnedWhen
import com.example.frogreader.ui.theme.floatingSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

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
    val haptic = LocalFrogHaptics.current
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
    // "Today" from a far month turns one page, not every month between.
    val pages = rememberDirectPages(pagerState)

    val turn: (Int) -> Unit = { page -> scope.launch { pages.goTo(page) } }
    val shownPanel = remember { arrayOf(panel) }
    LaunchedEffect(targetPage, panel) {
        val wasOpen = shownPanel[0] == ReadingCalendarPanel.DAYS
        shownPanel[0] = panel
        if (panel == ReadingCalendarPanel.DAYS && pages.current != targetPage) {
            // A month picked in the chooser is there when the days come back.
            if (wasOpen) turn(targetPage) else pagerState.scrollToPage(targetPage)
        }
    }
    TickOnSwipe(pagerState) { detent() }

    val currentYear by rememberUpdatedState(year)
    val currentMonth by rememberUpdatedState(month)
    val currentChangePeriod by rememberUpdatedState(changePeriod)
    LaunchedEffect(pagerState, minYm, panel) {
        if (panel != ReadingCalendarPanel.DAYS) return@LaunchedEffect
        snapshotFlow { pages.settled }
            .distinctUntilChanged()
            .collect { settled ->
                val settledYm = minYm.plusMonths(settled.toLong())
                if (settledYm.year != currentYear || settledYm.monthValue != currentMonth) {
                    currentChangePeriod(settledYm.year, settledYm.monthValue)
                }
            }
    }

    AnimatedContent(panel == ReadingCalendarPanel.DAYS, Modifier.fillMaxWidth(), label = "calendar panel",
        transitionSpec = { FrogMotion.swap() using SizeTransform(clip = false) { _, _ -> FrogMotion.resize } }) { days ->
        if (!days) ReadingLogMonthChooser(
            year = year, month = month, today = today, locale = locale, pickingYear = panel == ReadingCalendarPanel.YEARS,
            onPickYear = { changePanel(if (it) ReadingCalendarPanel.YEARS else ReadingCalendarPanel.MONTHS) },
            onYear = { chosen -> readingLogCalendarPeriod(chosen, month, today).let { changePeriod(it.year, it.monthValue) } },
            onMonth = { chosen -> changePeriod(year, chosen); changePanel(ReadingCalendarPanel.DAYS) },
        ) else Column(Modifier.fillMaxWidth()) {
            val visible = minYm.plusMonths(pages.current.toLong())
            PeriodHeader(
                text = "${monthNames[visible.monthValue - 1]} ${visible.year}", open = false,
                previous = stringResource(R.string.reading_log_previous_month), next = stringResource(R.string.reading_log_next_month),
                canGoBack = pages.current > 0, canGoOn = pages.current < pageCount - 1,
                // A second tap goes on from the month that is already on its way.
                onStep = { step -> (pages.target + step).takeIf { it in 0 until pageCount }?.let { haptic.detent(); turn(it) } },
                onOpen = {
                    if (visible.year != year || visible.monthValue != month) changePeriod(visible.year, visible.monthValue)
                    changePanel(ReadingCalendarPanel.MONTHS)
                },
            )
            val firstWeekday = remember(regionLocale) { WeekFields.of(regionLocale).firstDayOfWeek }
            BoxWithConstraints(Modifier.fillMaxWidth().height(gridHeight)) {
                val markerSize = minOf((maxWidth / 7).coerceAtLeast(0.dp), 38.dp * fontScale)
                HorizontalPager(
                    state = pagerState, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1,
                    key = { slot -> pages.pageAt(slot) },
                ) { slot ->
                    val pageYm = minYm.plusMonths(pages.pageAt(slot).toLong())
                    CalendarDays(
                        year = pageYm.year, month = pageYm.monthValue, selectedDate = selectedDate, anchorDate = anchorDate,
                        isEndDate = isEndDate, locale = locale, firstDay = firstWeekday, today = today, fontScale = fontScale, markerSize = markerSize,
                        changeDay = { day ->
                            if (day != selectedDate) haptic.tick()
                            changeDay(day)
                        },
                    )
                }
            }
        }
    }
}

/** A year with its months; the year itself opens as a wheel. */
@Composable
internal fun ReadingLogMonthChooser(
    year: Int, month: Int, today: LocalDate, locale: Locale, pickingYear: Boolean,
    onPickYear: (Boolean) -> Unit, onYear: (Int) -> Unit, onMonth: (Int) -> Unit,
) {
    val haptic = LocalFrogHaptics.current
    Column(Modifier.fillMaxWidth()) {
        PeriodHeader(
            text = year.toString(), open = pickingYear,
            previous = stringResource(R.string.reading_log_previous_year), next = stringResource(R.string.reading_log_next_year),
            canGoBack = year > 1900 && !pickingYear, canGoOn = year < today.year && !pickingYear,
            onStep = { haptic.detent(); onYear((year + it).coerceIn(1900, today.year)) }, onOpen = { onPickYear(!pickingYear) },
        )
        Spacer(Modifier.height(6.dp))
        Swapping(pickingYear, Modifier.fillMaxWidth()) { picking ->
            if (picking) ReadingLogYearWheel(year, today.year, Modifier.fillMaxWidth().height(236.dp), onYearChanged = onYear,
                onYearConfirmed = { onYear(it); onPickYear(false) })
            else ReadingLogMonthGrid(year, month, today, locale) { if (it != month) haptic.tick(); onMonth(it) }
        }
    }
}

/** ‹ December 2026 ⌄ › */
@Composable
private fun PeriodHeader(
    text: String, open: Boolean, previous: String, next: String, canGoBack: Boolean, canGoOn: Boolean,
    onStep: (Int) -> Unit, onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PeriodStep(R.drawable.ic_fr_chevron_left, previous, canGoBack) { onStep(-1) }
        Box(Modifier.weight(1f), Alignment.Center) {
            PressSurface(onOpen, Modifier.semantics { selected = open }, shape = RoundedCornerShape(14.dp), color = Color.Transparent) {
                Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Swapping(text, Modifier.weight(1f, fill = false), Alignment.Center) {
                        Text(it, fontSize = 15.5.sp, lineHeight = 20.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
                    }
                    Icon(frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.size(16.dp).turnedWhen(open), tint = colors.onSurfaceVariant)
                }
            }
        }
        PeriodStep(R.drawable.ic_fr_chevron_right, next, canGoOn) { onStep(1) }
    }
}

@Composable
private fun PeriodStep(icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink by animateColorAsState(if (enabled) colors.onSurface else colors.onSurface.copy(alpha = .3f), FrogMotion.fade(), label = "step ink")
    IconButton(onClick, enabled = enabled) { Icon(frogIcon(icon), description, Modifier.size(19.dp), tint = ink) }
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
    val shortNames = remember(locale) { Month.entries.map { it.getDisplayName(TextStyle.SHORT_STANDALONE, locale) } }
    val fullNames = remember(locale) { Month.entries.map { it.getDisplayName(TextStyle.FULL_STANDALONE, locale) } }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        readingLogCalendarMonths.forEach { monthsInRow ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                monthsInRow.forEach { m ->
                    val enabled = readingLogMonthSelectable(ReadingLogDate(year, m), today)
                    val isSelected = m == selectedMonth
                    val fullName = fullNames[m - 1]
                    val fill by animateColorAsState(if (isSelected) colors.primary else colors.sheetControl, FrogMotion.fade(), label = "month fill")
                    val ink by animateColorAsState(when {
                        !enabled -> colors.onSurface.copy(alpha = 0.34f)
                        isSelected -> colors.onPrimary
                        else -> colors.onSurface
                    }, FrogMotion.fade(), label = "month ink")
                    PressSurface(
                        onClick = { onSelectMonth(m) },
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .semantics {
                                contentDescription = fullName
                                selected = isSelected
                            },
                        shape = RoundedCornerShape(15.dp),
                        color = fill,
                        contentColor = ink,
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
    val haptic = LocalFrogHaptics.current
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
                        haptic.detent()
                    }
                    currentOnYearChanged(yearValue)
                }
            }
    }

    // The wheel keeps its own fling: what is left of it at 1900 or this year must not drag the panel.
    val contained = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
            override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
        }
    }
    BoxWithConstraints(modifier = modifier.nestedScroll(contained)) {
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
            color = colors.highlightSurface,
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
                                onYearConfirmed?.let { haptic.tick(); it(candidate) }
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
                        color = if (isCentered) colors.onHighlightSurface else colors.onSurfaceVariant,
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
    // Only two days move when another one is chosen: the new marker lands while the old one fades.
    val chosen = remember { arrayOf(selectedLocal, selectedLocal) }
    if (chosen[1] != selectedLocal) { chosen[0] = chosen[1]; chosen[1] = selectedLocal }
    val before = chosen[0]
    val opened = remember { booleanArrayOf(false) }
    val change = remember(selectedLocal) { Animatable(if (opened[0]) 0f else 1f) }
    LaunchedEffect(change) {
        opened[0] = true
        change.animateTo(1f, FrogMotion.pop(.002f))
    }
    val progress = remember(change) { { change.value } }
    val cellHeight = 42.dp * fontScale

    Column(Modifier.fillMaxWidth()) {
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
                        CalendarDay(day, isSelected = selectedLocal == day, wasSelected = before == day && before != selectedLocal,
                            isAnchor = selectedLocal != day && anchorLocal == day, isToday = day == today, enabled = !day.isAfter(today),
                            range = calendarRangeHalves(day, selectedLocal, anchorLocal, isEndDate),
                            rangeBefore = calendarRangeHalves(day, before, anchorLocal, isEndDate),
                            progress = progress, markerSize = markerSize, modifier = Modifier.weight(1f).height(cellHeight),
                            description = { dayLabels[day.dayOfMonth] ?: formatter.format(day).also { dayLabels[day.dayOfMonth] = it } },
                            choose = { changeDay(ReadingLogDate(day.year, day.monthValue, day.dayOfMonth)) })
                    }
                }
            }
        }
    }
}

/** Which halves of a day's cell the reading covers: bit 1 before the day, bit 2 after it. */
private fun calendarRangeHalves(day: LocalDate, selected: LocalDate?, anchor: LocalDate?, isEndDate: Boolean): Int {
    val start = (if (isEndDate) anchor else selected) ?: return 0
    val end = (if (isEndDate) selected else anchor) ?: return 0
    if (!start.isBefore(end) || day.isBefore(start) || day.isAfter(end)) return 0
    return (if (day != start) 1 else 0) or (if (day != end) 2 else 0)
}

@Composable
private fun CalendarDay(
    day: LocalDate, isSelected: Boolean, wasSelected: Boolean, isAnchor: Boolean, isToday: Boolean, enabled: Boolean,
    range: Int, rangeBefore: Int, progress: () -> Float, markerSize: Dp, modifier: Modifier,
    description: () -> String, choose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val rangeFill = colors.primaryContainer.copy(alpha = 0.5f)
    val rest = when {
        !enabled -> colors.onSurface.copy(alpha = 0.30f)
        isAnchor -> colors.onPrimaryContainer
        isToday -> colors.primary
        else -> colors.onSurface
    }
    // Only the two days that change read the animation.
    val marked = if (isSelected) progress() else if (wasSelected) 1f - progress() else 0f
    Box(
        modifier = modifier.drawBehind {
            if (range or rangeBefore == 0) return@drawBehind
            val band = markerSize.toPx()
            val top = (size.height - band) / 2
            val amount = if (range == rangeBefore) 1f else progress().coerceIn(0f, 1f)
            for (half in 0..1) {
                val alpha = lerp(((rangeBefore shr half) and 1).toFloat(), ((range shr half) and 1).toFloat(), amount)
                if (alpha <= 0f) continue
                val left = (half == 0) == (layoutDirection == LayoutDirection.Ltr)
                drawRect(rangeFill, Offset(if (left) 0f else size.width / 2, top), Size(size.width / 2, band), alpha)
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        PressSurface(
            onClick = choose,
            enabled = enabled,
            modifier = Modifier
                .size(markerSize)
                .drawBehind {
                    if (marked > 0f) drawCircle(colors.primary, size.minDimension / 2 * lerp(.6f, 1f, marked), alpha = marked.coerceAtMost(1f))
                }
                .semantics {
                    contentDescription = description()
                    selected = isSelected
                },
            shape = CircleShape,
            color = if (isAnchor) colors.primaryContainer else Color.Transparent,
            contentColor = lerp(rest, colors.onPrimary, marked.coerceIn(0f, 1f)),
            border = when {
                isAnchor -> BorderStroke(1.dp, colors.primary)
                isToday && !isSelected -> BorderStroke(1.5.dp, colors.primary)
                else -> null
            },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = day.dayOfMonth.toString(),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = if (isSelected || isAnchor || isToday) FontWeight.SemiBold else FontWeight.Normal,
                )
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
