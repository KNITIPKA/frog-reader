package com.example.frogreader.reader.pdf

import android.content.Context
import androidx.pdf.PdfSandboxHandle
import com.example.frogreader.ui.reader.pdf.PdfSandboxWarmup
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class PdfSandboxWarmupTest {
    private fun context(): Context = mock(Context::class.java).also {
        whenever(it.applicationContext).thenReturn(it)
    }

    @Test
    fun `warms only when foregrounded with PDF books and releases after background delay`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var created = 0
        var closed = 0
        val warmup = PdfSandboxWarmup(
            context = context(),
            startInitialization = {
                created++
                object : PdfSandboxHandle {
                    override fun close() {
                        closed++
                    }
                }
            },
            dispatcher = dispatcher,
            backgroundReleaseDelayMillis = 5_000L,
        )

        warmup.onActivityStarted()
        runCurrent()
        assertEquals("Do not warm sandbox if library has no PDFs", 0, created)

        warmup.markPdfLibraryPresent()
        runCurrent()
        assertEquals(1, created)
        assertEquals(0, closed)

        // Returning to foreground before the grace period cancels release.
        warmup.onActivityStopped()
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(0, closed)
        warmup.onActivityStarted()
        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(0, closed)

        // Staying backgrounded past the grace period releases the handle.
        warmup.onActivityStopped()
        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(1, closed)

        // Returning to foreground warms again.
        warmup.onActivityStarted()
        runCurrent()
        assertEquals(2, created)

        // Memory pressure releases immediately.
        warmup.releaseNow()
        assertEquals(2, closed)
    }
}
