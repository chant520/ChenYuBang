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
    private val OPTION_KEYS = listOf("A", "B", "C", "D")

    data class Classification(val stem: String, val options: Map<String, String>, val guessed: Boolean = false)

    private data class Segment(val text: String, val column: Int, val row: Int = 0)

    /** 兼容纯文本调用（无坐标）：不做跨列纠正。 */
    fun classify(lines: List<String>): Pair<String, Map<String, String>> =
        classifyDetailed(lines).let { it.stem to it.options }

    fun classifyDetailed(lines: List<String>): Classification =
        classifySegments(lines.map { Segment(it.trim(), 0) }.filter { it.text.isNotEmpty() })

    /** 带检测框的分类：同一行按 x 列切段，无标记段与上一有标记段不同列时视为新选项。 */
    fun classifyWithBoxes(lines: List<OcrLineGrouper.Line>): Classification {
        val segments =
            OcrLineGrouper.groupRows(lines).flatMapIndexed { rowIndex, row ->
                OcrLineGrouper.splitByColumn(row).mapNotNull { segment ->
                    segment.text.trim().takeIf { it.isNotEmpty() }?.let { Segment(it, segment.column, rowIndex) }
                }
            }
        return classifySegments(segments)
    }

    private fun classifySegments(segments: List<Segment>): Classification {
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
        val stem = StringBuilder()
        val options = LinkedHashMap<String, String>()
        var current: String? = null
        var currentColumn = 0
        for ((index, segment) in normalized.withIndex()) {
            val line = segment.text
            val marker = OPTION_MARKER.find(line)
            val pairedKey = pairedKeys[index]
            if (marker != null) {
                val key = normalizeMarker(marker.groupValues[1])
                val body = line.substring(marker.range.last + 1).trim()
                val (split, lastKey) = splitInline(body, key)
                options.putAll(split)
                current = lastKey
                currentColumn = segment.column
            } else if (pairedKey != null) {
                appendToCurrent(options, pairedKey, line)
            } else if (current == null) {
                if (stem.isNotEmpty()) stem.append('\n')
                stem.append(line)
            } else if (!hasFullMarkers && segment.column != currentColumn) {
                val nextKey = OPTION_KEYS.firstOrNull { it !in options }
                if (nextKey != null) {
                    options[nextKey] = line
                    current = nextKey
                    currentColumn = segment.column
                } else {
                    appendToCurrent(options, current, line)
                }
            } else {
                appendToCurrent(options, current, line)
            }
        }
        if (options.isEmpty() && normalized.size > OPTION_KEYS.size) {
            val tail = normalized.drop(normalized.size - OPTION_KEYS.size).map { it.text }
            if (tail.all { it.length <= MAX_GUESSED_OPTION_LENGTH && !SENTENCE_END.containsMatchIn(it) }) {
                val fallbackStem = normalized.take(normalized.size - OPTION_KEYS.size).joinToString("\n") { it.text }
                return Classification(fallbackStem, OPTION_KEYS.zip(tail).toMap(), guessed = true)
            }
        }
        return Classification(stem.toString().trim(), options.toSortedMap())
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

    private fun appendToCurrent(
        options: MutableMap<String, String>,
        key: String,
        line: String,
    ) {
        val previous = options.getValue(key)
        options[key] = if (previous.isEmpty()) line else previous + line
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
}
