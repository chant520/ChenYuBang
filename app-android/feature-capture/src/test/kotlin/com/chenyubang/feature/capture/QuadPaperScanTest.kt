package com.chenyubang.feature.capture

import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import com.chenyubang.docscan.QuadGeometry
import com.chenyubang.docscan.ScanFilter
import com.chenyubang.docscan.ScanFilterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuadPaperScanTest {
    @Test
    fun detectionFallbackRejectsSmallAndConcaveQuads() {
        val page = floatArrayOf(0.1f, 0.1f, 0.9f, 0.12f, 0.88f, 0.9f, 0.12f, 0.88f)
        assertTrue(QuadGeometry.isAcceptable(page, 1000, 600))

        val small = floatArrayOf(0.45f, 0.45f, 0.55f, 0.45f, 0.55f, 0.55f, 0.45f, 0.55f)
        assertFalse("小面积纸张应回退旧 suggest", QuadGeometry.isAcceptable(small, 1000, 600))

        val concave = floatArrayOf(0.1f, 0.1f, 0.5f, 0.5f, 0.9f, 0.1f, 0.1f, 0.9f)
        assertFalse("凹四边形应回退旧 suggest", QuadGeometry.isQuad(concave))
    }

    @Test
    fun contentCropQuadWinsAndIsOrdered() {
        val content = RectF(0.2f, 0.1f, 0.8f, 0.9f)
        val paper = floatArrayOf(0.05f, 0.05f, 0.95f, 0.1f, 0.9f, 0.95f, 0.1f, 0.9f)

        val result = checkNotNull(initialCropQuad(content, paper))

        assertTrue(QuadGeometry.isQuad(result))
        assertEquals(0.2f, result[0], 0f)
        assertEquals(0.1f, result[1], 0f)
        assertEquals(0.8f, result[2], 0f)
        assertEquals(0.1f, result[3], 0f)
        assertEquals(0.8f, result[4], 0f)
        assertEquals(0.9f, result[5], 0f)
        assertEquals(0.2f, result[6], 0f)
        assertEquals(0.9f, result[7], 0f)
    }

    @Test
    fun invalidContentCropFallsBackToPaperQuad() {
        val invalid = RectF(0.4f, 0.4f, 0.4f, 0.6f)
        val paper = floatArrayOf(0.05f, 0.05f, 0.95f, 0.1f, 0.9f, 0.95f, 0.1f, 0.9f)

        assertEquals(paper.asList(), checkNotNull(initialCropQuad(invalid, paper)).asList())
    }

    @Test
    fun invalidContentAndPaperQuadHaveNoInitialQuad() {
        val invalid = RectF(-0.1f, 0f, 0.9f, 0.9f)
        val concave = floatArrayOf(0.1f, 0.1f, 0.5f, 0.5f, 0.9f, 0.1f, 0.1f, 0.9f)

        assertNull(initialCropQuad(invalid, concave))
    }

    @Test
    fun perspectiveSizeUsesEdgeMeansAndSingleClamp() {
        val full = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        val (width, height) = QuadGeometry.outputSize(full, 4000, 1600, 4096)
        assertEquals(4000, width)
        assertEquals(1600, height)

        val (clampedWidth, clampedHeight) = QuadGeometry.outputSize(full, 8000, 3200, 4096)
        assertEquals(4096, clampedWidth)
        assertEquals(1638, clampedHeight)
    }

    @Test
    fun filterChannelsAndOtsuBinarization() {
        val first = ALPHA or (200 shl RED_SHIFT) or (100 shl GREEN_SHIFT) or 50
        val second = ALPHA or (10 shl RED_SHIFT) or (20 shl GREEN_SHIFT) or 30
        val gray = ScanFilter.grayscale(intArrayOf(first, second))

        val firstLuminance = (gray[0] shr RED_SHIFT) and BYTE_MASK
        assertEquals(firstLuminance, (gray[0] shr GREEN_SHIFT) and BYTE_MASK)
        assertEquals(firstLuminance, gray[0] and BYTE_MASK)
        assertEquals(124, firstLuminance)

        val bw = ScanFilter.apply(intArrayOf(first, second), ScanFilterMode.BLACK_WHITE)
        assertEquals(MAX_CHANNEL, bw[0] and BYTE_MASK)
        assertEquals(0, bw[1] and BYTE_MASK)
        assertEquals(gray[0] and ALPHA, bw[0] and ALPHA)
    }

    @Test
    fun cropFrameQuadRoundTripsThroughSerialization() {
        val quad = listOf(0.1f, 0.1f, 0.9f, 0.15f, 0.85f, 0.9f, 0.15f, 0.88f)
        val frame = CropFrame(0.1f, 0.1f, 0.9f, 0.9f, 0, 0f, 360, 720, quad)
        val bytes =
            ByteArrayOutputStream().use { buffer ->
                ObjectOutputStream(buffer).use { it.writeObject(frame) }
                buffer.toByteArray()
            }
        val restored = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() as CropFrame }

        assertTrue(restored.isQuad())
        assertEquals(quad, restored.quad)
        assertFalse(CropFrame(0f, 0f, 1f, 1f, 0, 0f, 360, 720).isQuad())
    }

    @Test
    fun quadDisplayMappingIsInvertible() {
        val view = CropViewport(400, 800, 300f, 500f, 0, 0f)
        val source = Offset(200f, 400f)
        val display = QuadDisplayGeometry.sourceToDisplay(source.x, source.y, view)
        val restored = QuadDisplayGeometry.displayToSource(display, view)

        assertEquals(source.x, restored.x, 0.01f)
        assertEquals(source.y, restored.y, 0.01f)
    }

    private companion object {
        const val ALPHA = -16777216
        const val BYTE_MASK = 0xFF
        const val RED_SHIFT = 16
        const val GREEN_SHIFT = 8
        const val MAX_CHANNEL = 255
    }
}
