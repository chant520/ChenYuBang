package com.chenyubang.feature.capture

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max

/**
 * 导出图墨迹自检：端侧 Skia 在特定框选/旋转组合下会画出纯白图，JVM 单测复现不出。
 * 落盘前网格采样，纯白/近乎全白判失败，由 P18 提示重拍/重框，不送 OCR。
 */
internal object CropInkGuard {
    private const val SAMPLE_STEPS = 32
    private const val INK_LUMINANCE = 245f
    private const val MIN_INK_RATIO = 0.002f
    private const val LUMINANCE_RED = 0.299f
    private const val LUMINANCE_GREEN = 0.587f
    private const val LUMINANCE_BLUE = 0.114f

    fun hasInk(bitmap: Bitmap): Boolean {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return false
        val stepX = max(1, width / SAMPLE_STEPS)
        val stepY = max(1, height / SAMPLE_STEPS)
        var sampled = 0
        var ink = 0
        var y = stepY / 2
        while (y < height) {
            var x = stepX / 2
            while (x < width) {
                sampled++
                if (luminance(bitmap.getPixel(x, y)) < INK_LUMINANCE) ink++
                x += stepX
            }
            y += stepY
        }
        return sampled > 0 && ink.toFloat() / sampled >= MIN_INK_RATIO
    }

    private fun luminance(color: Int): Float =
        Color.red(color) * LUMINANCE_RED + Color.green(color) * LUMINANCE_GREEN + Color.blue(color) * LUMINANCE_BLUE
}
