package com.chenyubang.ocr

/**
 * 把识别行切成「题干 + 选项」：以 A–D 选项标记起头的行为分界，标记前的行归题干，
 * 标记后的无标记行并入上一个选项（长选项折行）。带坐标时按 x 列区分折行与另一列的新选项。
 * 标记全部漏识时，仅当末四行短且无句末标点才回填 A–D，并置 [Classification.guessed] 供 P19 提示复核。
 * 只认结构、不改字。
 */
internal object OcrLineClassifier {
    private val OPTION_MARKER = Regex("^\\s*([A-Da-dＡ-Ｄａ-ｄ])\\s*[．.、:：,，)）]\\s*")

    // OCR 常把「A．心中有数」的点漏识为「A心中有数」。仅当行首字母后直接跟中文时补分隔符；
    // 且严格+宽松标记能凑齐 A/B/C/D 时才启用，避免正文英文误判。
    private val LOOSE_MARKER = Regex("^\\s*([A-Da-dＡ-Ｄａ-ｄ])\\s*(?=\\p{IsHan})")

    // 双列版式会被 OCR 并成一行（如「A．异曲同工B、同气连枝」），需按行内标记切开。
    // 仅认「字母 + 分隔符」的严格标记，避免把选项正文里的英文字母误当选项。
    private val INLINE_MARKER = Regex("([A-Da-dＡ-Ｄａ-ｄ])\\s*[．.、:：,，)）]")
    private val SENTENCE_END = Regex("[。！？；;!?…]\\s*$")
    private const val MAX_GUESSED_OPTION_LENGTH = 12
    private const val MIN_PAIR_ROW_SIZE = 2
    private const val STEM_KEY = "stem"
    private const val BLANK_PLACEHOLDER = "____"
    private val OPTION_KEYS = listOf("A", "B", "C", "D")
    private val STEM_ORDER =
        compareBy<StemPiece>({ checkNotNull(it.segment.box).top }, { checkNotNull(it.segment.box).left })

    data class Classification(
        val stem: String,
        val options: Map<String, String>,
        val guessed: Boolean = false,
        /** 字段→检测框（upscale 图尺度），一字段跨多行取并集。 */
        val fieldBoxes: Map<String, OcrDetPostProcess.Box> = emptyMap(),
    )

    private data class Segment(
        val text: String,
        val column: Int,
        val row: Int = 0,
        val box: OcrDetPostProcess.Box? = null,
    )

    private data class StemPiece(val segment: Segment, val text: String)

    /** 兼容纯文本调用（无坐标）：不做跨列纠正。 */
    fun classify(lines: List<String>): Pair<String, Map<String, String>> =
        classifyDetailed(lines).let { it.stem to it.options }

    fun classifyDetailed(lines: List<String>): Classification =
        classifySegments(lines.map { Segment(it.trim(), 0) }.filter { it.text.isNotEmpty() })

    /** 带检测框的分类：同一行按 x 列切段，无标记段与上一有标记段不同列时视为新选项。 */
    fun classifyWithBoxes(
        lines: List<OcrLineGrouper.Line>,
        blankBoxes: List<OcrDetPostProcess.Box> = emptyList(),
    ): Classification {
        val segments =
            OcrLineGrouper.groupRows(lines).flatMapIndexed { rowIndex, row ->
                OcrLineGrouper.splitByColumn(row).mapNotNull { segment ->
                    segment.text.trim().takeIf { it.isNotEmpty() }
                        ?.let { Segment(it, segment.column, rowIndex, segment.line.box) }
                }
            }
        return classifySegments(segments, blankBoxes)
    }

    private fun classifySegments(
        segments: List<Segment>,
        blankBoxes: List<OcrDetPostProcess.Box> = emptyList(),
    ): Classification {
        // 先补回漏识的分隔符，后续配对与标记统计都基于补点后的段，避免宽松标记被当成无标记。
        val normalized = normalizeLooseMarkers(segments)
        // 双空题第二空整行漏识标记时，行配对优先于 hasFullMarkers 的默认归当前选项逻辑。
        val pairedKeys = rowPairKeys(normalized)
        // 标记齐全＝每个标记自带一行，行内其余段是该选项的多列内容（填空题一列一空）。
        // 标记不全＝有标记漏识，才用行内列号把右列段补成新选项。
        val markedCount =
            normalized
                .map { segment ->
                    val marker = OPTION_MARKER.find(segment.text)
                    if (marker == null) {
                        0
                    } else {
                        1 + INLINE_MARKER.findAll(segment.text.substring(marker.range.last + 1)).count()
                    }
                }
                .sum()
        val hasFullMarkers = markedCount >= OPTION_KEYS.size
        val acc = Accumulator()
        normalized.forEachIndexed { index, segment ->
            acc.accept(segment, OPTION_MARKER.find(segment.text), pairedKeys[index], hasFullMarkers)
        }
        if (acc.options.isEmpty() && normalized.size > OPTION_KEYS.size) {
            val tail = normalized.takeLast(OPTION_KEYS.size)
            if (tail.all { it.text.length <= MAX_GUESSED_OPTION_LENGTH && !SENTENCE_END.containsMatchIn(it.text) }) {
                val stemParts = normalized.dropLast(OPTION_KEYS.size)
                val fallbackStem = buildStem(stemParts.map { StemPiece(it, it.text) }, blankBoxes)
                val guessedBoxes = LinkedHashMap<String, OcrDetPostProcess.Box>()
                stemParts.forEach { mergeBox(guessedBoxes, STEM_KEY, it.box) }
                OPTION_KEYS.zip(tail).forEach { (key, part) -> mergeBox(guessedBoxes, key, part.box) }
                return Classification(
                    fallbackStem,
                    OPTION_KEYS.zip(tail.map { it.text }).toMap(),
                    guessed = true,
                    fieldBoxes = guessedBoxes,
                )
            }
        }
        return Classification(
            buildStem(acc.stemPieces, blankBoxes),
            acc.options.toSortedMap(),
            fieldBoxes = acc.boxes,
        )
    }

    /**
     * 题干按检测框 (top, left) 连续拼接：跨断词行不插换行/空格。无坐标时保留逐行拼接。
     * 丢弃框中心 y 落在两段题干的竖直范围内，且左边缘位于前段右边缘之后时插 ____；无 det 信号不猜。
     */
    private fun buildStem(
        pieces: List<StemPiece>,
        blankBoxes: List<OcrDetPostProcess.Box>,
    ): String {
        if (pieces.isEmpty()) return ""
        val geometric = pieces.all { it.segment.box != null }
        val sorted = if (geometric) pieces.sortedWith(STEM_ORDER) else pieces
        val texts = sorted.map { it.text }.toMutableList()
        if (geometric && blankBoxes.isNotEmpty()) {
            blankBoxes
                .mapNotNull { blank ->
                    val centerY = (blank.top + blank.bottom) / 2f
                    val next =
                        sorted.indexOfFirst { piece ->
                            val box = checkNotNull(piece.segment.box)
                            box.top <= centerY && centerY <= box.bottom && box.left > blank.left
                        }
                    val previousBox = sorted.getOrNull(next - 1)?.segment?.box
                    next.takeIf { next > 0 && previousBox != null && previousBox.right <= blank.left }
                }
                .distinct()
                .sortedDescending()
                .forEach { texts.add(it, BLANK_PLACEHOLDER) }
        }
        return texts.joinToString(separator = if (geometric) "" else "\n")
    }

    /** 逐段归层：同时维护文本与字段框并集，避免映射与文本走两条不同路径。 */
    private class Accumulator {
        val stemPieces = ArrayList<StemPiece>()
        val options = LinkedHashMap<String, String>()
        val boxes = LinkedHashMap<String, OcrDetPostProcess.Box>()
        var current: String? = null
        private var currentColumn = 0
        private val lastSegments = HashMap<String, Segment>()

        fun accept(
            segment: Segment,
            marker: MatchResult?,
            pairedKey: String?,
            hasFullMarkers: Boolean,
        ) {
            val line = segment.text
            if (marker != null) {
                val key = normalizeMarker(marker.groupValues[1])
                val body = line.substring(marker.range.last + 1).trim()
                val (split, lastKey) = splitInline(body, key)
                options.putAll(split)
                // 行内标记切开的多字段共用这一行的检测框（框本身就是整行）。
                split.keys.forEach { mergeBox(boxes, it, segment.box) }
                lastSegments[lastKey] = segment
                current = lastKey
                currentColumn = segment.column
            } else if (pairedKey != null) {
                appendToCurrent(options, pairedKey, segment, lastSegments[pairedKey], lastSegments)
                mergeBox(boxes, pairedKey, segment.box)
            } else if (current == null) {
                stemPieces.add(StemPiece(segment, line))
                mergeBox(boxes, STEM_KEY, segment.box)
            } else {
                val activeKey = checkNotNull(current)
                val nextKey =
                    if (!hasFullMarkers && segment.column != currentColumn) {
                        OPTION_KEYS.firstOrNull { it !in options }
                    } else {
                        null
                    }
                if (nextKey != null) {
                    options[nextKey] = line
                    lastSegments[nextKey] = segment
                    mergeBox(boxes, nextKey, segment.box)
                    current = nextKey
                    currentColumn = segment.column
                } else {
                    appendToCurrent(options, activeKey, segment, lastSegments[activeKey], lastSegments)
                    mergeBox(boxes, activeKey, segment.box)
                }
            }
        }
    }

    /** 同字段跨多行/多列时取各段检测框并集。 */
    private fun mergeBox(
        target: MutableMap<String, OcrDetPostProcess.Box>,
        key: String,
        box: OcrDetPostProcess.Box?,
    ) {
        if (box == null) return
        val existing = target[key]
        target[key] =
            if (existing == null) {
                box
            } else {
                OcrDetPostProcess.Box(
                    left = minOf(existing.left, box.left),
                    top = minOf(existing.top, box.top),
                    right = maxOf(existing.right, box.right),
                    bottom = maxOf(existing.bottom, box.bottom),
                    score = maxOf(existing.score, box.score),
                )
            }
    }

    /**
     * OCR 漏识「A．」的点时补回分隔符。仅当严格标记 + 宽松标记能凑齐全部 A/B/C/D，
     * 且确实存在宽松标记时才启用——避免正文里的单个英文字母被误判为选项。
     */
    private fun normalizeLooseMarkers(segments: List<Segment>): List<Segment> {
        val strictKeys =
            segments
                .mapNotNull { segment -> OPTION_MARKER.find(segment.text)?.groupValues?.get(1) }
                .map { normalizeMarker(it) }
                .toSet()
        val looseKeys =
            segments
                .mapNotNull { segment -> LOOSE_MARKER.find(segment.text)?.groupValues?.get(1) }
                .map { normalizeMarker(it) }
                .toSet()
        val shouldNormalize = looseKeys.isNotEmpty() && (strictKeys + looseKeys).size >= OPTION_KEYS.size
        return if (!shouldNormalize) {
            segments
        } else {
            segments.map { segment ->
                val hit = LOOSE_MARKER.find(segment.text)
                if (hit == null || OPTION_MARKER.find(segment.text) != null) {
                    segment
                } else {
                    val key = normalizeMarker(hit.groupValues[1])
                    val body = segment.text.substring(hit.range.last + 1)
                    segment.copy(text = "$key．$body")
                }
            }
        }
    }

    /**
     * 行配对回填：填空题双空版式里，标记齐全行之下另起一行按相同列序列出各选项第二空，
     * 这些段的标记全部漏识（如「理想」「便捷」）。此时按 x 顺序把下行各段配对到上行标记 key，
     * 避免全部并入末选项。仅在两行都是纯标记/纯无标记、段数相等且至少两段时启用。
     */
    private fun rowPairKeys(segments: List<Segment>): Map<Int, String> {
        if (segments.size < MIN_PAIR_ROW_SIZE * 2) return emptyMap()
        val indexed = segments.withIndex().toList()
        val byRow = indexed.groupBy { it.value.row }
        val rows = byRow.keys.sorted()
        val result = HashMap<Int, String>()
        for (rowIndex in 0 until rows.size - 1) {
            val upper = byRow.getValue(rows[rowIndex])
            val lower = byRow.getValue(rows[rowIndex + 1])
            val keys =
                upper.map { OPTION_MARKER.find(it.value.text)?.let { hit -> normalizeMarker(hit.groupValues[1]) } }
            val canPair =
                upper.size == lower.size &&
                    upper.size >= MIN_PAIR_ROW_SIZE &&
                    keys.all { it != null } &&
                    keys.toSet().size == keys.size &&
                    lower.all { OPTION_MARKER.find(it.value.text) == null }
            if (canPair) {
                val optionKeys = keys.map { checkNotNull(it) }
                lower.forEachIndexed { column, entry -> result[entry.index] = optionKeys[column] }
            }
        }
        return result
    }

    /** 同字段跨段拼接：同一行内 det 框有词间隙时补空格；跨行折行与列间隙保持原拼接。 */
    private fun appendToCurrent(
        options: MutableMap<String, String>,
        key: String,
        segment: Segment,
        previousSegment: Segment?,
        lastSegments: MutableMap<String, Segment>,
    ) {
        val previous = options.getValue(key)
        val wordGap =
            previousSegment?.box?.let { previousBox ->
                segment.box?.let { currentBox ->
                    previousSegment.row == segment.row && OcrLineGrouper.hasWordGap(previousBox, currentBox)
                }
            } ?: false
        options[key] =
            if (previous.isEmpty()) segment.text else previous + (if (wordGap) " " else "") + segment.text
        lastSegments[key] = segment
    }

    /** 把双列并成一行的选项正文按行内标记切开；只切结构不改字。返回切出的分段与最后一个选项 key。 */
    private fun splitInline(
        body: String,
        key: String,
    ): Pair<Map<String, String>, String> {
        val inline = INLINE_MARKER.findAll(body).toList()
        if (inline.size <= 1 && (inline.isEmpty() || inline.first().range.first == 0)) {
            return mapOf(key to body) to key
        }
        val parts = LinkedHashMap<String, String>()
        var cursor = 0
        var activeKey = key
        for (hit in inline) {
            val segment = body.substring(cursor, hit.range.first).trim()
            if (segment.isNotEmpty() || cursor == 0) parts[activeKey] = segment
            activeKey = normalizeMarker(hit.groupValues[1])
            cursor = hit.range.last + 1
        }
        val tail = body.substring(cursor).trim()
        if (tail.isNotEmpty()) parts[activeKey] = tail
        return parts to activeKey
    }
}

private fun normalizeMarker(value: String): String {
    val upper = value.uppercase()
    return when (upper) {
        "Ａ" -> "A"
        "Ｂ" -> "B"
        "Ｃ" -> "C"
        "Ｄ" -> "D"
        else -> upper
    }
}
