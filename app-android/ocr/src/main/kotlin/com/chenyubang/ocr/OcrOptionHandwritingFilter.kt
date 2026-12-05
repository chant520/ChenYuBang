package com.chenyubang.ocr

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 选项区手写补充过滤：色差/列投影通道与跨选项字数一致性通道并行取或，任一命中即从
 * 选项文本尾部截断；都无信号则保留原输出。只处理 A–D，题干不进入本过滤器。
 *
 * 色差用 B−R（ARGB Int 像素），不设全局阈值：同一行左/右印刷存在缓慢色漂，只有
 * 突然变低且被空白列隔开的尾部连通域才会触发。黑笔/低对比手写与印刷色差接近，改由
 * 字数一致性通道处理：以 A–D 非空白字符数的中位数为基准，仅截断少数、轻微超长项。
 */
internal object OcrOptionHandwritingFilter {
    private const val INK_GRAY_MAX = 140
    private const val COLOR_MASK = 0xFF
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val COARSE_GAP_RATIO = 0.14f
    private const val FINE_GAP_RATIO = 0.04f
    private const val MIN_COLOR_GAP = 2f
    private const val MAX_HANDWRITING_COLOR = 6f
    private const val MIN_INK_PIXELS = 24
    private const val MIN_FINE_RUNS_TO_COUNT = 3
    private const val MIN_KEPT_CHARACTERS = 2
    private const val MIN_OPTIONS_FOR_CONSISTENCY = 3
    private val OPTION_KEYS = setOf("A", "B", "C", "D")

    /** 送识别的 upscale 图像素与框坐标同尺度；medianLineHeight 用于把间隔阈值归一到行高。 */
    internal data class Image(
        val pixels: IntArray,
        val width: Int,
        val height: Int,
        val medianLineHeight: Float,
    )

    /** 未命中的字段保持原值；题干与其他键即使带框也不参与过滤。 */
    fun filter(
        options: Map<String, String>,
        fieldBoxes: Map<String, OcrDetPostProcess.Box>,
        image: Image,
    ): Map<String, String> {
        val imageValid =
            image.pixels.isNotEmpty() && image.width > 0 && image.height > 0 && image.medianLineHeight > 0f
        val consistency = consistencyCounts(options)
        val result = LinkedHashMap<String, String>()
        options.forEach { (key, text) ->
            val box = fieldBoxes[key]
            val colorCount =
                if (imageValid && isOption(key, text, box)) {
                    trailingHandwritingCount(text, checkNotNull(box), image)
                } else {
                    0
                }
            val count = max(colorCount, consistency[key] ?: 0)
            result[key] = if (count > 0) dropTrailing(text, count) else text
        }
        return result
    }

    /**
     * 跨选项字数一致性：选项少于 3 个或中位数不足 2 字不启用；仅当超长项不超过半数、
     * 且超出量不超过中位数一半时，把超长尾部截断到中位数。混合长度题保持原样。
     * 仅依赖文本，像素无效或框缺失时仍生效。
     */
    @Suppress("ReturnCount")
    private fun consistencyCounts(options: Map<String, String>): Map<String, Int> {
        val counts =
            options
                .filterKeys { it in OPTION_KEYS }
                .mapValues { (_, text) -> text.count { !it.isWhitespace() } }
                .filterValues { it > 0 }
        if (counts.size < MIN_OPTIONS_FOR_CONSISTENCY) return emptyMap()
        val sorted = counts.values.sorted()
        val middle = sorted.size / 2
        val med =
            if (sorted.size % 2 == 0) {
                (sorted[middle - 1] + sorted[middle]) / 2f
            } else {
                sorted[middle].toFloat()
            }
        if (med < MIN_KEPT_CHARACTERS) return emptyMap()
        val overlong = counts.filterValues { count -> count > med }
        if (overlong.isEmpty() || overlong.size * 2 > counts.size) return emptyMap()
        return overlong
            .filterValues { count -> count - med <= med / 2f }
            .mapValues { (_, count) -> (count - med).roundToInt() }
    }

    private fun isOption(
        key: String,
        text: String,
        box: OcrDetPostProcess.Box?,
    ): Boolean = key in OPTION_KEYS && box != null && text.isNotBlank()

    @Suppress("ReturnCount")
    private fun trailingHandwritingCount(
        text: String,
        box: OcrDetPostProcess.Box,
        image: Image,
    ): Int {
        val contentCharacters = text.count { !it.isWhitespace() }
        if (contentCharacters <= MIN_KEPT_CHARACTERS) return 0
        val columns = inkColumns(box, image) ?: return 0
        val coarseGap = max(2, (image.medianLineHeight * COARSE_GAP_RATIO).toInt())
        val coarseRuns = runs(columns, coarseGap)
        if (coarseRuns.size < 2) return 0

        val overall = weightedColor(coarseRuns)
        val boundary = coarseRuns.indexOfFirst { run -> run.ink >= MIN_INK_PIXELS && run.color <= overall }
        if (boundary <= 0 || boundary >= coarseRuns.size) return 0
        val leading = coarseRuns.subList(0, boundary)
        val trailing = coarseRuns.subList(boundary, coarseRuns.size)
        if (leading.sumOf { it.ink } < MIN_INK_PIXELS) return 0
        if (trailing.sumOf { it.ink } < MIN_INK_PIXELS) return 0
        if (weightedColor(leading) - weightedColor(trailing) < MIN_COLOR_GAP) return 0
        if (weightedColor(trailing) > MAX_HANDWRITING_COLOR) return 0

        val fineGap = max(0, (image.medianLineHeight * FINE_GAP_RATIO).toInt())
        val fineRuns = runs(columns, fineGap)
        val trailingFine = fineRuns.filter { it.start >= trailing.first().start }
        val leadingFine = fineRuns.filter { it.end <= leading.last().end }
        if (trailingFine.isEmpty() || leadingFine.isEmpty()) return 0
        val count =
            if (trailingFine.size >= MIN_FINE_RUNS_TO_COUNT) {
                trailingFine.size
            } else {
                val width = trailing.last().end - trailing.first().start + 1
                (width / characterPitch(leadingFine)).roundToInt()
            }
        return count.coerceIn(1, contentCharacters - MIN_KEPT_CHARACTERS)
    }

    /** 列投影：每个列累计墨迹像素数与 B−R 之和，避免为几何信号另起缩放/识别链路。 */
    private fun inkColumns(
        box: OcrDetPostProcess.Box,
        image: Image,
    ): List<Column>? {
        val left = box.left.toInt().coerceIn(0, image.width - 1)
        val top = box.top.toInt().coerceIn(0, image.height - 1)
        val right = box.right.toInt().coerceIn(left + 1, image.width)
        val bottom = box.bottom.toInt().coerceIn(top + 1, image.height)
        val columns = MutableList(right - left) { Column(0, 0) }
        for (y in top until bottom) {
            val row = y * image.width
            for (x in left until right) {
                val argb = image.pixels[row + x]
                val r = (argb shr RED_SHIFT) and COLOR_MASK
                val g = (argb shr GREEN_SHIFT) and COLOR_MASK
                val b = argb and COLOR_MASK
                if (r < INK_GRAY_MAX && g < INK_GRAY_MAX && b < INK_GRAY_MAX) {
                    val index = x - left
                    val current = columns[index]
                    columns[index] = Column(current.ink + 1, current.colorSum + b - r)
                }
            }
        }
        return columns.takeIf { it.any { column -> column.ink > 0 } }
    }

    /** 把连续墨迹列并成字/词组；间隔不超过 [gap] 的相邻段合并，保留空白列作为边界。 */
    private fun runs(
        columns: List<Column>,
        gap: Int,
    ): List<Run> {
        val result = ArrayList<Run>()
        var start = -1
        var ink = 0
        var colorSum = 0
        columns.forEachIndexed { index, column ->
            if (column.ink > 0) {
                if (start < 0) start = index
                ink += column.ink
                colorSum += column.colorSum
            } else if (start >= 0) {
                appendRun(result, Run(start, index - 1, ink, colorSum), gap)
                start = -1
                ink = 0
                colorSum = 0
            }
        }
        if (start >= 0) appendRun(result, Run(start, columns.lastIndex, ink, colorSum), gap)
        return result
    }

    private fun appendRun(
        result: MutableList<Run>,
        run: Run,
        gap: Int,
    ) {
        val previous = result.lastOrNull()
        if (previous != null && run.start - previous.end - 1 <= gap) {
            result[result.lastIndex] =
                Run(previous.start, run.end, previous.ink + run.ink, previous.colorSum + run.colorSum)
        } else {
            result.add(run)
        }
    }

    /** 印刷字间距中位数；细连通域被笔画断开时仍能得到接近真实字宽的步长。 */
    private fun characterPitch(leadingFine: List<Run>): Float {
        val deltas = leadingFine.zipWithNext().map { (first, second) -> second.start - first.start }
        val widths = leadingFine.map { it.end - it.start + 1 }
        val values = if (deltas.size >= 2) deltas else widths
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[middle - 1] + sorted[middle]) / 2f
        } else {
            sorted[middle].toFloat()
        }
    }

    private fun weightedColor(runs: List<Run>): Float {
        val ink = runs.sumOf { it.ink }
        return if (ink == 0) 0f else runs.sumOf { it.ink * it.color.toDouble() }.toFloat() / ink
    }

    /** 从尾部按字符数截断，并去掉截断后残留的分隔空白。 */
    private fun dropTrailing(
        text: String,
        count: Int,
    ): String {
        var remaining = count
        var end = text.length
        while (end > 0 && remaining > 0) {
            if (!text[end - 1].isWhitespace()) remaining--
            end--
        }
        while (end > 0 && text[end - 1].isWhitespace()) end--
        return text.substring(0, end)
    }

    private data class Column(val ink: Int, val colorSum: Int)

    private data class Run(
        val start: Int,
        val end: Int,
        val ink: Int,
        val colorSum: Int,
    ) {
        val color: Float get() = colorSum.toFloat() / ink
    }
}
