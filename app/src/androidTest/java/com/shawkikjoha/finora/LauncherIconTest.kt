package com.shawkikjoha.finora

import android.graphics.Path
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

    @Test fun standaloneMarkHasTransparentBackgroundAndCutouts() {
        val mark = draw(requireNotNull(context.getDrawable(R.drawable.ic_finora_mark)), 512)
        assertEquals(255, Color.alpha(mark.getPixel(158, 245)))
        assertEquals(0, Color.alpha(mark.getPixel(0, 0)))
        assertEquals(0, Color.alpha(mark.getPixel(219, 245))) // F
        assertEquals(0, Color.alpha(mark.getPixel(239, 310))) // Rising arrow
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

    @Test fun launcherEntryAndMasksAtSmallAndHighDensitySizes() {
        val pm = context.packageManager
        val intent = requireNotNull(pm.getLaunchIntentForPackage(context.packageName))
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        val icon = pm.getActivityIcon(intent) as AdaptiveIconDrawable
        for (size in listOf(24, 48, 72, 96, 144, 192)) {
            val actual = draw(icon, size)
            val round = draw(requireNotNull(context.getDrawable(R.mipmap.ic_launcher_round)), size)
            assertTrue("Round entry differs at $size", actual.sameAs(round))
            val edge = size.toFloat()
            val mid = edge / 2
            val radius = edge * .216f
            val masks = listOf(
                Path().apply { addCircle(mid, mid, mid, Path.Direction.CW) },
                Path().apply { addRoundRect(0f, 0f, edge, edge, radius, radius, Path.Direction.CW) },
                Path().apply {
                    val k = edge * .0865f
                    moveTo(mid, 0f)
                    cubicTo(edge-k, 0f, edge, k, edge, mid)
                    cubicTo(edge, edge-k, edge-k, edge, mid, edge)
                    cubicTo(k, edge, 0f, edge-k, 0f, mid)
                    cubicTo(0f, k, k, 0f, mid, 0f)
                    close()
                }
            )
            // The launcher shows the central 72 dp of a 108 dp adaptive layer.
            val layer = draw(requireNotNull(icon.foreground), size * 3 / 2)
            val start = size / 4
            val wallet = Bitmap.createBitmap(layer, start, start, size, size)
            val pixels = IntArray(size * size)
            wallet.getPixels(pixels, 0, size, 0, 0, size, size)
            val opaque = pixels.count { Color.alpha(it) >= 128 }
            assertTrue("Missing detail at $size", opaque in pixels.size / 5..pixels.size / 3)
            for (mask in masks) {
                val clipped = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                Canvas(clipped).apply {
                    clipPath(mask)
                    drawBitmap(wallet, 0f, 0f, null)
                }
                for (y in 0 until size) for (x in 0 until size) {
                    if (Color.alpha(wallet.getPixel(x, y)) >= 128) {
                        assertEquals(wallet.getPixel(x, y), clipped.getPixel(x, y))
                    }
                }
            }
        }
    }

    @Test fun themedWalletPreservesCutoutsWithSystemTints() {
        if (Build.VERSION.SDK_INT < 33) return
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val layer = requireNotNull(icon.monochrome).mutate()
        for ((ink, paper) in listOf(
            android.R.color.system_accent1_900 to android.R.color.system_accent1_100,
            android.R.color.system_accent1_100 to android.R.color.system_accent1_800
        )) {
            val foreground = context.getColor(ink)
            val background = context.getColor(paper)
            assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(foreground, background) >= 4.5)
            layer.setTint(foreground)
            val output = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
            output.eraseColor(background)
            layer.setBounds(0, 0, 432, 432)
            layer.draw(Canvas(output))
            assertEquals(foreground, output.getPixel(161, 210))
            assertEquals(background, output.getPixel(195, 210))
        }
    }
}
