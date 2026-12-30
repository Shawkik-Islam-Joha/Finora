package com.shawkikjoha.finora

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

// Gradle may uninstall the test app before CI collects logcat. Save only synthetic timings.
internal fun profileLog(sample: String, message: String) {
    Log.i("FinoraProfile", message)
    val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
    if (output.isBlank()) return
    runCatching { File(output, "finora-profile-$sample.txt").writeText("FinoraProfile $message\n") }
        .onFailure { Log.w("FinoraProfile", "Additional output directory unavailable") }
}
