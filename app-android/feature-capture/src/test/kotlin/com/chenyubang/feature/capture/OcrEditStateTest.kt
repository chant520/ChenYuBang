package com.chenyubang.feature.capture

import com.chenyubang.ocr.OcrBox
import com.chenyubang.ocr.OcrEngine
import com.chenyubang.ocr.OcrResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
                    medianLineHeightPx = 48f,
                )
            edit.recognize(FakeEngine(result), "crop.jpg")
            assertEquals("题干第一行\n题干第二行", edit.stem)
            assertEquals(48f, edit.medianLineHeightPx, 0f)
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

    @Test
    fun `重跑引擎抛错后清空旧框与尺寸`() =
        runBlocking {
            val edit = OcrEdit(null)
            val ok =
                OcrResult(
                    stem = "题干",
                    options = mapOf("A" to "甲"),
                    rawLines = listOf("题干", "A．甲"),
                    durationMs = 1,
                    fieldBoxes = mapOf("stem" to OcrBox(0f, 0f, 100f, 40f)),
                    upscaledWidth = 1400,
                    upscaledHeight = 700,
                    medianLineHeightPx = 42f,
                )
            edit.recognize(FakeEngine(ok), "crop.jpg")
            assertEquals(1, edit.fieldBoxes.size)
            assertEquals(42f, edit.medianLineHeightPx, 0f)

            edit.rerun()
            edit.recognize(
                object : OcrEngine {
                    override suspend fun recognize(imagePath: String): OcrResult = error("JNI crash")
                },
                "crop.jpg",
            )
            assertTrue(edit.failed)
            assertTrue(edit.fieldBoxes.isEmpty())
            assertEquals(0, edit.upscaledWidth)
            assertEquals(0, edit.upscaledHeight)
            assertEquals(0f, edit.medianLineHeightPx, 0f)
        }

    @Test
    fun `存档只含字段框无尺寸时恢复不越界`() {
        val saved =
            listOf<Any>(
                "题干",
                listOf("甲", "", "", ""),
                true,
                0,
                2,
                false,
                false,
                false,
                listOf("stem"),
                listOf(0f, 0f, 100f, 40f),
            )
        val edit = checkNotNull(OcrEditSaver.restore(saved))
        assertEquals(1, edit.fieldBoxes.size)
        assertEquals(OcrBox(0f, 0f, 100f, 40f), edit.fieldBoxes["stem"])
        assertEquals(0, edit.upscaledWidth)
        assertEquals(0, edit.upscaledHeight)
    }

    @Test
    fun `存档含字段框与尺寸时完整恢复`() {
        val saved =
            listOf<Any>(
                "题干",
                listOf("甲", "", "", ""),
                true,
                0,
                2,
                false,
                false,
                false,
                listOf("stem"),
                listOf(0f, 0f, 100f, 40f),
                1400,
                700,
                36f,
            )
        val edit = checkNotNull(OcrEditSaver.restore(saved))
        assertEquals(1, edit.fieldBoxes.size)
        assertEquals(OcrBox(0f, 0f, 100f, 40f), edit.fieldBoxes["stem"])
        assertEquals(1400, edit.upscaledWidth)
        assertEquals(700, edit.upscaledHeight)
        assertEquals(36f, edit.medianLineHeightPx, 0f)
    }
}
