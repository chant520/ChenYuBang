package com.chenyubang.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 像素下划线纯函数回归：合成线条验证长扁约束、文字框排除、选项区截断与小间隙合并。 */
class OcrUnderlineDetectorTest {
    @Test
    fun `检测长扁线段并排除文字框与选项区下方`() {
        val image = OcrUnderlineDetector.Image(white(700, 260), 700, 260)
        fill(image, 100, 40, 260, 42)
        fill(image, 420, 40, 580, 42)
        fill(image, 0, 40, 80, 41)
        fill(image, 100, 200, 260, 202)
        val textBoxes =
            listOf(
                OcrDetPostProcess.Box(0f, 30f, 100f, 55f, 0.9f),
                OcrDetPostProcess.Box(350f, 30f, 420f, 55f, 0.9f),
            )

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 20f,
                bottomLimit = 120f,
                textBoxes = textBoxes,
            )

        assertEquals(2, result.size)
        assertEquals(OcrDetPostProcess.Box(100f, 40f, 260f, 42f, 0.75f), result[0])
        assertEquals(OcrDetPostProcess.Box(420f, 40f, 580f, 42f, 0.75f), result[1])
    }

    @Test
    fun `短线段与过粗线段不算填空`() {
        val image = OcrUnderlineDetector.Image(white(600, 120), 600, 120)
        fill(image, 100, 40, 129, 41)
        fill(image, 200, 40, 360, 60)
        fill(image, 400, 40, 460, 41)

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 20f,
                bottomLimit = 120f,
                textBoxes = emptyList(),
            )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `提示语强调线短于真填空宽度阈值`() {
        val image = OcrUnderlineDetector.Image(white(3072, 760), 3072, 760)
        fill(image, 866, 678, 1019, 683)
        fill(image, 1097, 426, 1331, 433)

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 60f,
                bottomLimit = 760f,
                textBoxes = emptyList(),
            )

        assertEquals(listOf(OcrDetPostProcess.Box(1097f, 426f, 1331f, 433f, 0.75f)), result)
    }

    @Test
    fun `文字框下方近距离线条不判填空`() {
        val image = OcrUnderlineDetector.Image(white(600, 120), 600, 120)
        fill(image, 100, 60, 260, 61)

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 20f,
                bottomLimit = 120f,
                textBoxes = listOf(OcrDetPostProcess.Box(100f, 30f, 260f, 55f, 0.9f)),
            )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `小间隙断线合并为一条填空线`() {
        val image = OcrUnderlineDetector.Image(white(600, 120), 600, 120)
        fill(image, 100, 40, 180, 41)
        fill(image, 181, 40, 260, 41)

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 20f,
                bottomLimit = 120f,
                textBoxes = emptyList(),
            )

        assertEquals(listOf(OcrDetPostProcess.Box(100f, 40f, 260f, 41f, 0.75f)), result)
    }

    private companion object {
        const val DARK = 0xFF202020.toInt()
        const val LIGHT = 0xFFFFFFFF.toInt()

        fun white(
            width: Int,
            height: Int,
        ): IntArray = IntArray(width * height) { LIGHT }

        fun fill(
            image: OcrUnderlineDetector.Image,
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
        ) {
            for (y in top until bottom) {
                for (x in left until right) image.pixels[y * image.width + x] = DARK
            }
        }
    }
}
