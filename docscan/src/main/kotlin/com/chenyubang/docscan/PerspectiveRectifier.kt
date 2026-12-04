package com.chenyubang.docscan

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** 一次 getPerspectiveTransform + 一次 warpPerspective 拉正，随后套用滤镜。 */
object PerspectiveRectifier {
    private const val MAX_OUTPUT_DIM = 4096
    private const val QUAD_COORDS = 2
    private const val ORIGIN = 0.0

    @Suppress("SpreadOperator")
    fun rectify(
        bitmap: Bitmap,
        quad: FloatArray,
        mode: ScanFilterMode,
    ): Bitmap? {
        if (!PaperDetector.ensureLoaded() || !QuadGeometry.isQuad(quad)) return null
        val (width, height) = QuadGeometry.outputSize(quad, bitmap.width, bitmap.height, MAX_OUTPUT_DIM)
        val source = Mat()
        val warped = Mat()
        return try {
            Utils.bitmapToMat(bitmap, source)
            val pixels = QuadGeometry.toPixelPoints(quad, bitmap.width, bitmap.height)
            val src = MatOfPoint2f(*points(pixels))
            val dst =
                MatOfPoint2f(
                    Point(ORIGIN, ORIGIN),
                    Point(width.toDouble(), ORIGIN),
                    Point(width.toDouble(), height.toDouble()),
                    Point(ORIGIN, height.toDouble()),
                )
            val matrix = Imgproc.getPerspectiveTransform(src, dst)
            try {
                Imgproc.warpPerspective(
                    source,
                    warped,
                    matrix,
                    Size(width.toDouble(), height.toDouble()),
                    Imgproc.INTER_LINEAR,
                )
            } finally {
                src.release()
                dst.release()
                matrix.release()
            }
            val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(warped, output)
            val argb = IntArray(width * height)
            output.getPixels(argb, 0, width, 0, 0, width, height)
            output.setPixels(ScanFilter.apply(argb, mode), 0, width, 0, 0, width, height)
            output
        } finally {
            source.release()
            warped.release()
        }
    }

    private fun points(pixels: FloatArray): Array<Point> =
        Array(QuadGeometry.CORNERS) { i ->
            Point(pixels[i * QUAD_COORDS].toDouble(), pixels[i * QUAD_COORDS + 1].toDouble())
        }
}
