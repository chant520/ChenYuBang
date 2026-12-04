package com.chenyubang.docscan

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 四边形归一化四角的纯几何（不依赖 OpenCV native，便于 JVM 单测）。
 * 四角顺序固定 TL,TR,BR,BL；归一化值范围 0–1。
 */
@Suppress("TooManyFunctions")
object QuadGeometry {
    const val QUAD_SIZE = 8
    const val CORNERS = 4
    const val CORNER_COORDS = 2
    private const val COORDS = CORNER_COORDS
    private const val MIN_AREA_RATIO = 0.08
    private const val MIN_ASPECT = 1.2
    private const val MAX_ASPECT = 3.5
    private const val HALF = 0.5f
    private const val CONVEX_EPS = 1e-6

    fun isQuad(values: FloatArray?): Boolean =
        values != null &&
            values.size == QUAD_SIZE &&
            values.all { it in 0f..1f } &&
            isConvex(values)

    fun isAcceptable(
        values: FloatArray,
        imageWidth: Int,
        imageHeight: Int,
    ): Boolean {
        if (!isQuad(values)) return false
        val (width, height) = edgePixels(values, imageWidth, imageHeight)
        val aspect = if (width > 0f && height > 0f) max(width, height) / min(width, height) else 0f
        return abs(polygonArea(values)) >= MIN_AREA_RATIO && aspect in MIN_ASPECT..MAX_ASPECT
    }

    /** 把任意顺序的四点（x,y 对）重排为 TL,TR,BR,BL。 */
    fun orderQuad(points: FloatArray): FloatArray {
        require(points.size == QUAD_SIZE)
        val pairs =
            (0 until CORNERS).map { i -> points[i * COORDS] to points[i * COORDS + 1] }
        val byY = pairs.sortedBy { it.second }
        val top = byY.take(COORDS).sortedBy { it.first }
        val bottom = byY.drop(COORDS).sortedBy { it.first }
        return floatArrayOf(
            top[0].first,
            top[0].second,
            top[1].first,
            top[1].second,
            bottom[1].first,
            bottom[1].second,
            bottom[0].first,
            bottom[0].second,
        )
    }

    fun normalize(
        pixelPoints: FloatArray,
        imageWidth: Int,
        imageHeight: Int,
    ): FloatArray {
        require(pixelPoints.size == QUAD_SIZE)
        return FloatArray(QUAD_SIZE) { i ->
            val axis = i % COORDS
            val dimension = if (axis == 0) imageWidth else imageHeight
            if (dimension > 0) pixelPoints[i] / dimension else 0f
        }
    }

    fun toPixelPoints(
        values: FloatArray,
        imageWidth: Int,
        imageHeight: Int,
    ): FloatArray {
        require(values.size == QUAD_SIZE)
        return FloatArray(QUAD_SIZE) { i ->
            val axis = i % COORDS
            val dimension = if (axis == 0) imageWidth else imageHeight
            values[i] * dimension
        }
    }

    /** 输出尺寸 = 上下边长均值 / 左右边长均值，单次 clamp 到 maxDim，不放大。 */
    fun outputSize(
        values: FloatArray,
        imageWidth: Int,
        imageHeight: Int,
        maxDim: Int,
    ): Pair<Int, Int> {
        val (width, height) = edgePixels(values, imageWidth, imageHeight)
        val scale = min(1f, maxDim.toFloat() / max(width, height))
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }

    private fun edgePixels(
        values: FloatArray,
        imageWidth: Int,
        imageHeight: Int,
    ): Pair<Float, Float> {
        val topLeft = corner(values, 0, imageWidth, imageHeight)
        val topRight = corner(values, 1, imageWidth, imageHeight)
        val bottomRight = corner(values, 2, imageWidth, imageHeight)
        val bottomLeft = corner(values, CORNERS - 1, imageWidth, imageHeight)
        val top = distance(topLeft, topRight)
        val bottom = distance(bottomRight, bottomLeft)
        val left = distance(topLeft, bottomLeft)
        val right = distance(topRight, bottomRight)
        return (top + bottom) * HALF to (left + right) * HALF
    }

    private fun corner(
        values: FloatArray,
        index: Int,
        width: Int,
        height: Int,
    ): Pair<Float, Float> = values[index * COORDS] * width to values[index * COORDS + 1] * height

    private fun distance(
        a: Pair<Float, Float>,
        b: Pair<Float, Float>,
    ): Float = hypot(b.first - a.first, b.second - a.second)

    private fun polygonArea(values: FloatArray): Float {
        var sum = 0f
        for (i in 0 until CORNERS) {
            val next = (i + 1) % CORNERS
            sum += values[i * COORDS] * values[next * COORDS + 1] -
                values[next * COORDS] * values[i * COORDS + 1]
        }
        return sum * HALF
    }

    /** 相邻边叉积同号即凸；用于剔除手写划线/凹轮廓。 */
    private fun isConvex(values: FloatArray): Boolean {
        val crosses =
            (0 until CORNERS).map { i ->
                val a = values[i * COORDS] to values[i * COORDS + 1]
                val b = values[((i + 1) % CORNERS) * COORDS] to values[((i + 1) % CORNERS) * COORDS + 1]
                val c = values[((i + 2) % CORNERS) * COORDS] to values[((i + 2) % CORNERS) * COORDS + 1]
                (b.first - a.first) * (c.second - b.second) - (b.second - a.second) * (c.first - b.first)
            }
        return (crosses.all { it > CONVEX_EPS } || crosses.all { it < -CONVEX_EPS })
    }
}
