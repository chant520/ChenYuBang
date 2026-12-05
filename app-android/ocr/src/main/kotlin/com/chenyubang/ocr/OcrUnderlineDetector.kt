package com.chenyubang.ocr

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 纯像素水平下划线检测：只在题干区域扫描长而扁的深色连续线段，不依赖网络或 OpenCV。
 * 输入/输出坐标均为上采样图尺度；候选需避开已有文字框，防止把文字长横与表格线当填空位。
 */
internal object OcrUnderlineDetector {
    private const val ALPHA_OPAQUE = 0xFF000000.toInt()
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val COLOR_MASK = 0xFF
    private const val RED_WEIGHT = 299
    private const val GREEN_WEIGHT = 587
    private const val BLUE_WEIGHT = 114
    private const val LUMA_DIVISOR = 1000
    private const val DARK_LUMA = 130

    private const val MIN_WIDTH_RATIO = 1.5f
    private const val MAX_HEIGHT_RATIO = 0.12f
    private const val MAX_GAP_RATIO = 0.05f
    private const val MIN_WIDTH_PX = 24
    private const val MIN_HEIGHT_PX = 1
    private const val MAX_HEIGHT_PX = 12
    private const val MAX_ABSORB_HEIGHT_RATIO = 3
    private const val MAX_ABSORB_EXTRA_PX = 2
    private const val MAX_GAP_PX = 4
    private const val MIN_FILL_RATIO = 0.7f
    private const val MIN_OVERLAP_RATIO = 0.55f
    private const val MAX_TEXT_OVERLAP_RATIO = 0.45f
    private const val TEXT_VERTICAL_PAD = 16f
    private const val TEXT_VERTICAL_PAD_RATIO = 0.3f
    private const val TEXT_OVERLAP_VERTICAL_PAD = 2f
    private const val RIGHT_EDGE_HEIGHT_RATIO = 2f
    private const val RIGHT_EDGE_LEFT_GAP_RATIO = 0.25f
    private const val TEXT_ADJACENCY_RATIO = 2.5f
    private const val TEXT_EDGE_TOLERANCE = 8f
    private const val BLANK_SCORE = 0.75f

    data class Image(val pixels: IntArray, val width: Int, val height: Int)

    /**
     * [bottomLimit] 为选项区起始 y（上采样图坐标），[textBoxes] 为已知文字框。
     * 纯函数：不读位图、不改 [Image.pixels]，便于合成像素回归。
     */
    fun detect(
        image: Image,
        medianLineHeight: Float,
        bottomLimit: Float,
        textBoxes: List<OcrDetPostProcess.Box>,
    ): List<OcrDetPostProcess.Box> {
        val ready = image.width > 0 && image.height > 0 && medianLineHeight > 0f
        if (!ready || image.pixels.size < image.width * image.height) return emptyList()
        val minWidth = max(MIN_WIDTH_PX, (medianLineHeight * MIN_WIDTH_RATIO).roundToInt())
        val maxHeight =
            min(
                MAX_HEIGHT_PX,
                max(MIN_HEIGHT_PX, (medianLineHeight * MAX_HEIGHT_RATIO).roundToInt()),
            )
        val maxGap = min(MAX_GAP_PX, max(MIN_HEIGHT_PX, (medianLineHeight * MAX_GAP_RATIO).roundToInt()))
        val limit = if (bottomLimit.isInfinite()) image.height else bottomLimit.roundToInt()
        val lastY = min(image.height, limit.coerceIn(0, image.height))
        val runs = rowRuns(image, lastY, minWidth, maxGap)
        val adjacency = medianLineHeight * TEXT_ADJACENCY_RATIO
        val textPad = max(TEXT_VERTICAL_PAD, medianLineHeight * TEXT_VERTICAL_PAD_RATIO)
        val edgeSpan = max((medianLineHeight * RIGHT_EDGE_HEIGHT_RATIO).roundToInt(), minWidth)
        val rightEdgeGap = max(TEXT_EDGE_TOLERANCE, medianLineHeight * RIGHT_EDGE_LEFT_GAP_RATIO)
        val hasRightEdgeNeighbor = { box: OcrDetPostProcess.Box ->
            textBoxes.any { text ->
                val centerY = (box.top + box.bottom) / 2f
                centerY >= text.top - textPad && centerY <= text.bottom + textPad &&
                    (box.left - text.right) in -TEXT_EDGE_TOLERANCE..rightEdgeGap
            }
        }
        val hasTextNeighbor = { box: OcrDetPostProcess.Box, allowRight: Boolean ->
            val centerY = (box.top + box.bottom) / 2f
            textBoxes.any { text ->
                val sameRow = centerY >= text.top - textPad && centerY <= text.bottom + textPad
                val leftNeighbor = (box.left - text.right) in -TEXT_EDGE_TOLERANCE..adjacency
                val rightNeighbor = allowRight && (text.left - box.right) in -TEXT_EDGE_TOLERANCE..adjacency
                sameRow && (leftNeighbor || rightNeighbor)
            }
        }
        return candidates(runs, minWidth, maxHeight)
            .filterNot { overlapsText(it, textBoxes, TEXT_OVERLAP_VERTICAL_PAD) }
            .filterNot { candidate ->
                val box = candidate.box()
                box.right >= image.width - edgeSpan && !hasRightEdgeNeighbor(box)
            }
            .filter { candidate -> hasTextNeighbor(candidate.box(), true) }
            .map { it.box() }
    }

    private data class Span(val left: Int, val right: Int)

    private data class BridgedRun(val left: Int, val right: Int, val fill: Int, val next: Int)

    private data class RowRun(val y: Int, val left: Int, val right: Int, val fill: Int)

    private class Candidate(run: RowRun) {
        val top = run.y
        var bottom = run.y
        var lastY = run.y
        var left = run.left
        var right = run.right
        var fill = run.fill

        fun absorb(run: RowRun) {
            bottom = max(bottom, run.y)
            lastY = run.y
            left = min(left, run.left)
            right = max(right, run.right)
            fill += run.fill
        }

        fun box(): OcrDetPostProcess.Box =
            OcrDetPostProcess.Box(
                left = left.toFloat(),
                top = top.toFloat(),
                right = right.toFloat(),
                bottom = (bottom + 1).toFloat(),
                score = BLANK_SCORE,
            )
    }

    private fun rowRuns(
        image: Image,
        lastY: Int,
        minWidth: Int,
        maxGap: Int,
    ): List<RowRun> {
        val result = ArrayList<RowRun>()
        for (y in 0 until lastY) {
            val spans = darkSpans(image, y)
            var index = 0
            while (index < spans.size) {
                val run = bridge(spans, index, maxGap)
                if (run.right - run.left >= minWidth) {
                    result.add(RowRun(y, run.left, run.right, run.fill))
                }
                index = run.next
            }
        }
        return result
    }

    private fun darkSpans(
        image: Image,
        y: Int,
    ): List<Span> {
        val result = ArrayList<Span>()
        val offset = y * image.width
        var x = 0
        while (x < image.width) {
            while (x < image.width && !isDark(image.pixels[offset + x])) x++
            if (x >= image.width) break
            val left = x
            while (x < image.width && isDark(image.pixels[offset + x])) x++
            result.add(Span(left, x))
        }
        return result
    }

    private fun bridge(
        spans: List<Span>,
        start: Int,
        maxGap: Int,
    ): BridgedRun {
        val left = spans[start].left
        var right = spans[start].right
        var fill = right - left
        var next = start + 1
        while (next < spans.size && spans[next].left - right <= maxGap) {
            fill += spans[next].right - spans[next].left
            right = spans[next].right
            next++
        }
        return BridgedRun(left, right, fill, next)
    }

    private fun candidates(
        runs: List<RowRun>,
        minWidth: Int,
        maxHeight: Int,
    ): List<Candidate> {
        val active = ArrayList<Candidate>()
        val finished = ArrayList<Candidate>()
        val absorbLimit = maxHeight * MAX_ABSORB_HEIGHT_RATIO + MAX_ABSORB_EXTRA_PX
        for (run in runs) {
            val expired = active.filter { candidate -> run.y - candidate.lastY > 1 }
            finished.addAll(expired)
            active.removeAll(expired.toSet())
            val matched =
                active
                    .filter { candidate ->
                        candidate.bottom - candidate.top + 1 < absorbLimit && overlapsX(candidate, run)
                    }
                    .maxByOrNull { candidate -> overlap(candidate.left, candidate.right, run.left, run.right) }
            if (matched == null) {
                active.add(Candidate(run))
            } else {
                matched.absorb(run)
            }
        }
        finished.addAll(active)
        return finished.filter { candidate ->
            val width = candidate.right - candidate.left
            val height = candidate.bottom - candidate.top + 1
            width >= minWidth &&
                height in MIN_HEIGHT_PX..maxHeight &&
                candidate.fill.toFloat() / (height * width) >= MIN_FILL_RATIO
        }
    }

    private fun overlapsX(
        candidate: Candidate,
        run: RowRun,
    ): Boolean {
        if (run.y - candidate.lastY > 1) return false
        val overlap = overlap(candidate.left, candidate.right, run.left, run.right)
        return overlap >= min(candidate.right - candidate.left, run.right - run.left) * MIN_OVERLAP_RATIO
    }

    private fun overlapsText(
        candidate: Candidate,
        textBoxes: List<OcrDetPostProcess.Box>,
        verticalPad: Float,
    ): Boolean {
        val box = candidate.box()
        val centerY = (box.top + box.bottom) / 2f
        return textBoxes.any { text ->
            val insideY = centerY >= text.top - verticalPad && centerY <= text.bottom + verticalPad
            val overlap = overlap(box.left, box.right, text.left, text.right)
            insideY && overlap > 0f && overlap / box.width > MAX_TEXT_OVERLAP_RATIO
        }
    }

    private fun overlap(
        leftA: Int,
        rightA: Int,
        leftB: Int,
        rightB: Int,
    ): Int = max(0, min(rightA, rightB) - max(leftA, leftB))

    private fun overlap(
        leftA: Float,
        rightA: Float,
        leftB: Float,
        rightB: Float,
    ): Float = max(0f, min(rightA, rightB) - max(leftA, leftB))

    private fun isDark(pixel: Int): Boolean {
        if (pixel and ALPHA_OPAQUE == 0) return true
        val red = pixel shr RED_SHIFT and COLOR_MASK
        val green = pixel shr GREEN_SHIFT and COLOR_MASK
        val blue = pixel and COLOR_MASK
        val luma = (red * RED_WEIGHT + green * GREEN_WEIGHT + blue * BLUE_WEIGHT) / LUMA_DIVISOR
        return luma < DARK_LUMA
    }
}
