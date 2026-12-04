package com.chenyubang.docscan

import kotlin.math.roundToInt

/** P18 拉正后即时预览与导出共用的滤镜三态。 */
enum class ScanFilterMode {
    COLOR,
    GRAYSCALE,
    BLACK_WHITE,
}

/** 在 ARGB_8888 像素数组上做灰度 / Otsu 黑白；不依赖 OpenCV native，便于 JVM 单测。 */
object ScanFilter {
    private const val ALPHA_MASK = -16777216
    private const val BYTE_MASK = 0xFF
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val LUM_R = 0.299f
    private const val LUM_G = 0.587f
    private const val LUM_B = 0.114f
    private const val HIST_SIZE = 256
    private const val MAX_VALUE = 255
    private const val ZERO_THRESHOLD = 0

    fun apply(
        pixels: IntArray,
        mode: ScanFilterMode,
    ): IntArray =
        when (mode) {
            ScanFilterMode.COLOR -> pixels.copyOf()
            ScanFilterMode.GRAYSCALE -> grayscale(pixels)
            ScanFilterMode.BLACK_WHITE -> binarize(grayscale(pixels))
        }

    fun grayscale(pixels: IntArray): IntArray {
        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            val color = pixels[i]
            val red = (color shr RED_SHIFT) and BYTE_MASK
            val green = (color shr GREEN_SHIFT) and BYTE_MASK
            val blue = color and BYTE_MASK
            val luminance =
                (red * LUM_R + green * LUM_G + blue * LUM_B)
                    .roundToInt()
                    .coerceIn(ZERO_THRESHOLD, MAX_VALUE)
            out[i] = opaque(color, luminance)
        }
        return out
    }

    fun binarize(gray: IntArray): IntArray {
        val threshold = otsuThreshold(gray)
        val out = IntArray(gray.size)
        for (i in gray.indices) {
            val luminance =
                if (((gray[i] shr RED_SHIFT) and BYTE_MASK) > threshold) MAX_VALUE else ZERO_THRESHOLD
            out[i] = opaque(gray[i], luminance)
        }
        return out
    }

    /** Otsu 全局阈值：遍历 0–254 求类间方差最大者。 */
    fun otsuThreshold(gray: IntArray): Int {
        if (gray.isEmpty()) return ZERO_THRESHOLD
        val histogram = IntArray(HIST_SIZE)
        for (color in gray) histogram[(color shr RED_SHIFT) and BYTE_MASK]++
        val total = gray.size
        var sumAll = 0
        for (t in 0 until HIST_SIZE) sumAll += t * histogram[t]
        var weightBackground = 0
        var sumBackground = 0
        var bestVariance = -1.0
        var bestThreshold = ZERO_THRESHOLD
        for (t in 0 until HIST_SIZE - 1) {
            weightBackground += histogram[t]
            val weightForeground = total - weightBackground
            sumBackground += t * histogram[t]
            if (weightBackground > 0 && weightForeground > 0) {
                val meanBackground = sumBackground.toDouble() / weightBackground
                val meanForeground = (sumAll - sumBackground).toDouble() / weightForeground
                val diff = meanBackground - meanForeground
                val variance = weightBackground.toDouble() * weightForeground * diff * diff
                if (variance > bestVariance) {
                    bestVariance = variance
                    bestThreshold = t
                }
            }
        }
        return bestThreshold
    }

    private fun opaque(
        color: Int,
        luminance: Int,
    ): Int =
        (color and ALPHA_MASK) or
            (luminance shl RED_SHIFT) or
            (luminance shl GREEN_SHIFT) or
            luminance
}
