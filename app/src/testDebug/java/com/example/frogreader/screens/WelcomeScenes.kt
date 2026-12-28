package com.example.frogreader.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.ui.onboarding.WelcomeScreen
import com.example.frogreader.ui.onboarding.WelcomeStep
import com.example.frogreader.ui.theme.FrogReaderTheme
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.ReaderChromeStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.example.frogreader.ui.theme.ThemeWhenSeen
import com.example.frogreader.ui.theme.colorSchemeFor
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

/** The first launch in the whole app: every step, back again, and the buttons turning into the library dock. */
internal fun AppDriver.welcome(app: FrogReaderApp, theme: AppTheme) {
    runBlocking { app.settingsRepository.updateApp { it.copy(theme = theme, followSystemTheme = false) } }
    File(app.noBackupFilesDir, "welcome_state.json").writeText("""{"completed":false}""")
    restart()
    systemBars()
    shot("34_welcome_1")
    check(!has("Library")) { "The library can be reached under the setup" }
    click("Get started", settleMillis = 0)
    film("34_welcome_step", 8, 40)
    settle()
    shot("34_welcome_2")
    // Material You loses its switch in Dusk and gets it back: nothing around it may move.
    val names = mapOf(AppTheme.WHITE to "Light", AppTheme.SEPIA to "Beige", AppTheme.DUSK to "Dusk", AppTheme.OLED to "Midnight")
    click(if (theme == AppTheme.DUSK) "Midnight" else "Dusk", settleMillis = 0)
    film("34_welcome_only_in", 12, 32)
    settle()
    click(names.getValue(theme), settleMillis = 0)
    film("34_welcome_only_in_back", 12, 32)
    settle()
    // Going on before the hidden step has taken the new theme: it must not come in with the old one.
    click(if (theme == AppTheme.OLED) "Light" else "Midnight", settleMillis = 0)
    click("Continue", settleMillis = 0)
    film("34_welcome_hurried", 4, 48)
    settle()
    back()
    click(names.getValue(theme))
    click("Continue")
    click("Scroll", settleMillis = 0)
    film("34_welcome_scroll", 12, 48)
    settle()
    click("Pages", settleMillis = 0)
    film("34_welcome_pages", 12, 48)
    settle()
    click("Scroll")
    click("Volume-key paging")
    click("Classic. Full-width bars at the top and bottom of the page")
    shot("34_welcome_3")
    click("Continue")
    shot("34_welcome_4")
    click("Support the project", settleMillis = 0)
    shot("34_welcome_4_notice", 600)
    settle(5_000)
    back()
    check(has("Continue")) { "Back did not return to the step before" }
    click("Continue")
    click("Open library", settleMillis = 0)
    film("34_welcome_finish", 14, 32)
    settle()
    shot("34_welcome_library")
    check(has("Library") && has("Quick add") && has("Profile")) { "The dock did not become the library's" }
    runBlocking {
        val saved = app.settingsRepository.appSettings.first()
        check(app.settingsRepository.settings.first().readingMode == ReadingMode.SCROLL) { "The reading mode was not saved" }
        check(!saved.volumeKeyPaging && saved.readerChromeStyle == ReaderChromeStyle.REGULAR && saved.theme == theme) { "Choices were lost: $saved" }
    }
    // The same picture of the bars and the same contacts in Settings.
    click("Profile")
    click("Settings")
    shot("34_settings")
    click("Reading")
    shot("34_settings_reading")
    click("Back")
    scroll(3_000f)
    click("Frog Reader Debug")
    shot("34_settings_about")
    back()
}

/** What nobody sees is left alone by a new theme until the screen rests, and has it at once when it comes into view. */
internal fun AppDriver.welcomeHiddenTheme() {
    var theme by mutableStateOf(AppTheme.WHITE)
    var hidden by mutableStateOf(true)
    var painted = Color.Unspecified
    var builds = 0
    val probe: @Composable () -> Unit = {
        painted = MaterialTheme.colorScheme.surface
        builds++
    }
    var inView = Color.Unspecified
    show { FrogReaderTheme(theme) {
        inView = MaterialTheme.colorScheme.surface
        ThemeWhenSeen(hidden, content = probe)
    } }
    settle(1_000)
    val before = builds
    theme = AppTheme.OLED
    settle(200)
    check(inView == colorSchemeFor(AppTheme.OLED).surface) { "What is in view did not change at once" }
    check(builds == before && painted == colorSchemeFor(AppTheme.WHITE).surface) { "A hidden screen was rebuilt in the frame of the theme" }
    // The wait for rest runs on the real clock.
    repeat(40) { if (builds == before) { Thread.sleep(50); settle(50) } }
    check(painted == colorSchemeFor(AppTheme.OLED).surface) { "A hidden screen never took the theme" }
    theme = AppTheme.SEPIA
    settle(100)
    hidden = false
    settle(50)
    check(painted == colorSchemeFor(AppTheme.SEPIA).surface) { "A screen came into view in old colors" }
    restart()
}

/** Every step on phones of other shapes. Ordinary ones must show a step whole. */
internal fun AppDriver.welcomeSizes(theme: AppTheme) {
    fun steps(name: String, size: String, fontScale: Float = 1f, rtl: Boolean = false, whole: Boolean = false, bars: Int = 24) {
        RuntimeEnvironment.setQualifiers(size)
        RuntimeEnvironment.setFontScale(fontScale)
        restart()
        systemBars(bottom = bars)
        for (follows in listOf(false, true)) for (step in WelcomeStep.entries) {
            if (follows && step != WelcomeStep.LOOK) continue
            // The key: another picture would otherwise restore the step of the one before.
            show { key(name, step, follows) {
                CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    FrogReaderTheme(theme) {
                        WelcomeScreen(AppSettings(theme = theme, followSystemTheme = follows), {}, {}, startStep = step)
                    }
                }
            } }
            systemBars(bottom = bars)
            check(has(if (step == WelcomeStep.BETA) "Open library" else if (step == WelcomeStep.WELCOME) "Get started" else "Continue"))
            shot("35_welcome_${name}_${step.ordinal + 1}${if (follows) "_follows" else ""}")
            if (whole) check(hiddenBelow() == 0f) { "$name: ${step.name} does not fit, ${hiddenBelow()} px are hidden" }
        }
    }
    try {
        steps("short", "w360dp-h640dp-420dpi", whole = true)
        steps("short_buttons", "w360dp-h640dp-420dpi", whole = true, bars = 48)
        steps("usual", "w393dp-h852dp-420dpi", whole = true)
        steps("large", "w360dp-h800dp-420dpi", fontScale = 1.5f)
        steps("landscape", "w852dp-h393dp-land-420dpi")
        steps("rtl", "w393dp-h852dp-420dpi", rtl = true)
    } finally {
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers("w411dp-h923dp-port-420dpi")
        restart()
    }
}
