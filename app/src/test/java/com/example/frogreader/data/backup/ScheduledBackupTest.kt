package com.example.frogreader.data.backup

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.work.ListenableWorker.Result
import com.example.frogreader.data.BackupFrequency
import com.example.frogreader.data.BackupProblem
import com.example.frogreader.data.FailedBackup
import com.example.frogreader.data.SettingsRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class ScheduledBackupTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        val context = mock<Context>()
        val hints = mock<SharedPreferences>()
        whenever(context.applicationContext).thenReturn(context)
        whenever(context.filesDir).thenReturn(temporary.root)
        whenever(context.getSharedPreferences("boot_hints", Context.MODE_PRIVATE)).thenReturn(hints)
        whenever(hints.all).thenReturn(emptyMap<String, Any>())
        settings = SettingsRepository(context, PreferenceDataStoreFactory.create { File(temporary.root, "settings.preferences_pb") })
    }

    private suspend fun fail(failure: Exception, lastAttempt: Boolean = true, at: Long = 7) =
        scheduledBackup(settings, lastAttempt, { at }) { throw failure }

    private suspend fun problem() = settings.backupProblem.first()

    @Test
    fun `a backup that keeps failing is remembered with its reason`() = runTest {
        assertEquals(Result.retry(), fail(BackupFolderUnavailableException(), lastAttempt = false))
        assertNull("it may still work on the next attempt", problem())

        assertEquals(Result.failure(), fail(BackupFolderUnavailableException()))
        assertEquals(FailedBackup(BackupProblem.FOLDER, 7), problem())
        fail(SecurityException("the grant is gone"))
        assertEquals(BackupProblem.FOLDER, problem()!!.reason)
        fail(IOException("write failed: ENOSPC (No space left on device)"))
        assertEquals(BackupProblem.SPACE, problem()!!.reason)
        fail(IOException("the cloud is away"))
        assertEquals(BackupProblem.OTHER, problem()!!.reason)
    }

    @Test
    fun `the notice stays away once dismissed and returns with the next failure`() = runTest {
        fail(IOException(), at = 7)
        settings.backupProblemTold(problem()!!)
        assertEquals(FailedBackup(BackupProblem.OTHER, 7, told = true), problem())
        fail(IOException(), at = 8)
        assertEquals(FailedBackup(BackupProblem.OTHER, 8), problem())
    }

    @Test
    fun `whatever puts it right clears it`() = runTest {
        val cures = listOf<suspend () -> Unit>(
            { assertEquals(Result.success(), scheduledBackup(settings, false, { 9 }) {}) },
            { settings.recordBackupAt(9, inFolder = true) },
            { settings.setBackupFolder("content://other") },
            { settings.setBackupFrequency(BackupFrequency.OFF) },
        )
        for (cure in cures) {
            fail(IOException())
            cure()
            assertNull(problem())
        }
        fail(IOException())
        settings.recordBackupAt(9, inFolder = false)
        settings.setBackupFrequency(BackupFrequency.DAILY)
        assertEquals("the folder may still be broken", BackupProblem.OTHER, problem()!!.reason)
    }
}
