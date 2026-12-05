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
        if (geometric && blankBoxes.isNotEmpty()) {
            insertionIndices(sorted, blankBoxes)
                .sortedDescending()
                .forEach { texts.add(it, BLANK_PLACEHOLDER) }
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
        dedupeBlankBoxes(blankBoxes)
            .mapNotNull { blank -> insertionIndex(sorted, blank) }
            .distinct()

    /** 同一填空位可能既来自 det 丢弃框又来自像素检测；重叠框只保留一个插入点。 */
    private fun dedupeBlankBoxes(boxes: List<OcrDetPostProcess.Box>): List<OcrDetPostProcess.Box> {
        val kept = ArrayList<OcrDetPostProcess.Box>()
        boxes.sortedWith(compareBy({ it.top }, { it.left })).forEach { box ->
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
        val rows = sorted.withIndex().toList().groupBy { it.value.row }
        val row =
            rows.values
                .filter { group ->
                    group.any { (_, piece) ->
                        val box = checkNotNull(piece.box)
                        val padding = maxOf(BLANK_ROW_PADDING, box.height * BLANK_ROW_PADDING_RATIO)
                        centerY >= box.top - padding && centerY <= box.bottom + padding
                    }
                }
                .minByOrNull { group -> abs(centerY - representativeTop(group.map { it.value })) }
                .orEmpty()
                .sortedBy { (_, piece) -> checkNotNull(piece.box).left }
        val tolerance =
            maxOf(BLANK_EDGE_TOLERANCE, blank.height, blank.width * BLANK_WIDTH_TOLERANCE_RATIO)
        val previous =
            row.lastOrNull { (_, piece) -> checkNotNull(piece.box).right <= blank.left + tolerance }
        val next =
            previous?.let { before ->
                row.firstOrNull { (index, piece) ->
                    index > before.index && checkNotNull(piece.box).left >= blank.right - tolerance
                }
            }
        val rowLast = row.lastOrNull()
        return when {
            previous == null || rowLast == null -> null
            next != null -> previous.index + 1
            previous.index == rowLast.index -> previous.index + 1
            else -> null
        }
    }

    private fun overlap(
        leftA: Float,
        rightA: Float,
        leftB: Float,
        rightB: Float,
    ): Float = maxOf(0f, minOf(rightA, rightB) - maxOf(leftA, leftB))
}
