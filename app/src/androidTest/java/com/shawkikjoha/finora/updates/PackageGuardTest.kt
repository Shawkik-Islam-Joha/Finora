package com.shawkikjoha.finora.updates

import android.app.job.JobScheduler
import android.content.ComponentName
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PackageGuardTest {
    @Test fun firstLaunchRegistersOneWeeklyCheckWithoutOpeningSettings() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val scheduler = requireNotNull(app.getSystemService(JobScheduler::class.java))
        val service = ComponentName(app, UpdateJob::class.java)
        fun checks() = scheduler.allPendingJobs.filter { it.service == service && it.isPeriodic }
        runBlocking {
            withTimeout(5000) {
                while (checks().isEmpty()) delay(50)
            }
        }
        val job = checks().single()
        assertEquals(7 * 86400000L, job.intervalMillis)
        assertTrue(job.isPersisted)
    }

    @Test fun rejectsInstalledAndInvalidApksAndSharesOnlyUpdaterCache() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val release = Release(requireNotNull(Version.parse("9.0.0")), "", "", false, null)
        val dir = app.updateDir.apply { mkdirs() }
        val apk = File.createTempFile("test", ".apk", dir)
        val authority = app.packageName + ".updates"
        try {
            val uri = FileProvider.getUriForFile(app, authority, apk)
            assertEquals(authority, uri.authority)
            assertEquals("content", uri.scheme)
            assertThrows(IllegalArgumentException::class.java) {
                FileProvider.getUriForFile(app, authority, File(app.cacheDir, "private.zip"))
            }
            assertThrows(UpdateError::class.java) { app.verifyPackage(apk, release) }
            assertThrows(UpdateError::class.java) {
                app.verifyPackage(File(app.applicationInfo.sourceDir), release)
            }
        } finally {
            apk.delete()
        }
    }
}
