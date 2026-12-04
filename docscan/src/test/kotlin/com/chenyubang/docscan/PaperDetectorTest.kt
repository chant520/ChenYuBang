package com.chenyubang.docscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

/** 合成位图覆盖：整页纸张浅倾斜检出、题目近景/空白回退、旧回退几何仍有效。 */
class PaperDetectorTest {
    @Test
    fun tiltedFullPagePaperIsDetected() {
        val width = 400
        val height = 300
        val expected = floatArrayOf(36f, 28f, 366f, 44f, 352f, 276f, 26f, 258f)
        val gray = ByteArray(width * height) { DARK_PIXEL }
        val edges = ByteArray(width * height)
        fillQuad(gray, width, height, expected, PAPER_PIXEL)
        drawTextLines(gray, width, height, expected)
        drawQuadOutline(edges, width, height, expected)

        val detected = PaperDetector.detectFromPixels(gray, edges, width, height)

        assertNotNull(detected)
        val quad = detected!!
        assertEquals(expected[0] / width, quad[0], CORNER_TOLERANCE)
        assertEquals(expected[1] / height, quad[1], CORNER_TOLERANCE)
        assertEquals(expected[4] / width, quad[4], CORNER_TOLERANCE)
        assertEquals(expected[5] / height, quad[5], CORNER_TOLERANCE)
        assertTrue(QuadGeometry.isAcceptable(quad, width, height))
    }

    @Test
    fun closeUpTextRegionDoesNotFalseDetect() {
        val width = 400
        val height = 300
        val gray = ByteArray(width * height) { PAPER_PIXEL }
        val edges = ByteArray(width * height)
        for (y in 40 until height step TEXT_STEP) {
            drawLine(edges, width, height, 60, y, 180, y)
            drawLine(edges, width, height, 220, y, 340, y)
        }

        assertNull(PaperDetector.detectFromPixels(gray, edges, width, height))
    }

    @Test
    fun thinPaperStripFallsBackByAspectRatio() {
        val width = 400
        val height = 300
        val strip = floatArrayOf(20f, 120f, 380f, 130f, 380f, 175f, 20f, 165f)
        val gray = ByteArray(width * height) { DARK_PIXEL }
        val edges = ByteArray(width * height)
        fillQuad(gray, width, height, strip, PAPER_PIXEL)
        drawQuadOutline(edges, width, height, strip)

        assertNull(PaperDetector.detectFromPixels(gray, edges, width, height))
    }

    @Test
    fun blankImageReturnsNull() {
        val width = 400
        val height = 300
        val gray = ByteArray(width * height) { DARK_PIXEL }
        val edges = ByteArray(width * height)

        assertNull(PaperDetector.detectFromPixels(gray, edges, width, height))
    }

    @Test
    fun legacyFallbackGeometryRulesStillHold() {
        val page = floatArrayOf(0.1f, 0.1f, 0.9f, 0.12f, 0.88f, 0.9f, 0.12f, 0.88f)
        val small = floatArrayOf(0.45f, 0.45f, 0.55f, 0.45f, 0.55f, 0.55f, 0.45f, 0.55f)
        val concave = floatArrayOf(0.1f, 0.1f, 0.5f, 0.5f, 0.9f, 0.1f, 0.1f, 0.9f)

        assertTrue(QuadGeometry.isAcceptable(page, 1000, 600))
        assertFalse(QuadGeometry.isAcceptable(small, 1000, 600))
        assertFalse(QuadGeometry.isQuad(concave))
        val (clampedWidth, clampedHeight) = QuadGeometry.outputSize(page, 8000, 4800, 4096)
        assertEquals(4096, clampedWidth)
        assertEquals(2460, clampedHeight)
    }

    private fun fillQuad(
        gray: ByteArray,
        width: Int,
        height: Int,
        quad: FloatArray,
        value: Byte,
    ) {
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (insideQuad(quad, x + HALF_PIXEL, y + HALF_PIXEL)) {
                    gray[y * width + x] = value
                }
            }
        }
    }

    private fun drawTextLines(
        gray: ByteArray,
        width: Int,
        height: Int,
        quad: FloatArray,
    ) {
        for (y in 60 until height - 40 step TEXT_STEP) {
            for (x in 60 until width - 60) {
                if ((x % TEXT_PERIOD) < TEXT_INK && insideQuad(quad, x.toFloat(), y.toFloat())) {
                    gray[y * width + x] = TEXT_PIXEL
                }
            }
        }
    }

    private fun drawQuadOutline(
        edges: ByteArray,
        width: Int,
        height: Int,
        quad: FloatArray,
    ) {
        for (side in 0 until QuadGeometry.CORNERS) {
            val first = side * QuadGeometry.CORNER_COORDS
            val second = ((side + 1) % QuadGeometry.CORNERS) * QuadGeometry.CORNER_COORDS
            drawLine(
                edges,
                width,
                height,
                quad[first].roundToInt(),
                quad[first + 1].roundToInt(),
                quad[second].roundToInt(),
                quad[second + 1].roundToInt(),
            )
        }
    }

    @Suppress("LongParameterList")
    private fun drawLine(
        edges: ByteArray,
        width: Int,
        height: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
    ) {
        var x = x0
        var y = y0
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val stepX = if (x0 < x1) 1 else -1
        val stepY = if (y0 < y1) 1 else -1
        var error = dx + dy
        while (true) {
            if (x in 0 until width && y in 0 until height) edges[y * width + x] = EDGE_PIXEL
            if (x == x1 && y == y1) return
            val doubled = 2 * error
            if (doubled >= dy) {
                error += dy
                x += stepX
            }
            if (doubled <= dx) {
                error += dx
                y += stepY
            }
        }
    }

    private fun insideQuad(
        quad: FloatArray,
        px: Float,
        py: Float,
    ): Boolean {
        var inside = false
        var previous = QuadGeometry.CORNERS - 1
        for (current in 0 until QuadGeometry.CORNERS) {
            val ax = quad[current * QuadGeometry.CORNER_COORDS]
            val ay = quad[current * QuadGeometry.CORNER_COORDS + 1]
            val bx = quad[previous * QuadGeometry.CORNER_COORDS]
            val by = quad[previous * QuadGeometry.CORNER_COORDS + 1]
            if ((ay > py) != (by > py) && px < (bx - ax) * (py - ay) / (by - ay) + ax) {
                inside = !inside
            }
            previous = current
        }
        return inside
    }

    private companion object {
        const val DARK_PIXEL: Byte = 40
        val PAPER_PIXEL: Byte = 235.toByte()
        const val TEXT_PIXEL: Byte = 70
        val EDGE_PIXEL: Byte = 255.toByte()
        const val HALF_PIXEL = 0.5f
        const val CORNER_TOLERANCE = 0.06f
        const val TEXT_STEP = 14
        const val TEXT_PERIOD = 9
        const val TEXT_INK = 3
    }
}
