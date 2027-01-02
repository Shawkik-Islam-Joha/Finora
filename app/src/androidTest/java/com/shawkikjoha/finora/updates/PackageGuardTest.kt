package com.shawkikjoha.finora.updates

import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PackageGuardTest {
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
