package com.example.frogreader.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.StorageBreakdown
import com.example.frogreader.data.StorageOptimizationOpportunity
import com.example.frogreader.data.StorageSnapshot
import com.example.frogreader.data.model.GitHubUpdate
import com.example.frogreader.data.translation.ExternalTextAction
import com.example.frogreader.data.translation.ExternalTextApp
import com.example.frogreader.data.translation.TextIntentMechanism
import com.example.frogreader.data.update.UpdateCheckStatus
import com.example.frogreader.data.update.UpdateState
import com.example.frogreader.data.update.UpdateTransfer
import com.example.frogreader.ui.onboarding.WelcomeScreen
import com.example.frogreader.ui.onboarding.WelcomeStep
import com.example.frogreader.ui.settings.StorageOperation
import com.example.frogreader.ui.settings.StorageSettingsContent
import com.example.frogreader.ui.settings.StorageUiState
import com.example.frogreader.ui.settings.UpdateSettingsPage
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.ui.translation.ExternalTextAppPickerDialog

/** Movement of the settings screens, frame by frame. */
internal fun AppDriver.motionSettings() {
    fun step(label: String, name: String, frames: Int = 8, millis: Long = 33) {
        click(label, settleMillis = 0)
        film(name, frames, millis)
        settle()
    }
    fun stepBack(name: String) {
        back(0)
        film(name, 8, 33)
        settle()
    }

    click("Profile")
    step("Settings", "settings_open", 9)
    scroll(300f)
    step("Backup", "settings_backup_open", 9)
    step("Data only", "settings_backup_scope", 6)
    stepBack("settings_backup_close")
    step("App lock", "settings_lock_open", 9)
    stepBack("settings_lock_close")
    step("Storage", "settings_storage_open", 9)
    stepBack("settings_storage_close")
    step("Removed books", "settings_removed_open", 7)
    stepBack("settings_removed_close")
    step("Frog Reader Debug", "settings_about_open", 6)
    step("Copy diagnostic info", "settings_about_copied", 6)
    click("Close")
    scroll(-5000f)
    step("Theme", "settings_theme_open", 9)
    step("Follow the system", "settings_theme_pair", 9)
    step("White & forest", "settings_theme_pick", 9)
    step("Follow the system", "settings_theme_single", 9)
    scroll(900f)
    step("Compact", "settings_density", 6)
    stepBack("settings_theme_close")
    step("Reading", "settings_reading_open", 9)
    step("Classic. Full-width bars at the top and bottom of the page", "settings_chrome", 6)

    var update by mutableStateOf(UpdateState("1.0", 1, initialized = true, check = UpdateCheckStatus.CHECKING))
    show {
        FrogReaderTheme(AppTheme.OLED) {
            UpdateSettingsPage(update, {}, {}, {}, {}, {}, {}, hasInstallPermissionOverride = true)
        }
    }
    fun turn(name: String, state: UpdateState) {
        update = state
        film(name, 9, 33)
        settle()
    }
    val offer = GitHubUpdate(2, 2, 28, "v1.1", "## New\n- One\n- Two\n- Three\n- Four\n- Five\n- Six", 42_500_000, "", "", versionName = "v1.1")
    turn("settings_update_failed", update.copy(check = UpdateCheckStatus.NETWORK))
    turn("settings_update_offer", update.copy(check = UpdateCheckStatus.AVAILABLE, offer = offer))
    turn("settings_update_loading", update.copy(transfer = UpdateTransfer.Downloading(offer, 4_000_000, 900_000)))
    turn("settings_update_progress", update.copy(transfer = UpdateTransfer.Downloading(offer, 30_000_000, 900_000)))
    turn("settings_update_verifying", update.copy(transfer = UpdateTransfer.Verifying(offer)))
    turn("settings_update_ready", update.copy(transfer = UpdateTransfer.Ready(offer)))

    val full = StorageSnapshot(
        StorageBreakdown(booksBytes = 90_000_000, booksCount = 14, coversBytes = 4_000_000, coversCount = 14, readerCacheBytes = 30_000_000, databaseBytes = 2_000_000),
        StorageOptimizationOpportunity(plainFb2Count = 3, plainFb2Bytes = 9_000_000),
    )
    var storage by mutableStateOf(StorageUiState())
    show { FrogReaderTheme(AppTheme.OLED) { StorageSettingsContent(storage, {}, {}, {}, {}) } }
    fun turn(name: String, state: StorageUiState) {
        storage = state
        film(name, 10, 40)
        settle()
    }
    turn("settings_storage_measured", StorageUiState(full))
    turn("settings_storage_clearing", StorageUiState(full, activeOperation = StorageOperation.ClearingCache))
    turn("settings_storage_cleared", StorageUiState(full.copy(breakdown = full.breakdown.copy(readerCacheBytes = 0))))
    scroll(5000f)
    turn("settings_storage_optimizing", storage.copy(activeOperation = StorageOperation.Optimizing(1, 3)))
    turn("settings_storage_optimized", storage.copy(snapshot = storage.snapshot?.copy(optimization = StorageOptimizationOpportunity()), activeOperation = StorageOperation.Idle))

    var welcomeError by mutableStateOf<String?>(null)
    show { FrogReaderTheme(AppTheme.OLED) { WelcomeScreen(AppSettings(), {}, {}, errorMessage = welcomeError, startStep = WelcomeStep.BETA) } }
    shot("settings_welcome")
    welcomeError = "Could not save. Try again."
    film("settings_welcome_error", 6, 33)

    var chosen by mutableStateOf<String?>(null)
    var open by mutableStateOf(true)
    var apps by mutableStateOf<List<ExternalTextApp>?>(null)
    val found = listOf("DeepL", "Translate", "Notes").mapIndexed { index, name ->
        ExternalTextApp(name, name, "Translate text", TextIntentMechanism.entries.first(), "demo/$name", isSecondary = index == 2)
    }
    show {
        FrogReaderTheme(AppTheme.OLED) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                if (open) ExternalTextAppPickerDialog(
                    ExternalTextAction.TRANSLATE, chosen, { chosen = it.id }, { open = false }, onReset = { chosen = null }, apps = apps,
                )
            }
        }
    }
    apps = found
    film("settings_picker_loaded", 7, 33)
    settle()
    step("DeepL", "settings_picker_choose", 7)
    step("Other apps (1)", "settings_picker_more", 7)
    step("Close", "settings_picker_close", 9)
}
