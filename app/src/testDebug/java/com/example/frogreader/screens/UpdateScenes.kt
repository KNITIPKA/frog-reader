package com.example.frogreader.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.GitHubReleaseEntry
import com.example.frogreader.data.model.GitHubUpdate
import com.example.frogreader.data.update.UpdateCheckStatus
import com.example.frogreader.data.update.UpdateFailure
import com.example.frogreader.data.update.UpdateState
import com.example.frogreader.data.update.UpdateTransfer
import com.example.frogreader.ui.settings.UpdateNotifications
import com.example.frogreader.ui.settings.UpdateSettingsPage
import com.example.frogreader.ui.theme.FrogReaderTheme
import org.robolectric.RuntimeEnvironment

private val Notes = """
    ## What's new
    - A complete redesign of the whole app, from the library to the reader menus, with new animations and haptics
    - Dusk, a new dark grey theme you can also choose for the night
    - Statistics is here: charts, reading rhythm, timeline, and your reading style
    - Import whole Obsidian vaults and Markdown folders: each one appears as its own folder in the app
    - Adjustable paragraph spacing
    - Sort books in a folder by series
    ## Performance
    - The whole app feels faster and smoother
    - Books open right on your page, with no loading screen
    ## Improvements
    - Page curl follows your finger, bends like paper, and moves more smoothly
    - Send books to Frog Reader from other apps with Share
    - Tapping a footnote now shows it in a card instead of sending you to the last pages of the book
    ## Bug fixes
    - Text no longer jumps right after a book opens
    - All FB2 books in a ZIP are added, not only the first
""".trimIndent()

/** The page of updates in every state that has its own look, on a tall screen, then in large text and mirrored. */
internal fun AppDriver.updates(theme: AppTheme) {
    val offer = GitHubUpdate(9, 9, 28, "Beta 5", Notes, 52_773_324, "", "", versionName = "Beta 5", publishedAt = "2027-01-04T10:00:00Z")
    val installed = UpdateState("Beta 4", 8, initialized = true, check = UpdateCheckStatus.UP_TO_DATE)
    val offered = installed.copy(check = UpdateCheckStatus.AVAILABLE, offer = offer)
    val several = offer.copy(
        releases = listOf(
            GitHubReleaseEntry(tagName = "beta-6", title = "Beta 6", notes = "## Bug fixes\n- One thing\n- Another thing", publishedAt = "2027-02-04T10:00:00Z", versionCode = 10),
            GitHubReleaseEntry(tagName = "beta-5", title = "Beta 5", notes = Notes, publishedAt = "2027-01-04T10:00:00Z", versionCode = 9, prerelease = true),
            GitHubReleaseEntry(tagName = "beta-4", title = "Beta 4", notes = "", publishedAt = "2026-12-02T10:00:00Z", versionCode = 8, isInstalled = true),
        ),
    )
    var state by mutableStateOf(installed)
    fun page() = show {
        FrogReaderTheme(theme) {
            UpdateSettingsPage(
                state, {}, {}, {}, {}, {}, {},
                hasInstallPermissionOverride = true, notifications = UpdateNotifications(allowed = true, ask = {}, askOnce = {}),
            )
        }
    }
    fun look(name: String, next: UpdateState) {
        state = next
        settle()
        shot(name)
    }

    // Drawn alone, the dock keeps its last button: pages without one go first.
    page()
    shot("35_update_current")
    look("35_update_checking", installed.copy(check = UpdateCheckStatus.CHECKING))
    look("35_update_offline", installed.copy(check = UpdateCheckStatus.NETWORK))
    look("35_update_offer", offered)
    look("35_update_ready", offered.copy(transfer = UpdateTransfer.Ready(offer)))
    look("35_update_failed", offered.copy(transfer = UpdateTransfer.Failed(offer, UpdateFailure.NETWORK)))
    look("35_update_long_name", offered.copy(installedVersion = "0.12.4-debug-preview", offer = offer.copy(title = "Debug Preview 19")))
    try {
        RuntimeEnvironment.setQualifiers("+h1900dp")
        restart()
        state = offered
        page()
        shot("35_update_whole")
        look("35_update_several", offered.copy(offer = several))
        state = offered
        RuntimeEnvironment.setQualifiers("+w320dp-h1900dp")
        RuntimeEnvironment.setFontScale(1.5f)
        restart()
        page()
        shot("35_update_large")
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers("+ar-ldrtl-w411dp-h923dp")
        restart()
        page()
        shot("35_update_mirrored")
    } finally {
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers("+en-ldltr-w411dp-h923dp")
        restart()
    }
}
