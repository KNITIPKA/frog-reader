package com.example.frogreader.ui.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.floatingSurface
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal enum class ReadingDatePrecision(val label: Int) {
    EXACT(R.string.reading_log_date_exact), MONTH(R.string.reading_log_date_month),
    YEAR(R.string.reading_log_date_year), UNKNOWN(R.string.reading_log_unknown_date);
}

@Composable
internal fun ReadingLogDateDialog(
    value: ReadingLogDate?,
    title: String,
    dismiss: () -> Unit,
    otherDate: ReadingLogDate? = null,
    isEndDate: Boolean = false,
    save: (ReadingLogDate?) -> Unit,
) {
    val maxHeight = (LocalConfiguration.current.screenHeightDp - 40).coerceAtLeast(240).dp
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ReadingLogDatePickerContent(
            value = value,
            title = title,
            dismiss = dismiss,
            save = save,
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight),
            otherDate = otherDate,
            isEndDate = isEndDate,
        )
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
    val logColors = LocalFrogColors.current.readingLog
    val locale = readingLogUiLocale(LocalLocale.current.platformLocale)
    val haptic = LocalHapticFeedback.current
    val today = remember { LocalDate.now() }
    val yesterday = remember(today) { today.minusDays(1) }
    val todayLogDate = remember(today) { ReadingLogDate(today.year, today.monthValue, today.dayOfMonth) }
    val yesterdayLogDate = remember(yesterday) { ReadingLogDate(yesterday.year, yesterday.monthValue, yesterday.dayOfMonth) }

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

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = colors.floatingSurface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, logColors.cardBorder),
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val previewText = formatReadingLogDate(date, locale)
                    ?: stringResource(
                        if (precision == ReadingDatePrecision.EXACT) R.string.reading_log_choose_day
                        else R.string.reading_log_date_not_set,
                    )
                val hasSelection = date != null
                Surface(
                    shape = CircleShape,
                    color = if (hasSelection) colors.primaryContainer else logColors.noteContainer,
                    contentColor = if (hasSelection) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    border = if (hasSelection) null else BorderStroke(1.dp, logColors.noteBorder),
                    tonalElevation = 0.dp,
                ) {
                    Text(
                        text = previewText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = if (hasSelection) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }

            PrecisionSegmentedControl(
                precision = precision,
                onSelect = { option ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (option == ReadingDatePrecision.EXACT && precision != option) {
                        val period = readingLogCalendarPeriod(year, month, today)
                        year = period.year
                        month = period.monthValue
                        selectedMillis = exactMillisForCalendarPeriod(selectedMillis, year, month)
                    } else if (option == ReadingDatePrecision.MONTH) {
                        val period = readingLogCalendarPeriod(year, month, today)
                        year = period.year
                        month = period.monthValue
                        monthYearPicking = false
                    }
                    calendarPanel = ReadingCalendarPanel.DAYS
                    precision = option
                },
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            if (precision == ReadingDatePrecision.EXACT && calendarPanel == ReadingCalendarPanel.DAYS) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickDateJumpChip(
                        label = stringResource(R.string.reading_log_today),
                        selected = selectedExact == todayLogDate,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            year = today.year
                            month = today.monthValue
                            selectedMillis = todayLogDate.exactDatePickerMillis()
                        },
                    )
                    QuickDateJumpChip(
                        label = stringResource(R.string.reading_log_yesterday),
                        selected = selectedExact == yesterdayLogDate,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            year = yesterday.year
                            month = yesterday.monthValue
                            selectedMillis = yesterdayLogDate.exactDatePickerMillis()
                        },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            when (precision) {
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
                ReadingDatePrecision.MONTH -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MonthYearHeader(
                            year = year,
                            currentYear = today.year,
                            pickingYear = monthYearPicking,
                            onToggleYearGrid = { monthYearPicking = !monthYearPicking },
                            onStepYear = { delta ->
                                val nextYear = (year + delta).coerceIn(1900, today.year)
                                val clamped = readingLogCalendarPeriod(nextYear, month, today)
                                year = clamped.year
                                month = clamped.monthValue
                            },
                        )
                        if (monthYearPicking) {
                            ReadingLogYearWheel(
                                selectedYear = year,
                                currentYear = today.year,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(236.dp),
                                onYearChanged = { chosenYear ->
                                    val clamped = readingLogCalendarPeriod(chosenYear, month, today)
                                    year = clamped.year
                                    month = clamped.monthValue
                                },
                                onYearConfirmed = { chosenYear ->
                                    val clamped = readingLogCalendarPeriod(chosenYear, month, today)
                                    year = clamped.year
                                    month = clamped.monthValue
                                    monthYearPicking = false
                                },
                            )
                        } else {
                            ReadingLogMonthGrid(
                                year = year,
                                selectedMonth = month,
                                today = today,
                                locale = locale,
                                onSelectMonth = { chosenMonth ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    month = chosenMonth
                                },
                            )
                        }
                    }
                }
                ReadingDatePrecision.YEAR -> {
                    ReadingLogYearWheel(
                        selectedYear = year,
                        currentYear = today.year,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(246.dp)
                            .padding(horizontal = 20.dp),
                        onYearChanged = { chosenYear ->
                            year = chosenYear
                        },
                    )
                }
                ReadingDatePrecision.UNKNOWN -> {
                    Text(
                        text = stringResource(R.string.reading_log_unknown_date_hint),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            if (!orderValid) {
                Text(
                    text = stringResource(R.string.reading_log_date_order),
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(top = 12.dp),
                color = logColors.cardBorder,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (value != null || date != null) {
                    TextButton(onClick = { save(null) }) {
                        Text(stringResource(R.string.reading_log_clear), color = colors.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.library_delete_cancel))
                }
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = { save(date) },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Text(stringResource(R.string.edit_save))
                }
            }
        }
    }
}

@Composable
private fun PrecisionSegmentedControl(
    precision: ReadingDatePrecision,
    onSelect: (ReadingDatePrecision) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val options = listOf(
        ReadingDatePrecision.EXACT to R.string.reading_log_precision_day,
        ReadingDatePrecision.MONTH to R.string.reading_log_precision_month,
        ReadingDatePrecision.YEAR to R.string.reading_log_precision_year,
    )
    ReadingLogSegmentedTrack(modifier) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { (option, labelRes) ->
                val isSelected = precision == option
                val containerColor by animateColorAsState(
                    targetValue = if (isSelected) colors.primary else Color.Transparent,
                    animationSpec = tween(160),
                    label = "PrecisionColor",
                )
                val elevation by animateDpAsState(
                    targetValue = if (isSelected) 1.dp else 0.dp,
                    animationSpec = tween(160),
                    label = "PrecisionElevation",
                )
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = containerColor,
                    shadowElevation = elevation,
                    tonalElevation = 0.dp,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                onClick = { onSelect(option) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) colors.onPrimary else colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickDateJumpChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) colors.primaryContainer else logColors.noteContainer,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(1.dp, if (selected) colors.primary else logColors.noteBorder),
        tonalElevation = 0.dp,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun MonthYearHeader(
    year: Int,
    currentYear: Int,
    pickingYear: Boolean,
    onToggleYearGrid: () -> Unit,
    onStepYear: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val chevronRotation by animateFloatAsState(
        targetValue = if (pickingYear) 180f else 0f,
        animationSpec = tween(180),
        label = "MonthYearChevron",
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Surface(
            onClick = { onStepYear(-1) },
            enabled = year > 1900,
            modifier = Modifier.size(36.dp),
            shape = CircleShape,
            color = logColors.noteContainer,
            contentColor = if (year > 1900) colors.onSurface else colors.onSurface.copy(alpha = 0.34f),
            border = BorderStroke(1.dp, logColors.noteBorder),
            tonalElevation = 0.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, Modifier.size(20.dp))
            }
        }
        Surface(
            onClick = onToggleYearGrid,
            shape = CircleShape,
            color = if (pickingYear) colors.primaryContainer else logColors.noteContainer,
            contentColor = if (pickingYear) colors.onPrimaryContainer else colors.onSurface,
            border = BorderStroke(1.dp, if (pickingYear) colors.primary else logColors.noteBorder),
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, top = 7.dp, end = 10.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = year.toString(),
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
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
        Surface(
            onClick = { onStepYear(1) },
            enabled = year < currentYear,
            modifier = Modifier.size(36.dp),
            shape = CircleShape,
            color = logColors.noteContainer,
            contentColor = if (year < currentYear) colors.onSurface else colors.onSurface.copy(alpha = 0.34f),
            border = BorderStroke(1.dp, logColors.noteBorder),
            tonalElevation = 0.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp))
            }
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

@Composable
internal fun YearPicker(year: Int, showLabel: Boolean = true, currentYear: Int = LocalDate.now().year, changeYear: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showLabel) PickerLabel(stringResource(R.string.reading_log_year))
        ReadingLogYearList(year, currentYear, Modifier.fillMaxWidth().height(288.dp), changeYear)
    }
}

/** The remembered-year list starts at this year and descends to 1900. */
internal fun readingLogPickerYears(currentYear: Int): List<Int> = (currentYear downTo 1900).toList()

@Composable
internal fun ReadingLogYearList(year: Int, currentYear: Int, modifier: Modifier, changeYear: (Int) -> Unit) {
    val years = remember(currentYear) { readingLogPickerYears(currentYear) }
    val scroll = rememberLazyListState((years.indexOf(year) - 2).coerceAtLeast(0))
    LazyColumn(modifier, state = scroll, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(years, key = { it }, contentType = { "year" }) { candidate ->
            DateChoice(candidate.toString(), candidate == year, { changeYear(candidate) }, centered = true)
        }
    }
}

@Composable
private fun PickerLabel(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun DateChoice(text: String, selected: Boolean, click: () -> Unit, centered: Boolean = false, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = click,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.primaryContainer else Color.Transparent,
        contentColor = when {
            !enabled -> colors.onSurface.copy(alpha = .38f)
            selected -> colors.onPrimaryContainer
            else -> colors.onSurface
        },
    ) {
        Box(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            )
        }
    }
}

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
