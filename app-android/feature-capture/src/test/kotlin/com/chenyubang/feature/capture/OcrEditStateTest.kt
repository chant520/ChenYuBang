package com.chenyubang.feature.capture

import com.chenyubang.ocr.OcrBox
import com.chenyubang.ocr.OcrEngine
import com.chenyubang.ocr.OcrResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** P19 多行题干与字段框状态：识别回填、保存恢复、剪裁。 */
class OcrEditStateTest {
    private class FakeEngine(private val result: OcrResult) : OcrEngine {
        override suspend fun recognize(imagePath: String): OcrResult = result
    }

    @Test
    fun `识别结果回填多行题干与字段框`() =
        runBlocking {
            val edit = OcrEdit(null)
            val result =
                OcrResult(
                    stem = "题干第一行\n题干第二行",
                    options = mapOf("A" to "甲"),
                    rawLines = listOf("题干第一行", "题干第二行", "A．甲"),
                    durationMs = 1,
                    fieldBoxes =
                        mapOf(
                            "stem" to OcrBox(0f, 0f, 100f, 40f),
                            "A" to OcrBox(0f, 50f, 90f, 70f),
                        ),
                    upscaledWidth = 1400,
                    upscaledHeight = 700,
                )
            edit.recognize(FakeEngine(result), "crop.jpg")
            assertEquals("题干第一行\n题干第二行", edit.stem)
            assertEquals(2, edit.fieldBoxes.size)
            assertEquals(1400, edit.upscaledWidth)
            assertEquals(700, edit.upscaledHeight)
            assertEquals(3, edit.lineCount)
        }

    @Test
    fun `提交时剪裁保留多行题干内部换行`() {
        val edit = OcrEdit(null).apply { stem = "  第一行\n第二行  " }
        assertEquals("第一行\n第二行", edit.trimmed().stem)
    }
}
