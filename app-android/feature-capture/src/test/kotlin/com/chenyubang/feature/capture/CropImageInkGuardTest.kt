package com.chenyubang.feature.capture

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * P18 导出墨迹自检：纯白/近乎全白判失败，有内容放行。
 * 用 setPixels 直接构造像素——Robolectric 的 Canvas.drawColor 不落像素，不能用来造图。
 */
@RunWith(RobolectricTestRunner::class)
class CropImageInkGuardTest {
    private fun bitmap(inkRatio: Float): Bitmap {
        val width = 663
        val height = 214
        val pixels = IntArray(width * height) { Color.WHITE }
        val inkPixels = (pixels.size * inkRatio).toInt()
        for (i in 0 until inkPixels) pixels[i] = Color.BLACK
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    @Test
    fun pureWhiteFails() {
        assertFalse("pure white must fail", CropInkGuard.hasInk(bitmap(0f)))
    }

    @Test
    fun tinyInkFails() {
        assertFalse("0.1% ink must fail", CropInkGuard.hasInk(bitmap(0.001f)))
    }

    @Test
    fun realInkPasses() {
        assertTrue("5% ink must pass", CropInkGuard.hasInk(bitmap(0.05f)))
    }

    @Test
    fun denseInkPasses() {
        assertTrue("30% ink must pass", CropInkGuard.hasInk(bitmap(0.30f)))
    }
}
