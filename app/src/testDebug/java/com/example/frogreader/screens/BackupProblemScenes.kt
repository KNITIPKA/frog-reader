package com.example.frogreader.screens

import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.BackupProblem
import com.example.frogreader.data.update.UpdateCheckStatus
import com.example.frogreader.data.update.UpdateState
import com.example.frogreader.ui.settings.UpdateNotifications
import com.example.frogreader.ui.settings.UpdateSettingsPage
import com.example.frogreader.ui.theme.FrogReaderTheme
import kotlinx.coroutines.runBlocking

/** An automatic backup that was not made, in every place that says so, and the row about notifications. */
internal fun AppDriver.backupProblem(theme: AppTheme, app: FrogReaderApp) {
    val settings = app.settingsRepository
    fun fail(reason: BackupProblem, at: Long) = runBlocking { settings.recordBackupProblem(reason, at) }
    fail(BackupProblem.FOLDER, 1)
    settle()
    shot("33_backup_problem_library")
    click("Automatic backup was not made")
    shot("33_backup_problem_page")
    back()
    shot("33_backup_problem_settings")
    fail(BackupProblem.SPACE, 2)
    click("Backup")
    shot("33_backup_problem_space")
    runBlocking { settings.recordBackupAt(System.currentTimeMillis(), inFolder = true) }
    settle()
    shot("33_backup_problem_solved")
    restart()
    fail(BackupProblem.OTHER, 3)
    settle()
    click("Dismiss reminder")
    shot("33_backup_problem_dismissed")
    show {
        FrogReaderTheme(theme) {
            UpdateSettingsPage(
                UpdateState("1.0", 1, initialized = true, check = UpdateCheckStatus.UP_TO_DATE), {}, {}, {}, {}, {}, {},
                hasInstallPermissionOverride = true, notifications = UpdateNotifications(allowed = false, ask = {}, askOnce = {}),
            )
        }
    }
    shot("33_update_notifications_off")
    restart()
}
