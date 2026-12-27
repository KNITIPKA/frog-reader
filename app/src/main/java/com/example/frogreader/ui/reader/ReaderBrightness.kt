package com.example.frogreader.ui.reader

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.pow

/**
 * The window brightness override is LINEAR backlight power, but the system
 * slider is perceptual — a γ-curve maps between the two so our slider feels
 * like the system one and can dim to the real minimum (a linear floor of 3%
 * looked like ~20% brightness).
 */
internal fun brightnessPosition(value: Float): Float = value.coerceIn(0f, 1f).pow(1f / 2.2f)

internal fun brightnessFromPosition(position: Float): Float = position.coerceIn(0f, 1f).pow(2.2f)

/**
 * Brightness of the page: set by hand, or "Auto", the level of the phone with its own adaptive brightness in charge.
 * On Auto the slider follows the phone. The sun turns with the light.
 */
@Composable
internal fun ReaderBrightnessRow(brightness: Float?, colors: ReaderColors, onChange: (Float?) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val auto = brightness == null
    val position = brightnessPosition(brightness ?: rememberSystemBrightness().value)
    val turn = animateFloatAsState(position * 180f + if (auto) 90f else 0f, FrogMotion.move(.1f), label = "sun")
    SettingsGroup {
        PanelRow(colors, mark = { ReaderGlyphIcon(ReaderGlyphs.Sun, it, 18.dp, turn = { turn.value }) }) {
            SettingSlider(position, { onChange(brightnessFromPosition(it)) }, colors, stringResource(R.string.reader_brightness), Modifier.weight(1f))
            val source = remember { MutableInteractionSource() }
            val fill by animateColorAsState(if (auto) colors.selectedControl else colors.controlButton, FrogMotion.fade(), label = "autoBrightness")
            Box(
                Modifier.pressScale(source).clip(RoundedCornerShape(PanelFillCorner)).background(fill)
                    .selectable(auto, source, indication = null, role = Role.Switch) {
                        haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                        onChange(null)
                    }
                    .heightIn(min = 40.dp).padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.reader_brightness_auto), style = PanelText,
                    color = if (auto) colors.onSelectedControl else colors.onChrome,
                )
            }
        }
    }
}

@Composable
private fun rememberSystemBrightness(): State<Float> {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val level = remember(resolver) { mutableFloatStateOf(.5f) }
    suspend fun read() {
        level.floatValue = withContext(Dispatchers.IO) {
            runCatching { Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(.5f)
        }
    }
    LaunchedEffect(resolver) { read() }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scope.launch { read() }
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, observer)
        }.isSuccess
        onDispose { if (registered) resolver.unregisterContentObserver(observer) }
    }
    return level
}
