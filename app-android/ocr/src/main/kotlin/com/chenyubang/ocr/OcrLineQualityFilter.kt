package com.chenyubang.ocr

/**
 * 低质量识别行过滤：以同图中位检测框高为基准，低置信或异常小框单独命中即丢弃。
 * 阈值为真机正文分布下的保守值；不记录任何识别文本。
 */
internal object OcrLineQualityFilter {
    internal const val MIN_LINE_SCORE = 0.65f
    internal const val MIN_HEIGHT_RATIO = 0.7f

    /** 低分与小框取「或」：任一异常命中即过滤；中位行高缺失时只按低分判断。 */
    fun shouldDrop(
        score: Float,
        boxHeight: Float,
        medianLineHeight: Float,
    ): Boolean =
        score < MIN_LINE_SCORE ||
            (medianLineHeight > 0f && boxHeight / medianLineHeight < MIN_HEIGHT_RATIO)

    /** 同图检测框高中位数，作为小框比例的分母。 */
    fun medianLineHeight(boxes: List<OcrDetPostProcess.Box>): Float {
        if (boxes.isEmpty()) return 0f
        val heights = boxes.map { it.height }.sorted()
        val middle = heights.size / 2
        return if (heights.size % 2 == 1) {
            heights[middle]
        } else {
            (heights[middle - 1] + heights[middle]) / 2f
        }
    }
}
