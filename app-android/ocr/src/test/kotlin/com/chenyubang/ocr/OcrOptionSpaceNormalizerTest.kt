package com.chenyubang.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

/** 选项空格归一：只压汉字间版面空格，不改字词、不重复插入、stem 不受影响。 */
class OcrOptionSpaceNormalizerTest {
    @Test
    fun `汉字间ASCII空格改为单个全角空格`() {
        val options = mapOf("A" to "心中有数 形形色色")

        val result = OcrOptionSpaceNormalizer.normalize(options)

        assertEquals(mapOf("A" to "心中有数\u3000形形色色"), result)
    }

    @Test
    fun `已有全角与连续ASCII空格都只保留一个全角空格`() {
        val options =
            mapOf(
                "A" to "心中有数   形形色色",
                "B" to "心心相印\u3000跃然纸上",
                "C" to "A B 心领神会",
            )

        val result = OcrOptionSpaceNormalizer.normalize(options)

        assertEquals("心中有数\u3000形形色色", result["A"])
        assertEquals("心心相印\u3000跃然纸上", result["B"])
        assertEquals("A B 心领神会", result["C"])
    }
}
