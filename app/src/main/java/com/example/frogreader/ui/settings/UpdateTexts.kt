package com.example.frogreader.ui.settings

import com.example.frogreader.R
import com.example.frogreader.data.update.UpdateFailure
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal fun appUiLocale(): Locale = Locale.ENGLISH

internal fun formatReleaseDate(raw: String?, locale: Locale = appUiLocale()): String? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    return runCatching {
        Instant.parse(text).atZone(ZoneId.systemDefault()).toLocalDate().format(formatter)
    }.recoverCatching {
        LocalDate.parse(text.take(10)).format(formatter)
    }.getOrElse { text }
}

internal fun formatUpdateBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1000.0 && unit < units.lastIndex) {
        value /= 1000.0
        unit++
    }
    val pattern = if (value >= 100.0 || unit == 0) "%.0f %s" else "%.1f %s"
    return String.format(appUiLocale(), pattern, value, units[unit])
}

internal fun updateFailureMessageRes(failure: UpdateFailure): Int = when (failure) {
    UpdateFailure.NETWORK -> R.string.updates_download_network_error
    UpdateFailure.STORAGE -> R.string.updates_storage_error
    UpdateFailure.INVALID -> R.string.updates_invalid_error
    UpdateFailure.INTERRUPTED -> R.string.updates_interrupted
    UpdateFailure.PERMISSION -> R.string.updates_permission_error
    UpdateFailure.INSTALLATION -> R.string.updates_install_error
}
