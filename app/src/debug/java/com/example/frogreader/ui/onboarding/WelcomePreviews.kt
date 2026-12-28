package com.example.frogreader.ui.onboarding

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.effectiveTheme
import com.example.frogreader.ui.theme.FrogReaderTheme

/** Without the app around it the setup draws its own dock; the links are real, saving is not. */
@Composable
private fun WelcomePreview(step: WelcomeStep, theme: AppTheme, follows: Boolean = false, error: String? = null) {
    var settings by remember { mutableStateOf(AppSettings(theme = theme, followSystemTheme = follows)) }
    FrogReaderTheme(settings.effectiveTheme(isSystemInDarkTheme()), settings.dynamicColor) {
        WelcomeScreen(settings, { settings = it }, onFinish = {}, errorMessage = error, startStep = step)
    }
}

@Preview(name = "Welcome", widthDp = 393, heightDp = 852, showSystemUi = true)
@Preview(name = "Welcome · short", widthDp = 360, heightDp = 640)
@Preview(name = "Welcome · large text", widthDp = 360, heightDp = 800, fontScale = 1.5f)
@Preview(name = "Welcome · landscape", widthDp = 852, heightDp = 393)
@Composable
internal fun WelcomeGreeting() = WelcomePreview(WelcomeStep.WELCOME, AppTheme.WHITE)

@Preview(name = "Look · follows the system", widthDp = 393, heightDp = 852, showSystemUi = true)
@Preview(name = "Look · short", widthDp = 360, heightDp = 640)
@Preview(name = "Look · narrow", widthDp = 320, heightDp = 640)
@Composable
internal fun WelcomeLook() = WelcomePreview(WelcomeStep.LOOK, AppTheme.SEPIA, follows = true)

@Preview(name = "Look · Midnight", widthDp = 393, heightDp = 852, showSystemUi = true)
@Composable
internal fun WelcomeLookMidnight() = WelcomePreview(WelcomeStep.LOOK, AppTheme.OLED)

@Preview(name = "Controls · Beige", widthDp = 393, heightDp = 852, showSystemUi = true)
@Preview(name = "Controls · short", widthDp = 360, heightDp = 640)
@Composable
internal fun WelcomeControls() = WelcomePreview(WelcomeStep.CONTROLS, AppTheme.SEPIA)

@Preview(name = "Beta · Dusk", widthDp = 393, heightDp = 852, showSystemUi = true)
@Preview(name = "Beta · short", widthDp = 360, heightDp = 640)
@Composable
internal fun WelcomeBeta() = WelcomePreview(WelcomeStep.BETA, AppTheme.DUSK)

@Preview(name = "Beta · could not save", widthDp = 393, heightDp = 852, showSystemUi = true)
@Composable
internal fun WelcomeError() =
    WelcomePreview(WelcomeStep.BETA, AppTheme.WHITE, error = "Couldn’t save your preferences. Please try again.")
