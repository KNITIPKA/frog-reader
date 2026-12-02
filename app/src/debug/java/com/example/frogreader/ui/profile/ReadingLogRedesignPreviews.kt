package com.example.frogreader.ui.profile

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.theme.floatingSurface

private val redesignedLog = listOf(
    ReadingLogEntry(
        id = "hundred",
        title = "The 100-Year-Old Man Who Climbed Out the Window and Disappeared: The Wild Adventure Across the Entire World",
        author = "Jonas Jonasson",
        source = ReadingLogSource.FROGREADER,
        status = ReadingLogStatus.IN_PROGRESS,
        startedOn = ReadingLogDate(2026, 10, 24),
        lastOpenedAtMillis = ReadingLogDate(2026, 10, 24).exactDatePickerMillis(),
        progressFraction = 0.42f,
    ),
    ReadingLogEntry(
        id = "curious",
        title = "The Curious Incident of the Dog in the Night-Time: A Mystery Novel with a Quirky Hero",
        author = "Mark Haddon",
        source = ReadingLogSource.FROGREADER,
        status = ReadingLogStatus.FINISHED,
        startedOn = ReadingLogDate(2026, 3, 14),
        finishedOn = ReadingLogDate(2026, 4, 2),
        ratingHalfStars = 8,
        review = "I like dogs. You always know what a dog is thinking.",
    ),
    ReadingLogEntry(
        id = "hailmary",
        title = "Project Hail Mary",
        author = "Andy Weir",
        source = ReadingLogSource.FROGREADER,
        status = ReadingLogStatus.FINISHED,
        startedOn = ReadingLogDate(2026, 7, 12),
        finishedOn = ReadingLogDate(2026, 8, 28),
        ratingHalfStars = 10,
        review = "A brilliant, uplifting sci-fi adventure. Amaze, amaze, amaze! The friendship across lightyears hits harder than expected.",
    ),
    ReadingLogEntry(
        id = "tomorrow",
        title = "Tomorrow, and Tomorrow, and Tomorrow",
        author = "Gabrielle Zevin",
        source = ReadingLogSource.PAPER,
        status = ReadingLogStatus.FINISHED,
        startedOn = ReadingLogDate(2025, 12, 15),
        finishedOn = ReadingLogDate(2026, 2, 18),
        ratingHalfStars = 8,
        review = "Incredible ode to video games, creativity, and lifelong friendship.",
    ),
    ReadingLogEntry(
        id = "infinitejest",
        title = "Infinite Jest",
        author = "David Foster Wallace",
        source = ReadingLogSource.EXTERNAL,
        status = ReadingLogStatus.ABANDONED,
        startedOn = ReadingLogDate(2026, 9, 5),
        finishedOn = ReadingLogDate(2026, 10, 12),
        progressFraction = 0.22f,
        ratingHalfStars = 4,
        review = "Endless footnotes inside footnotes. Respect the genius, but life is simply too short.",
    ),
    ReadingLogEntry(
        id = "wish",
        title = "Последнее желание",
        author = "Анджей Сапковский",
        series = "Ведьмак Геральт",
        source = ReadingLogSource.PAPER,
        status = ReadingLogStatus.FINISHED,
        startedOn = ReadingLogDate(2026, 10),
        finishedOn = ReadingLogDate(2026, 10),
        ratingHalfStars = 6,
    ),
    ReadingLogEntry(
        id = "childhood",
        title = "A book from childhood",
        source = ReadingLogSource.PAPER,
        ratingHalfStars = 2,
    ),
)

@Preview(widthDp = 393, heightDp = 852)
@Composable fun LogRedesignMidnight() = RedesignedLogPreview(AppTheme.OLED)

@Preview(widthDp = 393, heightDp = 852)
@Composable fun LogRedesignLight() = RedesignedLogPreview(AppTheme.WHITE)

@Preview(widthDp = 360, heightDp = 852)
@Composable fun LogRedesignBeige() = RedesignedLogPreview(AppTheme.SEPIA)

@Preview(widthDp = 320, heightDp = 940, fontScale = 1.5f)
@Composable fun LogRedesignLarge() = RedesignedLogPreview(AppTheme.WHITE)

@Preview(widthDp = 393, heightDp = 852)
@Composable fun LogRedesignFinished() = RedesignedLogPreview(AppTheme.OLED, ReadingLogFilter.FINISHED)

@Preview(widthDp = 320, heightDp = 940, fontScale = 1.5f)
@Composable fun LogRedesignFinishedLarge() = RedesignedLogPreview(AppTheme.SEPIA, ReadingLogFilter.FINISHED)

@Preview(widthDp = 393, heightDp = 852)
@Composable fun LogRedesignReorder() = RedesignedLogPreview(
    theme = AppTheme.OLED,
    entries = redesignedLog.filter { it.status == ReadingLogStatus.FINISHED },
)

@Preview(widthDp = 393, heightDp = 852)
@Composable fun LogRedesignEmpty() = RedesignedLogPreview(AppTheme.SEPIA, entries = emptyList())

@Preview(widthDp = 393, heightDp = 852)
@Composable fun LogRedesignEmptyFilter() = RedesignedLogPreview(
    theme = AppTheme.WHITE,
    filter = ReadingLogFilter.ABANDONED,
    entries = redesignedLog.filter { it.status != ReadingLogStatus.ABANDONED },
)

@Preview(widthDp = 393, heightDp = 720)
@Composable fun LogRedesignSort() {
    FrogReaderTheme(AppTheme.OLED) {
        Surface(color = MaterialTheme.colorScheme.floatingSurface) {
            ReadingLogSortOptions(ReadingLogSort.STARTED_NEWEST, true, {})
        }
    }
}

@Preview(widthDp = 320, heightDp = 440, fontScale = 1.5f)
@Composable fun LogRedesignSortLarge() {
    FrogReaderTheme(AppTheme.SEPIA) {
        Surface(color = MaterialTheme.colorScheme.floatingSurface) {
            ReadingLogSortOptions(ReadingLogSort.MANUAL, true, {})
        }
    }
}

@Composable
private fun RedesignedLogPreview(
    theme: AppTheme,
    filter: ReadingLogFilter = ReadingLogFilter.ALL,
    entries: List<ReadingLogEntry> = redesignedLog,
) {
    FrogReaderTheme(theme) {
        ReadingLogContent(
            entries = sortedReadingLog(entries, ReadingLogSort.FINISHED_NEWEST),
            ready = true,
            busy = false,
            editor = null,
            sort = ReadingLogSort.FINISHED_NEWEST,
            snackbar = remember { SnackbarHostState() },
            initialFilter = filter,
        )
    }
}
