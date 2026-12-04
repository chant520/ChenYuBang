package com.chenyubang.docscan

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 纸张四角检测：降采样 → 灰度模糊 → 亮区分割（主）→ Canny 轮廓（备）→ 几何/边缘校验。
 * 无合格四边形返回 null，交由旧 CropImage.suggest() 亮度包围盒回退。
 */
@Suppress("TooManyFunctions", "ReturnCount", "LongMethod", "ComplexMethod")
object PaperDetector {
    private const val NATIVE_LIB = "opencv_java4"
    private const val TARGET_LONG_EDGE = 1100
    private const val RGBA_CHANNELS = 4
    private const val QUAD_COORDS = 2
    private const val BYTE_MASK = 0xFF
    private const val BLUR_RADIUS = 1
    private const val BLUR_PASSES = 2
    private const val CLAHE_CLIP = 2.0
    private const val CLAHE_TILE = 24.0
    private const val CANNY_LOW = 40.0
    private const val CANNY_HIGH = 120.0
    private const val CLOSE_WIDE = 19.0
    private const val CLOSE_THIN = 3.0
    private const val EPSILON_RATIO = 0.025
    private const val MIN_AREA_RATIO = 0.07
    private const val TOP_CONTOURS = 16
    private const val MIN_EDGE_COVERAGE = 0.35f
    private const val EDGE_SAMPLES = 24
    private const val EDGE_RADIUS = 3
    private const val MIN_COMPONENT_RATIO = 0.08f
    private const val MAX_COMPONENT_RATIO = 0.97f
    private const val MIN_THRESHOLD = 16
    private const val MAX_THRESHOLD = 240
    private const val MAX_HULL_CORNERS = 4
    private const val HISTOGRAM_SIZE = 256
    private const val HALF = 0.5f

    private val NEIGHBOR_X = intArrayOf(-1, 0, 1, -1, 1, -1, 0, 1)
    private val NEIGHBOR_Y = intArrayOf(-1, -1, -1, 0, 0, 1, 1, 1)

    @Volatile
    private var loaded = false

    fun ensureLoaded(): Boolean {
        if (loaded) return true
        loaded = runCatching { System.loadLibrary(NATIVE_LIB) }.isSuccess
        return loaded
    }

    private class NativeState {
        val original = Mat()
        val resized = Mat()
        val gray = Mat()
        val blurred = Mat()
        val enhanced = Mat()
        val edges = Mat()
        val closedH = Mat()
        val closedV = Mat()
        val closed = Mat()
        val hierarchy = Mat()
        val horizontalKernel =
            Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(CLOSE_WIDE, CLOSE_THIN))
        val verticalKernel =
            Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(CLOSE_THIN, CLOSE_WIDE))
        val clahe = Imgproc.createCLAHE(CLAHE_CLIP, Size(CLAHE_TILE, CLAHE_TILE))
        val contours = ArrayList<MatOfPoint>()

        fun release() {
            clahe.collectGarbage()
            original.release()
            resized.release()
            gray.release()
            blurred.release()
            enhanced.release()
            edges.release()
            closedH.release()
            closedV.release()
            closed.release()
            hierarchy.release()
            horizontalKernel.release()
            verticalKernel.release()
            contours.forEach { it.release() }
        }
    }

    fun detect(bitmap: Bitmap): FloatArray? {
        if (!ensureLoaded()) return null
        val scale = TARGET_LONG_EDGE.toDouble() / max(bitmap.width, bitmap.height).toDouble()
        val width = max(1, (bitmap.width * scale).roundToInt())
        val height = max(1, (bitmap.height * scale).roundToInt())
        val state = NativeState()
        return try {
            Utils.bitmapToMat(bitmap, state.original)
            Imgproc.resize(state.original, state.resized, Size(width.toDouble(), height.toDouble()))
            val grayCode =
                if (state.original.channels() == RGBA_CHANNELS) Imgproc.COLOR_RGBA2GRAY else Imgproc.COLOR_RGB2GRAY
            Imgproc.cvtColor(state.resized, state.gray, grayCode)
            Imgproc.GaussianBlur(state.gray, state.blurred, Size(CLOSE_THIN, CLOSE_THIN), 0.0)
            val grayBytes = ByteArray(width * height)
            state.blurred.get(0, 0, grayBytes)
            Imgproc.Canny(state.blurred, state.edges, CANNY_LOW, CANNY_HIGH)
            val edgeBytes = ByteArray(width * height)
            state.edges.get(0, 0, edgeBytes)
            detectBright(grayBytes, edgeBytes, width, height)
                ?: detectContours(state, edgeBytes, width, height)
        } finally {
            state.release()
        }
    }

    /**
     * 纯 Kotlin 决策入口：灰度位图 + Canny 边缘位图 → 归一化四角。
     * 亮区分割拿到纸张外轮廓，边缘覆盖率剔除文字块与空白区域。
     */
    fun detectFromPixels(
        gray: ByteArray,
        edges: ByteArray,
        width: Int,
        height: Int,
    ): FloatArray? = detectBright(gray, edges, width, height)

    private fun detectBright(
        gray: ByteArray,
        edges: ByteArray,
        width: Int,
        height: Int,
    ): FloatArray? {
        val blurred = boxBlur(gray, width, height)
        val threshold = otsu(blurred)
        if (threshold < MIN_THRESHOLD || threshold > MAX_THRESHOLD) return null
        val brightCount = blurred.count { (it.toInt() and BYTE_MASK) >= threshold }
        val ratio = brightCount.toFloat() / blurred.size
        if (ratio < MIN_COMPONENT_RATIO || ratio > MAX_COMPONENT_RATIO) return null
        val contour = largestBrightContour(blurred, width, height, threshold) ?: return null
        return validateQuad(contour, edges, width, height)
    }

    private fun boxBlur(
        source: ByteArray,
        width: Int,
        height: Int,
    ): ByteArray {
        var current = source
        val window = BLUR_RADIUS * 2 + 1
        repeat(BLUR_PASSES) {
            val horizontal = ByteArray(current.size)
            for (y in 0 until height) {
                val row = y * width
                var sum = 0
                for (x in 0..BLUR_RADIUS) {
                    sum += current[row + min(x, width - 1)].toInt() and BYTE_MASK
                }
                for (x in 0 until width) {
                    horizontal[row + x] = (sum / window).toByte()
                    val outgoing = current[row + max(0, x - BLUR_RADIUS)]
                    val incoming = current[row + min(width - 1, x + BLUR_RADIUS + 1)]
                    sum += (incoming.toInt() and BYTE_MASK) - (outgoing.toInt() and BYTE_MASK)
                }
            }
            val vertical = ByteArray(current.size)
            for (x in 0 until width) {
                var sum = 0
                for (y in 0..BLUR_RADIUS) {
                    sum += horizontal[min(y, height - 1) * width + x].toInt() and BYTE_MASK
                }
                for (y in 0 until height) {
                    vertical[y * width + x] = (sum / window).toByte()
                    val outgoing = horizontal[max(0, y - BLUR_RADIUS) * width + x]
                    val incoming = horizontal[min(height - 1, y + BLUR_RADIUS + 1) * width + x]
                    sum += (incoming.toInt() and BYTE_MASK) - (outgoing.toInt() and BYTE_MASK)
                }
            }
            current = vertical
        }
        return current
    }

    @Suppress("LoopWithTooManyJumpStatements")
    private fun otsu(gray: ByteArray): Int {
        val histogram = IntArray(HISTOGRAM_SIZE)
        for (value in gray) histogram[value.toInt() and BYTE_MASK]++
        val total = gray.size
        var sum = 0
        for (t in 0 until HISTOGRAM_SIZE) sum += t * histogram[t]
        var lowerSum = 0
        var lowerCount = 0
        var bestVariance = -1.0
        var threshold = 0
        for (t in 0 until HISTOGRAM_SIZE) {
            lowerCount += histogram[t]
            if (lowerCount == 0) continue
            val upperCount = total - lowerCount
            if (upperCount == 0) break
            lowerSum += t * histogram[t]
            val lowerMean = lowerSum.toDouble() / lowerCount
            val upperMean = (sum - lowerSum).toDouble() / upperCount
            val difference = lowerMean - upperMean
            val variance = lowerCount.toDouble() * upperCount * difference * difference
            if (variance > bestVariance) {
                bestVariance = variance
                threshold = t
            }
        }
        return threshold
    }

    @Suppress("LoopWithTooManyJumpStatements")
    private fun largestBrightContour(
        gray: ByteArray,
        width: Int,
        height: Int,
        threshold: Int,
    ): FloatArray? {
        val total = width * height
        val labels = IntArray(total) { -1 }
        val areas = ArrayList<Int>()
        val stack = IntArray(total)
        for (index in 0 until total) {
            if (labels[index] != -1 || (gray[index].toInt() and BYTE_MASK) < threshold) continue
            val label = areas.size
            areas.add(0)
            areas[label] = floodFill(gray, labels, stack, width, height, threshold, index, label)
        }
        val bestLabel = areas.indices.maxByOrNull { areas[it] } ?: return null
        if (areas[bestLabel] < MIN_COMPONENT_RATIO * total) return null
        val boundary = ArrayList<Pair<Int, Int>>()
        for (index in 0 until total) {
            if (labels[index] != bestLabel || !isBoundary(labels, width, height, index, bestLabel)) {
                continue
            }
            boundary.add(index % width to index / width)
        }
        return reduceToQuad(convexHull(boundary))
    }

    @Suppress("LongParameterList", "LoopWithTooManyJumpStatements")
    private fun floodFill(
        gray: ByteArray,
        labels: IntArray,
        stack: IntArray,
        width: Int,
        height: Int,
        threshold: Int,
        start: Int,
        label: Int,
    ): Int {
        var top = 0
        var area = 0
        stack[top++] = start
        labels[start] = label
        while (top > 0) {
            val current = stack[--top]
            area++
            val x = current % width
            val y = current / width
            for (i in NEIGHBOR_X.indices) {
                val nx = x + NEIGHBOR_X[i]
                val ny = y + NEIGHBOR_Y[i]
                if (!inBounds(nx, ny, width, height)) continue
                val next = ny * width + nx
                if (labels[next] != -1 || (gray[next].toInt() and BYTE_MASK) < threshold) continue
                labels[next] = label
                stack[top++] = next
            }
        }
        return area
    }

    private fun inBounds(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
    ): Boolean = x >= 0 && x < width && y >= 0 && y < height

    private fun isBoundary(
        labels: IntArray,
        width: Int,
        height: Int,
        index: Int,
        label: Int,
    ): Boolean {
        val x = index % width
        val y = index / width
        for (i in NEIGHBOR_X.indices) {
            val nx = x + NEIGHBOR_X[i]
            val ny = y + NEIGHBOR_Y[i]
            if (!inBounds(nx, ny, width, height)) return true
            if (labels[ny * width + nx] != label) return true
        }
        return false
    }

    private fun convexHull(points: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val sorted = points.sortedWith(compareBy({ it.first }, { it.second }))
        if (sorted.size < MAX_HULL_CORNERS) return sorted
        val lower = ArrayList<Pair<Int, Int>>()
        for (point in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), point) <= 0) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(point)
        }
        val upper = ArrayList<Pair<Int, Int>>()
        for (point in sorted.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), point) <= 0) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(point)
        }
        return lower.dropLast(1) + upper.dropLast(1)
    }

    private fun cross(
        o: Pair<Int, Int>,
        a: Pair<Int, Int>,
        b: Pair<Int, Int>,
    ): Long {
        val abscissa = (a.first - o.first).toLong() * (b.second - o.second)
        val ordinate = (a.second - o.second).toLong() * (b.first - o.first)
        return abscissa - ordinate
    }

    private fun reduceToQuad(hull: List<Pair<Int, Int>>): FloatArray? {
        if (hull.size < MAX_HULL_CORNERS) return null
        val corners = hull.toMutableList()
        while (corners.size > MAX_HULL_CORNERS) {
            var smallest = Double.MAX_VALUE
            var removeAt = -1
            for (i in corners.indices) {
                val previous = corners[(i - 1 + corners.size) % corners.size]
                val current = corners[i]
                val next = corners[(i + 1) % corners.size]
                val ax = (current.first - previous.first).toDouble()
                val ay = (current.second - previous.second).toDouble()
                val bx = (next.first - current.first).toDouble()
                val by = (next.second - current.second).toDouble()
                val lengths = hypot(ax, ay) * hypot(bx, by)
                if (lengths == 0.0) continue
                val turn = abs(ax * by - ay * bx) / lengths
                if (turn < smallest) {
                    smallest = turn
                    removeAt = i
                }
            }
            if (removeAt < 0) return null
            corners.removeAt(removeAt)
        }
        val pixels =
            FloatArray(QuadGeometry.QUAD_SIZE) { i ->
                val point = corners[i / QUAD_COORDS]
                if (i % QUAD_COORDS == 0) {
                    point.first.toFloat()
                } else {
                    point.second.toFloat()
                }
            }
        return QuadGeometry.orderQuad(pixels)
    }

    private fun validateQuad(
        quad: FloatArray,
        edges: ByteArray,
        width: Int,
        height: Int,
    ): FloatArray? {
        val normalized = QuadGeometry.normalize(quad, width, height)
        if (!QuadGeometry.isAcceptable(normalized, width, height)) return null
        if (edgeCoverage(quad, edges, width, height) < MIN_EDGE_COVERAGE) return null
        return normalized
    }

    private fun edgeCoverage(
        quad: FloatArray,
        edges: ByteArray,
        width: Int,
        height: Int,
    ): Float {
        var covered = 0
        var total = 0
        for (side in 0 until QuadGeometry.CORNERS) {
            val first = side * QUAD_COORDS
            val second = ((side + 1) % QuadGeometry.CORNERS) * QUAD_COORDS
            for (sample in 0 until EDGE_SAMPLES) {
                val t = (sample + HALF) / EDGE_SAMPLES
                val x = (quad[first] + (quad[second] - quad[first]) * t).roundToInt()
                val y = (quad[first + 1] + (quad[second + 1] - quad[first + 1]) * t).roundToInt()
                total++
                if (hasEdgeNear(edges, width, height, x, y)) covered++
            }
        }
        return covered.toFloat() / total
    }

    private fun hasEdgeNear(
        edges: ByteArray,
        width: Int,
        height: Int,
        x: Int,
        y: Int,
    ): Boolean {
        for (dy in -EDGE_RADIUS..EDGE_RADIUS) {
            for (dx in -EDGE_RADIUS..EDGE_RADIUS) {
                val nx = x + dx
                val ny = y + dy
                if (!inBounds(nx, ny, width, height)) continue
                if (edges[ny * width + nx] != 0.toByte()) return true
            }
        }
        return false
    }

    private fun detectContours(
        state: NativeState,
        edgeBytes: ByteArray,
        width: Int,
        height: Int,
    ): FloatArray? {
        state.clahe.apply(state.blurred, state.enhanced)
        Imgproc.Canny(state.enhanced, state.edges, CANNY_LOW, CANNY_HIGH)
        Imgproc.morphologyEx(state.edges, state.closedH, Imgproc.MORPH_CLOSE, state.horizontalKernel)
        Imgproc.morphologyEx(state.edges, state.closedV, Imgproc.MORPH_CLOSE, state.verticalKernel)
        Core.bitwise_or(state.closedH, state.closedV, state.closed)
        Imgproc.findContours(
            state.closed,
            state.contours,
            state.hierarchy,
            Imgproc.RETR_LIST,
            Imgproc.CHAIN_APPROX_SIMPLE,
        )
        val minimum = MIN_AREA_RATIO * width * height
        val candidates =
            state.contours
                .map { it to Imgproc.contourArea(it) }
                .filter { it.second >= minimum }
                .sortedByDescending { it.second }
                .take(TOP_CONTOURS)
        for ((contour, _) in candidates) {
            val quad = approxQuad(contour) ?: continue
            validateQuad(quad, edgeBytes, width, height)?.let { return it }
        }
        return null
    }

    @Suppress("SpreadOperator")
    private fun approxQuad(contour: MatOfPoint): FloatArray? {
        val source = MatOfPoint2f(*contour.toArray())
        val approx = MatOfPoint2f()
        return try {
            val epsilon = EPSILON_RATIO * Imgproc.arcLength(source, true)
            Imgproc.approxPolyDP(source, approx, epsilon, true)
            val points = approx.toArray()
            val convex = if (points.size == QuadGeometry.CORNERS) MatOfPoint(*points) else null
            val result =
                if (convex != null && Imgproc.isContourConvex(convex)) {
                    val pixels =
                        FloatArray(QuadGeometry.QUAD_SIZE) { i ->
                            val point = points[i / QUAD_COORDS]
                            if (i % QUAD_COORDS == 0) point.x.toFloat() else point.y.toFloat()
                        }
                    QuadGeometry.orderQuad(pixels)
                } else {
                    null
                }
            convex?.release()
            result
        } finally {
            source.release()
            approx.release()
        }
    }
}
