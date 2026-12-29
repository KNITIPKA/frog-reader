package com.example.frogreader.reader

import android.app.Application
import androidx.core.content.edit
import com.example.frogreader.ui.reader.ReaderLineHint
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ReaderLineHintTest {
    private val prefs = ReaderLineHint.prefs(RuntimeEnvironment.getApplication())

    @Before fun forget() = prefs.edit(commit = true) { clear() }

    @Test fun `stays while the bars are open and is not shown again`() = runTest {
        val hint = ReaderLineHint(prefs)
        hint.offer(true)
        assertTrue(hint.shown)
        hint.offer(false)
        assertFalse(hint.shown)
        hint.offer(true)
        assertFalse(hint.shown)
        assertFalse(ReaderLineHint(prefs).also { it.offer(true) }.shown)
    }

    @Test fun `bars put away at once do not use it up`() = runTest {
        val hint = ReaderLineHint(prefs)
        val bars = launch { hint.offer(true) }
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(hint.shown)
        bars.cancel()
        hint.offer(false)
        assertFalse(hint.shown)
        launch { hint.offer(true) }
        advanceUntilIdle()
        assertTrue(hint.shown)
    }

    @Test fun `pressing the number is the end of it`() = runTest {
        val hint = ReaderLineHint(prefs)
        launch { hint.offer(true) }
        advanceTimeBy(1_000)
        runCurrent()
        hint.understood()
        assertFalse(hint.shown)
        hint.offer(true)
        assertFalse(hint.shown)
    }
}
