package androidx.pdf.view

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import java.time.Duration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SelectionLoupeTest {
    private val view = View(RuntimeEnvironment.getApplication()).apply { layout(0, 0, 1080, 2000) }
    private val loupe = SelectionLoupe(view)
    private val canvas = Canvas(Bitmap.createBitmap(1080, 2000, Bitmap.Config.ARGB_8888))

    private fun frame(): Boolean {
        var drawn = false
        loupe.draw(canvas) { drawn = true }
        ShadowSystemClock.advanceBy(Duration.ofMillis(16))
        return drawn
    }

    /** While a finger moves, the place is given anew with every frame; that kept the loupe from ever appearing. */
    @Test
    fun appearsWhileItsPlaceIsGivenWithEveryFrame() {
        assertFalse(frame())
        val drawn = (1..10).map { loupe.show(500f + it, 900f, 30f, glideAcross = true); frame() }
        assertTrue("$drawn", drawn.drop(1).all { it })
        loupe.hide()
        repeat(40) { frame() }
        assertFalse(frame())
    }
}
