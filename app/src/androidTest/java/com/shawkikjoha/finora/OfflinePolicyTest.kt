package com.shawkikjoha.finora

import android.Manifest
import java.io.File
import com.shawkikjoha.finora.backup.clearTransferCache
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class OfflinePolicyTest {
    @Suppress("DEPRECATION")
    @Test fun installedAppDisablesAutomaticBackupAndHasNoInternetPermission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertEquals("com.shawkikjoha.finora", context.packageName)
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        val requested = info.requestedPermissions.orEmpty().toSet()
        assertTrue(Manifest.permission.RECEIVE_BOOT_COMPLETED in requested)
        assertTrue("android.permission.POST_NOTIFICATIONS" in requested)
        val allowed = setOf("android.permission.USE_BIOMETRIC", "android.permission.USE_FINGERPRINT",
            "android.permission.POST_NOTIFICATIONS", Manifest.permission.RECEIVE_BOOT_COMPLETED,
            context.packageName + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        assertEquals(emptySet<String>(), requested - allowed)
    }

    @Test fun interruptedTransfersLeaveNoNamedCacheFiles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "privacy-" + java.util.UUID.randomUUID())
        check(dir.mkdir())
        try {
            val scratch = listOf(File.createTempFile("finora-", ".zip", dir),
                File.createTempFile("restore-", ".zip", dir), File.createTempFile("export-", ".tmp", dir))
            val unrelated = File(dir, "finora-personal.zip").apply { writeText("keep") }
            clearTransferCache(dir)
            assertTrue(scratch.none { it.exists() })
            assertEquals("keep", unrelated.readText())
        } finally {
            dir.deleteRecursively()
        }
    }
}
