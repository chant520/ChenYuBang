package com.chenyubang.ocr

import kotlin.math.abs

/**
 * 题干填空位几何插入：先按行聚类并用行代表 top 排序，组内按 left 排序；
 * 同行前后段夹住空白或行尾空白插在该行末段之后。无坐标或没有空白框时不猜。
 */
internal object OcrBlankPlacement {
    private const val BLANK_PLACEHOLDER = "____"
    private const val BLANK_EDGE_TOLERANCE = 12f
    private const val BLANK_WIDTH_TOLERANCE_RATIO = 0.2f
    private const val BLANK_ROW_PADDING = 4f
    private const val BLANK_ROW_PADDING_RATIO = 0.25f
    private const val BLANK_OVERLAP_RATIO = 0.5f
    private const val MIN_BLANK_ASPECT_RATIO = 1.2f
    private const val MAX_BLANK_HEIGHT_RATIO = 0.5f
    private const val MIN_FALLBACK_GAP_RATIO = 1.5f
    private const val MAX_FALLBACK_GAP_RATIO = 3f
    private const val VERTICAL_COST_WEIGHT = 0.01f

    data class Piece(val box: OcrDetPostProcess.Box?, val text: String, val row: Int = 0)

    /** 第一个 A–D 选项标记所在的 y；无标记时退回选项引导语行，两者都没有返回正无穷。 */
    fun optionRegionTop(lines: List<OcrLineGrouper.Line>): Float =
        lines
            .mapNotNull { line -> OcrLineClassifier.OPTION_MARKER.find(line.text.trim())?.let { line.box.top } }
            .minOrNull()
            ?: lines
                .mapNotNull { line -> OcrLineClassifier.OPTION_CUE.find(line.text.trim())?.let { line.box.top } }
                .minOrNull()
            ?: Float.POSITIVE_INFINITY

    fun build(
        pieces: List<Piece>,
        blankBoxes: List<OcrDetPostProcess.Box>,
    ): String {
        if (pieces.isEmpty()) return ""
        val geometric = pieces.all { it.box != null }
        val sorted = if (geometric) sortedPieces(pieces) else pieces
        val texts = sorted.map { it.text }.toMutableList()
        if (geometric) {
            val indices = insertionIndices(sorted, blankBoxes).toMutableSet()
            // 仅在图中已有填空信号时按同行大间隙兜底，避免纯标点空格被当成填空。
            if (indices.isNotEmpty()) indices.addAll(geometricGapIndices(sorted))
            indices.sortedDescending().forEach { texts.add(it, BLANK_PLACEHOLDER) }
        }
        return texts.joinToString(separator = if (geometric) "" else "\n")
    }

    private fun sortedPieces(pieces: List<Piece>): List<Piece> {
        val rows = pieces.groupBy { it.row }
        return rows.keys
            .sortedBy { row -> representativeTop(rows.getValue(row)) }
            .flatMap { row -> rows.getValue(row).sortedBy { checkNotNull(it.box).left } }
    }

    /** 行代表 top 取该行各框垂直中心的中位数，避免单个 det 框 top 异常打乱视觉行序。 */
    private fun representativeTop(rowPieces: List<Piece>): Float {
        val centers = rowPieces.map { checkNotNull(it.box).let { box -> box.top + box.height / 2f } }.sorted()
        val middle = centers.size / 2
        return if (centers.size % 2 == 1) {
            centers[middle]
        } else {
            (centers[middle - 1] + centers[middle]) / 2f
        }
    }

    private fun insertionIndices(
        sorted: List<Piece>,
        blankBoxes: List<OcrDetPostProcess.Box>,
    ): List<Int> =
        dedupeBlankBoxes(blankBoxes, sorted)
            .mapNotNull { blank -> insertionIndex(sorted, blank) }
            .distinct()

    /** 同行两文字框间距达到字高 1.5–3 倍时视作潜在填空；无填空信号时调用方不启用。 */
    private fun geometricGapIndices(sorted: List<Piece>): List<Int> {
        val heights = sorted.mapNotNull { it.box }.map { it.height }.sorted()
        if (heights.size < 2) return emptyList()
        val median = heights[heights.size / 2]
        val minGap = median * MIN_FALLBACK_GAP_RATIO
        val maxGap = median * MAX_FALLBACK_GAP_RATIO
        return sorted
            .withIndex()
            .toList()
            .groupBy { it.value.row }
            .values
            .flatMap { row ->
                row
                    .sortedBy { checkNotNull(it.value.box).left }
                    .zipWithNext()
                    .mapNotNull { (before, after) ->
                        val left = checkNotNull(before.value.box)
                        val right = checkNotNull(after.value.box)
                        val gap = right.left - left.right
                        if (gap in minGap..maxGap) before.index + 1 else null
                    }
            }
    }

    /** 同一填空位可能既来自 det 丢弃框又来自像素检测；重叠框只保留一个插入点。 */
    private fun dedupeBlankBoxes(
        boxes: List<OcrDetPostProcess.Box>,
        sorted: List<Piece>,
    ): List<OcrDetPostProcess.Box> {
        val heights = sorted.mapNotNull { it.box }.map { it.height }.sorted()
        val medianHeight = if (heights.isEmpty()) 0f else heights[heights.size / 2]
        val maxBlankHeight = medianHeight * MAX_BLANK_HEIGHT_RATIO
        val kept = ArrayList<OcrDetPostProcess.Box>()
        boxes
            .filter { box ->
                box.height > 0f &&
                    box.width / box.height >= MIN_BLANK_ASPECT_RATIO &&
                    (medianHeight <= 0f || box.height <= maxBlankHeight)
            }
            .sortedWith(compareBy({ it.top }, { it.left }))
            .forEach { box ->
                val duplicate =
                    kept.any { existing ->
                        val overlapX = overlap(existing.left, existing.right, box.left, box.right)
                        val overlapY = overlap(existing.top, existing.bottom, box.top, box.bottom)
                        val shorter = minOf(existing.width, box.width)
                        val thinner = minOf(existing.height, box.height)
                        shorter > 0f && thinner > 0f &&
                            overlapX / shorter >= BLANK_OVERLAP_RATIO &&
                            overlapY / thinner >= BLANK_OVERLAP_RATIO
                    }
                if (!duplicate) kept.add(box)
            }
        return kept
    }

    private fun insertionIndex(
        sorted: List<Piece>,
        blank: OcrDetPostProcess.Box,
    ): Int? {
        val centerY = (blank.top + blank.bottom) / 2f
        val tolerance =
            maxOf(BLANK_EDGE_TOLERANCE, blank.height, blank.width * BLANK_WIDTH_TOLERANCE_RATIO)
        val rows = sorted.withIndex().toList().groupBy { it.value.row }
        return rows.values
            .filter { group ->
                group.any { (_, piece) ->
                    val box = checkNotNull(piece.box)
                    val padding = maxOf(BLANK_ROW_PADDING, box.height * BLANK_ROW_PADDING_RATIO)
                    centerY >= box.top - padding && centerY <= box.bottom + padding
                }
            }
            .map { group -> group.sortedBy { (_, piece) -> checkNotNull(piece.box).left } }
            .mapNotNull { row -> insertionForRow(row, blank, tolerance, centerY) }
            .minByOrNull { it.cost }
            ?.index
    }

    private data class RowInsertion(val index: Int, val cost: Float)

    private fun insertionForRow(
        row: List<IndexedValue<Piece>>,
        blank: OcrDetPostProcess.Box,
        tolerance: Float,
        centerY: Float,
    ): RowInsertion? {
        val previous =
            row.lastOrNull { (_, piece) -> checkNotNull(piece.box).right <= blank.left + tolerance }
        val next =
            previous?.let { before ->
                row.firstOrNull { (index, piece) ->
                    index > before.index && checkNotNull(piece.box).left >= blank.right - tolerance
                }
            }
        val rowLast = row.lastOrNull()
        val index =
            when {
                previous == null || rowLast == null -> null
                next != null -> previous.index + 1
                previous.index == rowLast.index -> previous.index + 1
                else -> null
            } ?: return null
        val leftGap =
            previous?.let { maxOf(0f, blank.left - checkNotNull(it.value.box).right) } ?: tolerance
        val rightGap = next?.let { maxOf(0f, checkNotNull(it.value.box).left - blank.right) } ?: 0f
        val verticalCost = abs(centerY - representativeTop(row.map { it.value })) * VERTICAL_COST_WEIGHT
        return RowInsertion(index, leftGap + rightGap + verticalCost)
    }

    private fun overlap(
        leftA: Float,
        rightA: Float,
        leftB: Float,
        rightB: Float,
    ): Float = maxOf(0f, minOf(rightA, rightB) - maxOf(leftA, leftB))
}
