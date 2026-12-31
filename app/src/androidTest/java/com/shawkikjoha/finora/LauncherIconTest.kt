package com.shawkikjoha.finora

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class LauncherIconTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun draw(layer: Drawable, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        layer.setBounds(0, 0, size, size)
        layer.draw(Canvas(bitmap))
        return bitmap
    }

    @Test fun packagedIconsUseSafeTransparentWalletLayers() {
        assertTrue(context.applicationInfo.icon in setOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round))
        assertTrue(context.packageManager.getApplicationIcon(context.applicationInfo) is AdaptiveIconDrawable)
        for (id in listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round)) {
            val icon = context.getDrawable(id) as AdaptiveIconDrawable
            assertEquals(Color.BLACK, draw(requireNotNull(icon.background), 108).getPixel(54, 54))
            val foreground = draw(requireNotNull(icon.foreground), 432)
            // 4 px per dp. Include antialiased coverage in the circular 66dp safe zone.
            var count = 0
            for (y in 0 until 432) for (x in 0 until 432) {
                val pixel = foreground.getPixel(x, y)
                if (Color.alpha(pixel) == 0) continue
                val dx = x - 215.5
                val dy = y - 215.5
                assertTrue(dx * dx + dy * dy <= 132 * 132)
                count++
            }
            assertTrue(count in 18000..30000)
            assertEquals(Color.WHITE, foreground.getPixel(161, 210))
            assertEquals(0, Color.alpha(foreground.getPixel(195, 210)))
            if (Build.VERSION.SDK_INT >= 33) {
                val themed = draw(requireNotNull(icon.monochrome), 432)
                assertTrue(foreground.sameAs(themed))
            }
        }
    }
}
