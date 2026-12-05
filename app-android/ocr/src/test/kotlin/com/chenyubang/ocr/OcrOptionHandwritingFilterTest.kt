package com.chenyubang.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

/** 选项区手写过滤：色差/连通域信号足才截断；黑笔、低信号、题干一律保留。 */
class OcrOptionHandwritingFilterTest {
    private val width = 400
    private val height = 120
    private val lineHeight = 100f
    private val box = OcrDetPostProcess.Box(20f, 10f, 380f, 110f, 0.99f)

    @Test
    fun `印刷B减R高且无尾部低色差时保留`() {
        val pixels = optionPixels(characters = 4, handCharacters = 0, printedColor = 12, handColor = 12)
        val options = mapOf("A" to "居安思危")

        val result = filterOptions(options, mapOf("A" to box), pixels)

        assertEquals("居安思危", result["A"])
    }

    @Test
    fun `尾部低B减R且与印刷有空白间隔时过滤`() {
        val pixels = optionPixels(characters = 4, handCharacters = 4, printedColor = 12, handColor = 2)
        val options = mapOf("A" to "居安思危　消解获得")

        val result = filterOptions(options, mapOf("A" to box), pixels)

        assertEquals("居安思危", result["A"])
    }

    @Test
    fun `无全角空格的多字尾部也按连通域数过滤`() {
        val pixels = optionPixels(characters = 4, handCharacters = 5, printedColor = 12, handColor = 1)
        val options = mapOf("B" to "举十反三摊消除总结")

        val result = filterOptions(options, mapOf("B" to box), pixels)

        assertEquals("举十反三", result["B"])
    }

    @Test
    fun `黑笔色差与印刷接近时保留`() {
        val pixels = optionPixels(characters = 4, handCharacters = 4, printedColor = 10, handColor = 10)
        val options = mapOf("A" to "居安思危　消解获得")

        val result = filterOptions(options, mapOf("A" to box), pixels)

        assertEquals("居安思危　消解获得", result["A"])
    }

    @Test
    fun `尾部与印刷粘连无空白间隔时保留`() {
        val pixels = optionPixels(characters = 4, handCharacters = 4, printedColor = 12, handColor = 2, gap = 6)
        val options = mapOf("A" to "居安思危　消解获得")

        val result = filterOptions(options, mapOf("A" to box), pixels)

        assertEquals("居安思危　消解获得", result["A"])
    }

    @Test
    fun `题干字段与其他键不进入过滤`() {
        val pixels = optionPixels(characters = 4, handCharacters = 4, printedColor = 12, handColor = 2)
        val stemText = "请在横线上填写答案　消解获得"
        val options = mapOf("stem" to stemText, "E" to "未雨绸缪　化解汲取")

        val result = filterOptions(options, mapOf("stem" to box, "E" to box), pixels)

        assertEquals(stemText, result["stem"])
        assertEquals("未雨绸缪　化解汲取", result["E"])
    }

    @Test
    fun `像素为空或尺寸无效时保留原输出`() {
        val options = mapOf("A" to "居安思危　消解获得")

        val result = filterOptions(options, mapOf("A" to box), IntArray(0))

        assertEquals(options, result)
    }

    @Test
    fun `八字三同一超时截掉B的两字尾部`() {
        val options =
            linkedMapOf(
                "A" to "心中有数形形色色",
                "B" to "心心相印跃然纸上生动",
                "C" to "心领神会林林总总",
                "D" to "融会贯通多姿多彩",
            )
        val pixels = IntArray(width * height) { argb(255, 255, 255, 255) }

        val result = filterOptions(options, emptyMap(), pixels)

        assertEquals("心中有数形形色色", result["A"])
        assertEquals("心心相印跃然纸上", result["B"])
        assertEquals("心领神会林林总总", result["C"])
        assertEquals("融会贯通多姿多彩", result["D"])
    }

    @Test
    fun `四选项字数一致时不改动`() {
        val options =
            linkedMapOf(
                "A" to "心中有数形形色色",
                "B" to "心心相印跃然纸上",
                "C" to "心领神会林林总总",
                "D" to "融会贯通多姿多彩",
            )
        val pixels = IntArray(width * height) { argb(255, 255, 255, 255) }

        val result = filterOptions(options, emptyMap(), pixels)

        assertEquals(options, result)
    }

    @Test
    fun `黑笔色差不足但字数超长时截断`() {
        val pixels = optionPixels(characters = 4, handCharacters = 2, printedColor = 10, handColor = 10)
        val options =
            linkedMapOf(
                "A" to "心中有数形形色色",
                "B" to "心心相印跃然纸上生动",
                "C" to "心领神会林林总总",
                "D" to "融会贯通多姿多彩",
            )

        val result = filterOptions(options, mapOf("B" to box), pixels)

        assertEquals("心心相印跃然纸上", result["B"])
        assertEquals("心中有数形形色色", result["A"])
    }

    @Test
    fun `选项少于三个时不启用字数通道`() {
        val options = linkedMapOf("A" to "居安思危", "B" to "居安思危消解获得")
        val pixels = IntArray(width * height) { argb(255, 255, 255, 255) }

        val result = filterOptions(options, emptyMap(), pixels)

        assertEquals(options, result)
    }

    @Test
    fun `题干与其他键不参与字数统计`() {
        val options =
            linkedMapOf(
                "A" to "心中有数形形色色",
                "B" to "心心相印跃然纸上生动",
                "C" to "心领神会林林总总",
                "D" to "融会贯通多姿多彩",
                "stem" to "请在横线处填写恰当词",
                "E" to "未雨绸缪化解汲取防患",
                "F" to "防患未然未雨绸缪多多",
            )
        val pixels = IntArray(width * height) { argb(255, 255, 255, 255) }

        val result = filterOptions(options, emptyMap(), pixels)

        assertEquals("心心相印跃然纸上", result["B"])
        assertEquals("请在横线处填写恰当词", result["stem"])
        assertEquals("未雨绸缪化解汲取防患", result["E"])
        assertEquals("防患未然未雨绸缪多多", result["F"])
    }

    @Test
    fun `中位数为中间两值均值时按中位数截断`() {
        val options =
            linkedMapOf(
                "A" to "心中有数形形色色",
                "B" to "心心相印跃然纸上",
                "C" to "心领神会林林总总锦上添花",
                "D" to "融会贯通多姿多彩如虎添翼",
            )
        val pixels = IntArray(width * height) { argb(255, 255, 255, 255) }

        val result = filterOptions(options, emptyMap(), pixels)

        assertEquals("心领神会林林总总锦上", result["C"])
        assertEquals("融会贯通多姿多彩如虎", result["D"])
    }

    @Test
    fun `中位数二字时六字长项不截断`() {
        val options =
            linkedMapOf(
                "A" to "感知巧立名目",
                "B" to "识别",
                "C" to "重视",
                "D" to "懂得",
            )
        val pixels = IntArray(width * height) { argb(255, 255, 255, 255) }

        val result = filterOptions(options, emptyMap(), pixels)

        assertEquals(options, result)
    }

    @Test
    fun `中位数二字时三字长项截到二字`() {
        val options =
            linkedMapOf(
                "A" to "感知",
                "B" to "识别",
                "C" to "重视",
                "D" to "认识到",
            )
        val pixels = IntArray(width * height) { argb(255, 255, 255, 255) }

        val result = filterOptions(options, emptyMap(), pixels)

        assertEquals("认识", result["D"])
        assertEquals("感知", result["A"])
    }

    @Test
    fun `黑笔色差与字数双通道取较大截断数`() {
        val wideBox = OcrDetPostProcess.Box(20f, 10f, width.toFloat(), 110f, 0.99f)
        val pixels = optionPixels(characters = 6, handCharacters = 4, printedColor = 12, handColor = 2)
        val options =
            linkedMapOf(
                "A" to "心中有数形形色色",
                "B" to "心心相印跃然纸上生动",
                "C" to "心领神会林林总总",
                "D" to "融会贯通多姿多彩",
            )

        val result = filterOptions(options, mapOf("B" to wideBox), pixels)

        assertEquals("心心相印跃然", result["B"])
        assertEquals("心中有数形形色色", result["A"])
    }

    @Test
    fun `众数不足两字时不启用字数通道`() {
        val options = linkedMapOf("A" to "中", "B" to "中国", "C" to "人", "D" to "民")
        val pixels = IntArray(width * height) { argb(255, 255, 255, 255) }

        val result = filterOptions(options, emptyMap(), pixels)

        assertEquals(options, result)
    }

    private fun filterOptions(
        options: Map<String, String>,
        boxes: Map<String, OcrDetPostProcess.Box>,
        pixels: IntArray,
    ): Map<String, String> =
        OcrOptionHandwritingFilter.filter(
            options,
            boxes,
            OcrOptionHandwritingFilter.Image(pixels, width, height, lineHeight),
        )

    /** 生成 ARGB 像素：每个字宽 26px、字距 6px、块间距 20px，字块高度 60px。 */
    private fun optionPixels(
        characters: Int,
        handCharacters: Int,
        printedColor: Int,
        handColor: Int,
        gap: Int = 20,
    ): IntArray {
        val pixels = IntArray(width * height) { argb(255, 255, 255, 255) }
        var x = 30
        val colors = List(characters) { printedColor } + List(handCharacters) { handColor }
        colors.forEachIndexed { index, color ->
            if (index == characters) x += gap
            for (dx in 0 until 26) {
                for (dy in 20 until 80) {
                    pixels[(20 + dy) * width + x + dx] = argb(100, 100, 100 + color, 255)
                }
            }
            x += 32
        }
        return pixels
    }

    private fun argb(
        r: Int,
        g: Int,
        b: Int,
        a: Int,
    ): Int = (a shl 24) or (r shl 16) or (g shl 8) or b
}
