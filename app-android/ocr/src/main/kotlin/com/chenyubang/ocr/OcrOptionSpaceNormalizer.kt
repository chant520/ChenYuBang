package com.chenyubang.ocr

/** 选项输出归一：汉字间版面 ASCII 空格/制表符压成单个全角空格，不改字词与已有全角空格。 */
internal object OcrOptionSpaceNormalizer {
    private const val IDEOGRAPHIC_SPACE = "\u3000"
    private val GAP_BETWEEN_HAN = Regex("(?<=\\p{IsHan})[ \\t]+(?=\\p{IsHan})")

    fun normalize(options: Map<String, String>): Map<String, String> =
        options.mapValues { (_, text) -> GAP_BETWEEN_HAN.replace(text, IDEOGRAPHIC_SPACE) }
}
