package com.chenyubang.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OcrModelStoreTest {
    @Test
    fun `字典字节常量与资产实际字节数一致`() {
        val dictionary = File("src/main/assets/ocr/ppocr_keys_v1.txt")
        assertTrue("asset not found: ${dictionary.path}", dictionary.isFile)
        assertEquals(dictionary.length(), OcrModelStore.KEYS_BYTES)
    }
}
