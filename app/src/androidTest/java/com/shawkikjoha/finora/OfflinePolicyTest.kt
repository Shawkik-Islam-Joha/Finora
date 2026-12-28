package com.shawkikjoha.finora

import android.Manifest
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
        assertFalse(Manifest.permission.INTERNET in info.requestedPermissions.orEmpty())
    }
}
