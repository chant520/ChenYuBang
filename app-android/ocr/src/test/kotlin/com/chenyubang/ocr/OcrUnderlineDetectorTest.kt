package com.chenyubang.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `无同行文字夹住的强调线不算填空`() {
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

        assertTrue(result.isEmpty())
    }

    @Test
    fun `真机字高107下三段间距真横线可检出且右缘装饰线排除`() {
        val image = OcrUnderlineDetector.Image(white(3458, 760), 3458, 760)
        fill(image, 2392, 180, 2570, 184)
        fill(image, 1034, 300, 1288, 304)
        fill(image, 2527, 305, 2770, 309)
        fill(image, 3050, 436, 3458, 439)
        val textBoxes =
            listOf(
                OcrDetPostProcess.Box(389.29416f, 22.147434f, 2391.5144f, 189.3109f, 0.9f),
                OcrDetPostProcess.Box(2570.257f, 53.037277f, 3142.6472f, 194.87938f, 0.9f),
                OcrDetPostProcess.Box(230.28436f, 207.56049f, 1034.0469f, 317.4395f, 0.9f),
                OcrDetPostProcess.Box(2770.3193f, 222.71693f, 3180.3225f, 320.51224f, 0.9f),
                OcrDetPostProcess.Box(1287.6958f, 224.16913f, 2526.9106f, 326.35168f, 0.9f),
                OcrDetPostProcess.Box(219.06174f, 374.84738f, 2507.7153f, 496.50674f, 0.9f),
            )

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 107.39343f,
                bottomLimit = 680f,
                textBoxes = textBoxes,
            )

        assertEquals(
            listOf(
                OcrDetPostProcess.Box(2392f, 180f, 2570f, 184f, 0.75f),
                OcrDetPostProcess.Box(1034f, 300f, 1288f, 304f, 0.75f),
                OcrDetPostProcess.Box(2527f, 305f, 2770f, 309f, 0.75f),
            ),
            result,
        )
    }

    @Test
    fun `真机第一行横线低于文字框仍检出且不吞下一行文字`() {
        val image = OcrUnderlineDetector.Image(white(3458, 760), 3458, 760)
        fill(image, 2392, 211, 2570, 215)
        val textBoxes =
            listOf(
                OcrDetPostProcess.Box(389.29416f, 22.147434f, 2391.5144f, 189.3109f, 0.9f),
                OcrDetPostProcess.Box(2570.257f, 53.037277f, 3142.6472f, 194.87938f, 0.9f),
                OcrDetPostProcess.Box(1287.6958f, 224.16913f, 2526.9106f, 326.35168f, 0.9f),
            )

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 107.39343f,
                bottomLimit = 680f,
                textBoxes = textBoxes,
            )

        assertEquals(listOf(OcrDetPostProcess.Box(2392f, 211f, 2570f, 215f, 0.75f)), result)
    }

    @Test
    fun `页面右缘装饰线无同行邻接文字被排除`() {
        val image = OcrUnderlineDetector.Image(white(3458, 760), 3458, 760)
        fill(image, 3050, 436, 3458, 439)
        val textBoxes =
            listOf(
                OcrDetPostProcess.Box(219f, 374f, 2507f, 496f, 0.9f),
                OcrDetPostProcess.Box(405f, 545f, 1834f, 657f, 0.9f),
            )

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 107f,
                bottomLimit = 680f,
                textBoxes = textBoxes,
            )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `同行文字夹住的贴右缘横线仍保留`() {
        val image = OcrUnderlineDetector.Image(white(3458, 760), 3458, 760)
        fill(image, 3200, 440, 3458, 444)

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 107f,
                bottomLimit = 680f,
                textBoxes = listOf(OcrDetPostProcess.Box(3000f, 410f, 3200f, 500f, 0.9f)),
            )

        assertEquals(listOf(OcrDetPostProcess.Box(3200f, 440f, 3458f, 444f, 0.75f)), result)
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
                textBoxes = listOf(OcrDetPostProcess.Box(60f, 30f, 100f, 55f, 0.9f)),
            )

        assertEquals(listOf(OcrDetPostProcess.Box(100f, 40f, 260f, 41f, 0.75f)), result)
    }

    @Test
    fun `选项区解码失败框不会插回题干`() {
        val pieces = li1Pieces()
        val dropped =
            listOf(
                box(876.3592f, 730.23236f, 971.50964f, 797.37177f),
                box(875.4503f, 758.4791f, 889.57056f, 776.4167f),
                box(694.0014f, 1325.868f, 876.50696f, 1400f),
            )

        assertFalse(OcrBlankPlacement.build(pieces, dropped).contains("____"))
    }

    @Test
    fun `文字状丢弃框不会在补足后误插填空`() {
        val droppedNearBuzu = listOf(box(3150f, 230f, 3250f, 310f))

        assertFalse(OcrBlankPlacement.build(li1Pieces(), droppedNearBuzu).contains("____"))
    }

    @Test
    fun `长扁填空框仍按顺序插入题干`() {
        val stem = OcrBlankPlacement.build(li1Pieces(), listOf(box(2392f, 211f, 2570f, 215f)))

        assertTrue(stem, stem.contains("重在____防患于未然"))
        assertFalse(stem.contains("补足____应急"))
    }

    @Test
    fun `同行大间隙兜底补齐漏检两处且不误插补足后`() {
        val stem = OcrBlankPlacement.build(li1Pieces(), listOf(box(1034f, 300f, 1288f, 304f)))

        assertTrue(stem, stem.contains("重在____防患于未然"))
        assertTrue(stem, stem.contains("防范____小概率"))
        assertTrue(stem, stem.contains("从考验中____经验"))
        assertFalse(stem.contains("补足____"))
    }

    @Test
    fun `最新裁剪真机坐标下三处下划线归位且补足后无误插`() {
        val pieces =
            listOf(
                OcrBlankPlacement.Piece(
                    box(401.03955f, 32.16598f, 2414.348f, 190.22984f),
                    "例1(2021 江苏）用大概率思维应对小概率事件，重在",
                    row = 0,
                ),
                OcrBlankPlacement.Piece(box(2593.038f, 56.715645f, 3164.3933f, 198.49269f), "防患于未然。", row = 0),
                OcrBlankPlacement.Piece(box(238.57854f, 214.84326f, 1049.6965f, 324.74008f), "在思想深处绷紧防范", row = 1),
                OcrBlankPlacement.Piece(
                    box(1297.2635f, 231.45161f, 2553.0864f, 333.65256f),
                    "小概率事件风险这根弦，从考验中",
                    row = 1,
                ),
                OcrBlankPlacement.Piece(box(2787.9885f, 223.95834f, 3211.8992f, 330.2083f), "经验，补足", row = 1),
                OcrBlankPlacement.Piece(
                    box(230.93156f, 382.13904f, 2530.1746f, 503.7984f),
                    "应急管理体系和能力的短板和漏洞，使之更加完善更具威力。",
                    row = 2,
                ),
                OcrBlankPlacement.Piece(
                    box(421.39694f, 559.4466f, 1854.797f, 661.90753f),
                    "依次填入画横线部分最恰当的一项是：",
                    row = 3,
                ),
            )

        val stem = OcrBlankPlacement.build(pieces, listOf(box(1040f, 318f, 1304f, 324f)))

        assertTrue(stem, stem.contains("重在____防患于未然"))
        assertTrue(stem, stem.contains("防范____小概率"))
        assertTrue(stem, stem.contains("从考验中____经验"))
        assertFalse(stem.contains("补足____"))
    }

    @Test
    fun `pad范围重叠时横线按水平贴合选到正确行`() {
        val pieces =
            listOf(
                OcrBlankPlacement.Piece(box(0f, 0f, 300f, 100f), "第一行上半", row = 0),
                OcrBlankPlacement.Piece(box(400f, 0f, 700f, 100f), "第一行下半", row = 0),
                OcrBlankPlacement.Piece(box(0f, 100f, 280f, 200f), "第二行", row = 1),
            )

        val stem = OcrBlankPlacement.build(pieces, listOf(box(305f, 118f, 395f, 122f)))

        assertEquals("第一行上半____第一行下半第二行", stem)
    }

    @Test
    fun `右缘横线与邻行文字有间隙仍排除`() {
        val image = OcrUnderlineDetector.Image(white(3458, 760), 3458, 760)
        fill(image, 3313, 266, 3474, 267)
        val textBoxes = listOf(OcrDetPostProcess.Box(2788f, 224f, 3212f, 330f, 0.9f))

        val result =
            OcrUnderlineDetector.detect(
                image = image,
                medianLineHeight = 107f,
                bottomLimit = 680f,
                textBoxes = textBoxes,
            )

        assertTrue(result.isEmpty())
    }

    private companion object {
        const val DARK = 0xFF202020.toInt()
        const val LIGHT = 0xFFFFFFFF.toInt()

        fun white(
            width: Int,
            height: Int,
        ): IntArray = IntArray(width * height) { LIGHT }

        fun li1Pieces(): List<OcrBlankPlacement.Piece> =
            listOf(
                OcrBlankPlacement.Piece(
                    box(389.29416f, 22.147434f, 2391.5144f, 189.3109f),
                    "例1(2021 江苏）用大概率思维应对小概率事件，重在",
                    row = 0,
                ),
                OcrBlankPlacement.Piece(box(2570.257f, 53.037277f, 3142.6472f, 194.87938f), "防患于未然。", row = 0),
                OcrBlankPlacement.Piece(box(230.28436f, 207.56049f, 1034.0469f, 317.4395f), "在思想深处绷紧防范", row = 1),
                OcrBlankPlacement.Piece(
                    box(1287.6958f, 224.16913f, 2526.9106f, 326.35168f),
                    "小概率事件风险这根弦，从考验中",
                    row = 1,
                ),
                OcrBlankPlacement.Piece(box(2770.3193f, 222.71693f, 3180.3225f, 320.51224f), "经验，补足", row = 1),
                OcrBlankPlacement.Piece(
                    box(219.06174f, 374.84738f, 2507.7153f, 496.50674f),
                    "应急管理体系和能力的短板和漏洞，使之更加完善更具威力。",
                    row = 2,
                ),
                OcrBlankPlacement.Piece(
                    box(405.93817f, 545.7644f, 1834.5577f, 657.36053f),
                    "依次填入画横线部分最恰当的一项是：",
                    row = 3,
                ),
            )

        fun box(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
        ): OcrDetPostProcess.Box = OcrDetPostProcess.Box(left, top, right, bottom, 0.9f)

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
