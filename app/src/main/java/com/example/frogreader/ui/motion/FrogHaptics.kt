package com.example.frogreader.ui.motion

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat

/**
 * What the app says through touch, by meaning. Screens never pick a vibration themselves.
 *
 * Plain taps that open something stay silent: the picture answers them. Phones with a modern motor get
 * short composed effects for [lift], [drop], [confirm] and [threshold]; the rest use the system's own.
 * Unlike the platform local, this one also reaches bottom panels and dialogs, with the setting applied.
 */
@Stable
internal open class FrogHaptics {
    /** Another option of several: a tab, a filter, a day, a theme, a ticked book. */
    open fun tick() {}

    /** One notch of something dragged continuously: a slider, a chart, a neighbour stepping aside. */
    open fun detent() {}

    open fun toggle(on: Boolean) {}

    /** A long press took hold and opens a menu. */
    open fun hold() {}

    /** Something was picked up, and then put down in its new place. */
    open fun lift() {}
    open fun drop() {}

    /** A swipe went past the point where letting go acts, or came back from it. */
    open fun threshold(passed: Boolean) {}

    /** Something finished: saved, added, imported. */
    open fun confirm() {}
    open fun reject() {}

    companion object {
        val Silent = FrogHaptics()
    }
}

internal val LocalFrogHaptics = staticCompositionLocalOf { FrogHaptics.Silent }

@Composable
internal fun rememberFrogHaptics(enabled: Boolean): FrogHaptics {
    val view = LocalView.current
    return remember(view, enabled) { if (enabled) DeviceHaptics(view) else FrogHaptics.Silent }
}

private class DeviceHaptics(private val view: View) : FrogHaptics() {
    private val rich: ComposedEffects? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) RichHaptics.of(view.context) else null
    private var lastDetent = 0L

    override fun tick() = system(HapticFeedbackConstantsCompat.SEGMENT_TICK)

    override fun detent() {
        // A fast drag crosses notches quicker than a motor can stop: past this rate they blur into a buzz.
        val now = SystemClock.uptimeMillis()
        if (now - lastDetent < 28) return
        lastDetent = now
        system(HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK)
    }

    override fun toggle(on: Boolean) =
        system(if (on) HapticFeedbackConstantsCompat.TOGGLE_ON else HapticFeedbackConstantsCompat.TOGGLE_OFF)

    override fun hold() = system(HapticFeedbackConstants.LONG_PRESS)

    override fun lift() {
        if (rich != null) rich.lift() else system(HapticFeedbackConstants.LONG_PRESS)
    }

    override fun drop() {
        if (rich != null) rich.drop() else system(HapticFeedbackConstantsCompat.GESTURE_END)
    }

    override fun threshold(passed: Boolean) {
        if (rich != null) rich.threshold(passed)
        else system(if (passed) HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE
            else HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_DEACTIVATE)
    }

    override fun confirm() {
        if (rich != null) rich.confirm() else system(HapticFeedbackConstantsCompat.CONFIRM)
    }

    override fun reject() = system(HapticFeedbackConstantsCompat.REJECT)

    private fun system(constant: Int) {
        ViewCompat.performHapticFeedback(view, constant)
    }
}

private interface ComposedEffects {
    fun lift()
    fun drop()
    fun threshold(passed: Boolean)
    fun confirm()
}

/** Composed effects, only where the motor can really play them. The system still applies the user's touch vibration level. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class RichHaptics private constructor(private val vibrator: Vibrator) : ComposedEffects {
    private val touch = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)

    private val lifted = effect { addPrimitive(Composition.PRIMITIVE_LOW_TICK, .5f).addPrimitive(Composition.PRIMITIVE_CLICK, .75f, 18) }
    private val dropped = effect { addPrimitive(Composition.PRIMITIVE_CLICK, .6f).addPrimitive(Composition.PRIMITIVE_LOW_TICK, .4f, 40) }
    private val passed = effect { addPrimitive(Composition.PRIMITIVE_CLICK, .5f) }
    private val returned = effect { addPrimitive(Composition.PRIMITIVE_TICK, .4f) }
    private val confirmed = effect { addPrimitive(Composition.PRIMITIVE_TICK, .5f).addPrimitive(Composition.PRIMITIVE_CLICK, .85f, 70) }

    override fun lift() = play(lifted)
    override fun drop() = play(dropped)
    override fun threshold(passed: Boolean) = play(if (passed) this.passed else returned)
    override fun confirm() = play(confirmed)

    private fun play(effect: VibrationEffect) = vibrator.vibrate(effect, touch)

    private fun effect(build: Composition.() -> Unit) = VibrationEffect.startComposition().apply(build).compose()

    companion object {
        fun of(context: Context): RichHaptics? {
            val vibrator = context.getSystemService(Vibrator::class.java) ?: return null
            val able = vibrator.areAllPrimitivesSupported(
                Composition.PRIMITIVE_CLICK, Composition.PRIMITIVE_TICK, Composition.PRIMITIVE_LOW_TICK,
            )
            return if (able) RichHaptics(vibrator) else null
        }
    }
}
