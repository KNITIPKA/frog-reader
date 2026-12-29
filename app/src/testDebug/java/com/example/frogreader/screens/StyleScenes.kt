package com.example.frogreader.screens

import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.LibraryViewMode
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.StorageBreakdown
import com.example.frogreader.data.StorageOptimizationOpportunity
import com.example.frogreader.data.StorageSnapshot
import com.example.frogreader.data.model.GitHubUpdate
import com.example.frogreader.data.update.UpdateCheckStatus
import com.example.frogreader.data.update.UpdateState
import com.example.frogreader.data.update.UpdateTransfer
import com.example.frogreader.ui.lock.LockScreen
import com.example.frogreader.ui.reader.pdf.PdfReaderSettings
import com.example.frogreader.ui.reader.readerColors
import com.example.frogreader.ui.settings.StorageSettingsContent
import com.example.frogreader.ui.settings.StorageUiState
import com.example.frogreader.ui.settings.UpdateSettingsPage
import com.example.frogreader.ui.theme.FrogReaderTheme

/** Every settings page, still. */
internal fun AppDriver.settingsPages(theme: AppTheme) {
    fun page(label: String, name: String, down: Float = 0f) {
        home()
        restart()
        click("Profile")
        click("Settings")
        scroll(300f)
        click(label)
        shot("32_settings_$name")
        if (down > 0f) {
            scroll(down)
            shot("32_settings_${name}_end")
        }
    }
    page("Theme", "theme", 3_000f)
    page("Reading", "reading", 1_400f)
    // The handle grows out of the lower bar in both pictures, and goes back into it.
    for (state in listOf("on", "off")) {
        home()
        restart()
        click("Profile")
        click("Settings")
        scroll(300f)
        click("Reading")
        click("Show handle in collapsed menu", settleMillis = 0)
        film("32_settings_reading_handle_$state", 8, 32)
        settle()
        shot("32_settings_reading_handle_$state")
    }
    page("Reading", "reading_whole", 3_000f)
    page("App lock", "lock")
    page("Backup", "backup", 3_000f)
    show {
        FrogReaderTheme(theme) {
            val colors = readerColors(theme)
            Surface(color = colors.chrome, contentColor = colors.onChrome) {
                PdfReaderSettings(colors, AppSettings(theme = theme, followSystemTheme = false, pdfSidewaysLock = true), settings = ReaderSettings())
            }
        }
    }
    shot("32_settings_pdf_reader")
    val full = StorageSnapshot(
        StorageBreakdown(booksBytes = 90_000_000, booksCount = 14, coversBytes = 4_000_000, coversCount = 14, readerCacheBytes = 30_000_000, databaseBytes = 2_000_000),
        StorageOptimizationOpportunity(plainFb2Count = 3, plainFb2Bytes = 9_000_000),
    )
    show { FrogReaderTheme(theme) { StorageSettingsContent(StorageUiState(full), {}, {}, {}, {}) } }
    shot("32_settings_storage")

    var update by mutableStateOf(UpdateState("1.0", 1, initialized = true, check = UpdateCheckStatus.NETWORK))
    show { FrogReaderTheme(theme) { UpdateSettingsPage(update, {}, {}, {}, {}, {}, {}, hasInstallPermissionOverride = true) } }
    shot("32_settings_update_failed")
    val offer = GitHubUpdate(2, 2, 28, "v1.1", "## New\n- One\n- Two\n- Three", 42_500_000, "", "", versionName = "v1.1")
    update = update.copy(check = UpdateCheckStatus.AVAILABLE, offer = offer)
    settle()
    shot("32_settings_update_offer")
    update = update.copy(transfer = UpdateTransfer.Downloading(offer, 30_000_000, 900_000))
    settle()
    shot("32_settings_update_loading")
    update = update.copy(transfer = UpdateTransfer.Ready(offer))
    settle()
    shot("32_settings_update_ready")
    restart()
}

/** The rest: a folder as a list, one book's sessions, the queue's panels, search, the first launch. */
internal fun AppDriver.corners(theme: AppTheme) {
    settings { it.copy(viewMode = LibraryViewMode.LIST) }
    shot("33_list")
    click("Classics & Sci-Fi")
    shot("33_list_folder")
    settings { it.copy(viewMode = LibraryViewMode.GRID) }
    restart()
    longClick("Dune")
    click("Book info")
    shot("33_book")
    click("My reading")
    shot("33_reading")
    scroll(900f)
    shot("33_reading_end")
    restart()
    click("Profile")
    click("Reading Queue")
    click("The Trial")
    shot("33_queue_book")
    click("Queue position")
    shot("33_queue_position")
    click("Back")
    click("Edit details & note")
    shot("33_queue_edit")
    restart()
    show { FrogReaderTheme(theme) { LockScreen {} } }
    shot("33_lock")
    restart()
}
