package com.example.frogreader.ui.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.ui.components.FrogSheet
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import com.example.frogreader.ui.theme.sheetControl
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal enum class ReadingDatePrecision(val label: Int) {
    EXACT(R.string.reading_log_date_exact), MONTH(R.string.reading_log_date_month),
    YEAR(R.string.reading_log_date_year), UNKNOWN(R.string.reading_log_unknown_date);
}

@Composable
internal fun ReadingLogDateSheet(
    value: ReadingLogDate?, title: String, otherDate: ReadingLogDate?, isEndDate: Boolean,
    onDismiss: () -> Unit, onSave: (ReadingLogDate?) -> Unit,
) {
    FrogSheet(onDismiss) { close ->
        ReadingLogDatePickerContent(value, title, dismiss = { close(onDismiss) }, save = { date -> close { onDismiss(); onSave(date) } },
            otherDate = otherDate, isEndDate = isEndDate)
    }
}

/** One date editor; changing precision never fills in an unremembered day. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReadingLogDatePickerContent(
    value: ReadingLogDate?,
    title: String,
    dismiss: () -> Unit,
    save: (ReadingLogDate?) -> Unit,
    modifier: Modifier = Modifier,
    initialPrecision: ReadingDatePrecision = when {
        value == null || value.day != null -> ReadingDatePrecision.EXACT
        value.month != null -> ReadingDatePrecision.MONTH
        else -> ReadingDatePrecision.YEAR
    },
    initialCalendarPanel: ReadingCalendarPanel = ReadingCalendarPanel.DAYS,
    otherDate: ReadingLogDate? = null,
    isEndDate: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val locale = readingLogUiLocale(LocalLocale.current.platformLocale)
    val haptic = LocalFrogHaptics.current
    val today = remember { LocalDate.now() }

    val knownDate = value?.takeIf(ReadingLogDate::isValid)
    val initialPeriod = readingLogCalendarPeriod(knownDate?.year ?: today.year, knownDate?.month ?: today.monthValue, today)
    var precision by rememberSaveable { mutableStateOf(initialPrecision) }
    var year by rememberSaveable { mutableIntStateOf(if (initialPrecision == ReadingDatePrecision.EXACT) initialPeriod.year else knownDate?.year ?: today.year) }
    var month by rememberSaveable { mutableIntStateOf(if (initialPrecision == ReadingDatePrecision.EXACT) initialPeriod.monthValue else knownDate?.month ?: today.monthValue) }
    var selectedMillis by rememberSaveable { mutableStateOf(knownDate?.takeIf { readingLogExactDateSelectable(it, today) }?.exactDatePickerMillis()) }
    var calendarPanel by rememberSaveable { mutableStateOf(initialCalendarPanel) }
    var monthYearPicking by rememberSaveable { mutableStateOf(false) }

    val selectedExact = readingLogDateFromPickerMillis(selectedMillis)
    val date = when (precision) {
        ReadingDatePrecision.EXACT -> selectedExact
        ReadingDatePrecision.MONTH -> ReadingLogDate(year, month)
        ReadingDatePrecision.YEAR -> ReadingLogDate(year)
        ReadingDatePrecision.UNKNOWN -> null
    }
    LaunchedEffect(precision, today) {
        if (precision == ReadingDatePrecision.EXACT) {
            val period = readingLogCalendarPeriod(year, month, today)
            year = period.year
            month = period.monthValue
            selectedMillis = exactMillisForCalendarPeriod(selectedMillis, year, month)?.takeIf { millis ->
                readingLogDateFromPickerMillis(millis)?.let { readingLogExactDateSelectable(it, today) } == true
            }
        } else if (precision == ReadingDatePrecision.MONTH) {
            val period = readingLogCalendarPeriod(year, month, today)
            year = period.year
            month = period.monthValue
        }
    }

    val canSave = readingLogDatePickerCanSave(precision, date, today)
    val orderValid = date == null || otherDate == null || datesInOrder(
        start = if (isEndDate) otherDate else date,
        end = if (isEndDate) date else otherDate,
    )

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.weight(1f), fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-.45).sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Swapping(formatReadingLogDate(date, locale), alignment = Alignment.CenterEnd) { chosen ->
                Text(chosen ?: stringResource(if (precision == ReadingDatePrecision.EXACT) R.string.reading_log_choose_day else R.string.reading_log_date_not_set),
                    fontSize = 14.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp, maxLines = 1,
                    fontWeight = if (chosen == null) FontWeight.Medium else FontWeight.Bold,
                    color = if (chosen == null) colors.onSurfaceVariant else colors.primary,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
            }
        }
        val precisions = listOf(ReadingDatePrecision.EXACT, ReadingDatePrecision.MONTH, ReadingDatePrecision.YEAR)
        ReadingLogChoice(
            labels = listOf(R.string.reading_log_precision_day, R.string.reading_log_precision_month, R.string.reading_log_precision_year).map { stringResource(it) },
            selected = precisions.indexOf(precision), enabled = true, track = colors.sheetControl, accent = true,
            onSelect = { index ->
                val option = precisions[index]
                if (option != ReadingDatePrecision.YEAR) {
                    val period = readingLogCalendarPeriod(year, month, today)
                    year = period.year
                    month = period.monthValue
                    if (option == ReadingDatePrecision.EXACT) selectedMillis = exactMillisForCalendarPeriod(selectedMillis, year, month)
                    monthYearPicking = false
                }
                calendarPanel = ReadingCalendarPanel.DAYS
                precision = option
            },
        )
        Spacer(Modifier.height(8.dp))

        val step = FrogMotion.rememberStep()
        AnimatedContent(precision, label = "date precision",
                transitionSpec = { step(targetState > initialState) }) { shown -> when (shown) {
                ReadingDatePrecision.EXACT -> {
                    ReadingLogCalendar(
                        year = year,
                        month = month,
                        selectedDate = selectedExact,
                        panel = calendarPanel,
                        changePanel = { calendarPanel = it },
                        changePeriod = { newYear, newMonth ->
                            year = newYear
                            month = newMonth
                        },
                        changeDay = { selectedMillis = it.exactDatePickerMillis() },
                        today = today,
                        anchorDate = otherDate,
                        isEndDate = isEndDate,
                    )
                }
                ReadingDatePrecision.MONTH -> ReadingLogMonthChooser(
                    year = year, month = month, today = today, locale = locale, pickingYear = monthYearPicking,
                    onPickYear = { monthYearPicking = it },
                    onYear = { chosen ->
                        val period = readingLogCalendarPeriod(chosen, month, today)
                        year = period.year
                        month = period.monthValue
                    },
                    onMonth = { month = it },
                )
                ReadingDatePrecision.YEAR -> {
                    ReadingLogYearWheel(
                        selectedYear = year,
                        currentYear = today.year,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(246.dp),
                        onYearChanged = { chosenYear ->
                            year = chosenYear
                        },
                    )
                }
                ReadingDatePrecision.UNKNOWN -> {
                    Text(
                        text = stringResource(R.string.reading_log_unknown_date_hint),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 24.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            } }

        Unfolding(Unit.takeIf { precision == ReadingDatePrecision.EXACT && calendarPanel == ReadingCalendarPanel.DAYS }) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                for ((label, day) in listOf(R.string.reading_log_today to today, R.string.reading_log_yesterday to today.minusDays(1))) {
                    val target = ReadingLogDate(day.year, day.monthValue, day.dayOfMonth)
                    DayShortcut(stringResource(label), selectedExact == target, Modifier.weight(1f)) {
                        if (selectedExact != target) haptic.tick()
                        year = day.year
                        month = day.monthValue
                        selectedMillis = target.exactDatePickerMillis()
                    }
                }
            }
        }
        Unfolding(Unit.takeIf { !orderValid }) {
            Text(stringResource(R.string.reading_log_date_order), Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp),
                fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, color = colors.error)
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Fading(value != null || date != null) {
                    TextButton({ save(null) }, Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.reading_log_clear), fontSize = 14.5.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant)
                    }
                }
            }
            SheetAction(stringResource(R.string.library_delete_cancel), first = true, colors.sheetControl, colors.onSurface, true, dismiss)
            Spacer(Modifier.width(3.dp))
            val fill by animateColorAsState(if (canSave) colors.primary else colors.sheetControl, FrogMotion.fade(), label = "save fill")
            val ink by animateColorAsState(if (canSave) colors.onPrimary else colors.onSurfaceVariant, FrogMotion.fade(), label = "save ink")
            SheetAction(stringResource(R.string.edit_save), first = false, fill, ink, canSave) { save(date) }
        }
    }
}

/** Cancel and Save are one bar with a seam, like the dock's tiles. */
@Composable
private fun SheetAction(label: String, first: Boolean, fill: Color, ink: Color, enabled: Boolean, onClick: () -> Unit) {
    val outer = 18.dp
    PressSurface(onClick, enabled = enabled, color = fill, contentColor = ink,
        shape = if (first) RoundedCornerShape(outer, 6.dp, 6.dp, outer) else RoundedCornerShape(6.dp, outer, outer, 6.dp)) {
        Box(Modifier.heightIn(min = 48.dp).widthIn(min = 108.dp).padding(horizontal = 16.dp, vertical = 8.dp), Alignment.Center) {
            Text(label, fontSize = 14.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DayShortcut(label: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (chosen) colors.highlightSurface else colors.sheetControl, FrogMotion.fade(), label = "shortcut fill")
    val ink by animateColorAsState(if (chosen) colors.onHighlightSurface else colors.onSurface, FrogMotion.fade(), label = "shortcut ink")
    PressSurface(onClick, modifier.semantics { selected = chosen }, shape = RoundedCornerShape(15.dp), color = fill, contentColor = ink) {
        Box(Modifier.heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 8.dp), Alignment.Center) {
            Text(label, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

internal fun readingLogDatePickerCanSave(
    precision: ReadingDatePrecision,
    date: ReadingLogDate?,
    today: LocalDate,
): Boolean = when (precision) {
    ReadingDatePrecision.UNKNOWN -> true
    ReadingDatePrecision.EXACT -> date != null && readingLogExactDateSelectable(date, today)
    ReadingDatePrecision.MONTH -> date != null && readingLogMonthSelectable(date, today)
    ReadingDatePrecision.YEAR -> date != null && date.isValid() && date.year <= today.year
}

/** The remembered-year list starts at this year and descends to 1900. */
internal fun readingLogPickerYears(currentYear: Int): List<Int> = (currentYear downTo 1900).toList()

/** Calendar selections are stored at UTC midnight, independently of the phone's time zone. */
internal fun ReadingLogDate.exactDatePickerMillis(): Long? =
    if (month == null || day == null || !isValid()) null else toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun readingLogDateFromPickerMillis(millis: Long?): ReadingLogDate? = millis?.let {
    Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().let { day ->
        ReadingLogDate(day.year, day.monthValue, day.dayOfMonth).takeIf(ReadingLogDate::isValid)
    }
}

/** Browsing to another month/year requires selecting a real day before saving an exact date. */
internal fun exactMillisForCalendarPeriod(millis: Long?, year: Int, month: Int): Long? =
    millis?.takeIf { readingLogDateFromPickerMillis(it)?.let { date -> date.year == year && date.month == month } == true }
