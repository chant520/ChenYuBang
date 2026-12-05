package com.chenyubang.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** OCR 后处理返工：题干几何重建、填空位几何插入、同行大间隙补空格的真机样张回归。 */
class OcrGeometryReworkTest {
    @Test
    fun `题干按top-left连续拼接并按丢弃框插入填空位`() {
        val stemTexts = sampleStemTexts()
        val lines =
            sampleStemBoxes().zip(stemTexts) { box, text ->
                OcrLineGrouper.Line(box, text)
            } + sampleOptionLines()
        val blankBox = OcrDetPostProcess.Box(1284.92f, 382.46f, 1326.28f, 415.31f, 0.65f)
        val snapshot = lines.map { it.text }
        val result = OcrLineClassifier.classifyWithBoxes(lines, listOf(blankBox))
        val expectedStem =
            stemTexts.take(3).joinToString("") + "____" + stemTexts.drop(3).joinToString("")

        assertEquals(expectedStem, result.stem)
        assertEquals("心中有数\u3000形形色色", result.options["A"])
        assertEquals("心心相印\u3000跃然纸上生动，", result.options["B"])
        val expectedStemBox =
            OcrDetPostProcess.Box(108.21f, 47.42f, 2782.27f, 879.03f, 1.00f)
        assertEquals(expectedStemBox, result.fieldBoxes["stem"])
        assertEquals(snapshot, lines.map { it.text })
    }

    @Test
    fun `同一视觉行按left排序不受det top抖动影响`() {
        val lines =
            listOf(
                OcrLineGrouper.Line(
                    OcrDetPostProcess.Box(117f, 191f, 2727f, 302f, 0.99f),
                    "作为一种彼此相知的语汇，",
                ),
                OcrLineGrouper.Line(
                    OcrDetPostProcess.Box(119f, 357f, 1109f, 441f, 0.99f),
                    "文学可以帮助不同民族的人们",
                ),
                OcrLineGrouper.Line(
                    OcrDetPostProcess.Box(1299f, 345f, 2534f, 429f, 0.98f),
                    "，乃至共同参与世界。所以，世界范围",
                ),
                OcrLineGrouper.Line(
                    OcrDetPostProcess.Box(113f, 488f, 2782f, 590f, 0.99f),
                    "的文学经典展示了“人类”的存在。",
                ),
            ) + shiftedOptions()

        val result = OcrLineClassifier.classifyWithBoxes(lines)

        val expected =
            listOf(
                "作为一种彼此相知的语汇，",
                "文学可以帮助不同民族的人们",
                "，乃至共同参与世界。所以，世界范围",
                "的文学经典展示了“人类”的存在。",
            ).joinToString("")
        assertEquals(expected, result.stem)
    }

    @Test
    fun `同一行中间填空按前后段几何插入`() {
        val lines =
            listOf(
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 0f, 300f, 20f, 0.9f), "文学可以帮助不同民族的人们"),
                OcrLineGrouper.Line(OcrDetPostProcess.Box(420f, 1f, 700f, 21f, 0.9f), "，乃至共同参与世界"),
            ) + shiftedOptions()
        val blank = OcrDetPostProcess.Box(305f, 4f, 410f, 14f, 0.75f)

        val result = OcrLineClassifier.classifyWithBoxes(lines, listOf(blank))

        assertEquals("文学可以帮助不同民族的人们____，乃至共同参与世界", result.stem)
    }

    @Test
    fun `行尾填空插到该行最后一段之后`() {
        val lines =
            listOf(OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 0f, 300f, 20f, 0.9f), "世界范围")) +
                shiftedOptions()
        val blank = OcrDetPostProcess.Box(305f, 4f, 410f, 14f, 0.75f)

        val result = OcrLineClassifier.classifyWithBoxes(lines, listOf(blank))

        assertEquals("世界范围____", result.stem)
    }

    @Test
    fun `无det填空信号时不猜下划线`() {
        val lines =
            listOf(
                OcrLineGrouper.Line(
                    OcrDetPostProcess.Box(0f, 0f, 300f, 20f, 0.9f),
                    "文学可以帮助不同民族的人们",
                ),
                OcrLineGrouper.Line(
                    OcrDetPostProcess.Box(400f, 2f, 700f, 22f, 0.9f),
                    "，乃至共同参与世界",
                ),
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 40f, 300f, 60f, 0.9f), "A．甲"),
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 80f, 300f, 100f, 0.9f), "B．乙"),
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 120f, 300f, 140f, 0.9f), "C．丙"),
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 160f, 300f, 180f, 0.9f), "D．丁"),
            )
        val result = OcrLineClassifier.classifyWithBoxes(lines)

        assertEquals("文学可以帮助不同民族的人们，乃至共同参与世界", result.stem)
        assertFalse(result.stem.contains('_'))
    }

    @Test
    fun `选项同行大间隙补空格且保持x顺序`() {
        val stem = OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 0f, 300f, 20f, 0.9f), "题干")
        val result = OcrLineClassifier.classifyWithBoxes(listOf(stem) + sampleOptionLines())

        assertEquals("心中有数\u3000形形色色", result.options["A"])
        assertEquals("心心相印\u3000跃然纸上生动，", result.options["B"])
        assertEquals("心领神会\u3000林林总总", result.options["C"])
        assertEquals("融会贯通\u3000多姿多彩", result.options["D"])
    }

    @Test
    fun `选项汉字间ASCII空格归一为全角空格`() {
        val stem = OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 0f, 300f, 20f, 0.9f), "题干")
        val option =
            OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 40f, 400f, 60f, 0.9f), "A.心中有数 形形色色")

        val result = OcrLineClassifier.classifyWithBoxes(listOf(stem, option))

        assertEquals("心中有数\u3000形形色色", result.options["A"])
        assertEquals("题干", result.stem)
    }

    @Test
    fun `末四行短且无标点时回填并标记推测`() {
        val result =
            OcrLineClassifier.classifyDetailed(
                listOf(
                    "题干第一行",
                    "题干第二行",
                    "题干第三行",
                    "题干第四行，依次填入画横线部分最恰当的一项是：",
                    "同气连枝",
                    "异曲同工",
                    "同日而语",
                    "同声相应",
                ),
            )
        assertTrue(result.guessed)
        assertEquals(mapOf("A" to "同气连枝", "B" to "异曲同工", "C" to "同日而语", "D" to "同声相应"), result.options)
    }

    @Test
    fun `一行句末标点且14字边界仍回填`() {
        val atLimit = "甲".repeat(14)
        val result =
            OcrLineClassifier.classifyDetailed(
                listOf(
                    "题干第一行",
                    "依次填入画横线部分最怡当的一项是：",
                    "同气连枝",
                    "心心相印跃然纸上生动。",
                    atLimit,
                    "融会贯通",
                ),
            )
        assertTrue(result.guessed)
        assertEquals(
            mapOf("A" to "同气连枝", "B" to "心心相印跃然纸上生动。", "C" to atLimit, "D" to "融会贯通"),
            result.options,
        )

        val overLimit =
            OcrLineClassifier.classifyDetailed(
                listOf(
                    "题干第一行",
                    "依次填入画横线部分最怡当的一项是：",
                    "同气连枝",
                    "心心相印跃然纸上生动。",
                    "甲".repeat(15),
                    "融会贯通",
                ),
            )
        assertTrue(overLimit.options.isEmpty())
        assertFalse(overLimit.guessed)
    }

    @Test
    fun `无选项引导语不得回填末四行`() {
        val result =
            OcrLineClassifier.classifyDetailed(
                listOf("题干第一行", "题干第二行", "普通正文结尾：", "同气连枝", "异曲同工", "同日而语", "同声相应"),
            )
        assertTrue(result.options.isEmpty())
        assertFalse(result.guessed)
    }

    @Test
    fun `无标记时选项区上限退回引导语行top`() {
        val lines =
            listOf(
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 0f, 300f, 20f, 0.9f), "题干第一行"),
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 742f, 400f, 780f, 0.9f), "依次填入画横线部分最怡当的一项是："),
            )
        assertEquals(742f, OcrBlankPlacement.optionRegionTop(lines), 0f)
    }

    @Test
    fun `有标记时选项区上限仍取最早标记行top`() {
        val lines =
            listOf(
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 0f, 300f, 20f, 0.9f), "题干"),
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 120f, 400f, 150f, 0.9f), "依次填入画横线部分最恰当的一项是："),
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 200f, 200f, 230f, 0.9f), "A．甲"),
                OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 260f, 200f, 290f, 0.9f), "B．乙"),
            )
        assertEquals(200f, OcrBlankPlacement.optionRegionTop(lines), 0f)
    }

    @Test
    fun `无标记无引导语时选项区上限为正无穷`() {
        val lines = listOf(OcrLineGrouper.Line(OcrDetPostProcess.Box(0f, 0f, 300f, 20f, 0.9f), "普通正文"))
        assertEquals(Float.POSITIVE_INFINITY, OcrBlankPlacement.optionRegionTop(lines), 0f)
    }

    private fun sampleStemTexts(): List<String> =
        listOf(
            "例4（2025湖南）不同国家和民族之间的对话，很大一部分是建立在世界意",
            "识的基础之上。世界之大，个人只能涉足有限的处所；作为一种彼此相知的语汇，",
            "文学可以帮助不同民族的人们",
            "，乃至共同参与世界。所以，世界范围",
            "的文学经典展示了“人类”的存在。“人类”生活在地球的各个角落，然而，他",
            "们是相互联系的共同体一一不论他们自己能否意识到这一点。",
            "依次填入画横线部分最恰当的一项是：",
        )

    private fun sampleStemBoxes(): List<OcrDetPostProcess.Box> =
        listOf(
            OcrDetPostProcess.Box(269.84f, 47.42f, 2773.36f, 141.27f, 0.99f),
            OcrDetPostProcess.Box(117.66f, 191.23f, 2727.14f, 302.00f, 0.99f),
            OcrDetPostProcess.Box(119.24f, 345.14f, 1109.56f, 429.46f, 1.00f),
            OcrDetPostProcess.Box(1299.10f, 357.41f, 2534.50f, 433.74f, 0.98f),
            OcrDetPostProcess.Box(113.73f, 488.39f, 2782.27f, 590.75f, 0.99f),
            OcrDetPostProcess.Box(108.21f, 631.65f, 2134.99f, 742.11f, 0.99f),
            OcrDetPostProcess.Box(260.65f, 786.03f, 1508.95f, 879.03f, 0.99f),
        )

    private fun shiftedOptions(): List<OcrLineGrouper.Line> =
        sampleOptionLines().map { line ->
            line.copy(box = line.box.copy(top = line.box.top + 40f, bottom = line.box.bottom + 40f))
        }

    private fun sampleOptionLines(): List<OcrLineGrouper.Line> =
        listOf(
            OcrLineGrouper.Line(
                OcrDetPostProcess.Box(260.60f, 931.63f, 632.20f, 1028.04f, 0.99f),
                "A.心中有数",
            ),
            OcrLineGrouper.Line(
                OcrDetPostProcess.Box(775.14f, 940.88f, 1090.46f, 1028.73f, 0.99f),
                "形形色色",
            ),
            OcrLineGrouper.Line(
                OcrDetPostProcess.Box(767.28f, 1068.47f, 1303.12f, 1182.51f, 0.99f),
                "跃然纸上生动，",
            ),
            OcrLineGrouper.Line(
                OcrDetPostProcess.Box(256.21f, 1082.67f, 630.19f, 1171.62f, 0.98f),
                "B.心心相印",
            ),
            OcrLineGrouper.Line(
                OcrDetPostProcess.Box(257.34f, 1226.19f, 635.46f, 1322.72f, 0.99f),
                "C.心领神会",
            ),
            OcrLineGrouper.Line(
                OcrDetPostProcess.Box(778.44f, 1238.91f, 1083.96f, 1326.54f, 0.99f),
                "林林总总",
            ),
            OcrLineGrouper.Line(
                OcrDetPostProcess.Box(256.52f, 1364.37f, 642.68f, 1475.84f, 0.99f),
                "D.融会贯通",
            ),
            OcrLineGrouper.Line(
                OcrDetPostProcess.Box(776.40f, 1385.76f, 1092.40f, 1480.93f, 0.99f),
                "多姿多彩",
            ),
        )
}
