package com.chenyubang.docscan

import android.graphics.Bitmap

/** :docscan 对外唯一入口；feature-capture 只依赖此门面，不直接引 org.opencv 类型。 */
object DocScan {
    fun isAvailable(): Boolean = PaperDetector.ensureLoaded()

    fun detectQuad(bitmap: Bitmap): FloatArray? = PaperDetector.detect(bitmap)

    fun rectify(
        bitmap: Bitmap,
        quad: FloatArray,
        mode: ScanFilterMode,
    ): Bitmap? = PerspectiveRectifier.rectify(bitmap, quad, mode)
}
