package com.chenyubang.feature.me

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenyubang.core.data.MistakeEntity
import com.chenyubang.core.data.UserExampleWithIdioms
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** P26 行尾标记：同一录入题有多条错题时取最新一条（createdAt DESC, id DESC）。 */
data class P26MistakeMark(
    val state: String,
    val tagNames: List<String>,
)

/** P26 一行录入题：题干截断与时间由页面渲染，此处只做只读映射。 */
data class P26UserExampleRow(
    val id: String,
    val stem: String,
    val recordedAt: String,
    val idioms: List<String>,
    val mistake: P26MistakeMark?,
)

data class P26UserExampleLibraryUiState(
    val rows: List<P26UserExampleRow> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false,
)

/** P26「我的题库」：订阅全量录入题 Flow，保持查询给出的时间倒序，不写库、不做筛选。 */
class P26UserExampleLibraryViewModel(
    private val loadExamples: () -> Flow<List<UserExampleWithIdioms>>,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    private val _state = MutableStateFlow(P26UserExampleLibraryUiState())
    val state: StateFlow<P26UserExampleLibraryUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun load() {
        job?.cancel()
        _state.value = P26UserExampleLibraryUiState()
        job =
            viewModelScope.launch {
                try {
                    loadExamples().collect { rows ->
                        _state.value =
                            P26UserExampleLibraryUiState(
                                rows = rows.map { it.toView(zone) },
                                loading = false,
                            )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    _state.value = _state.value.copy(loading = false, failed = true)
                }
            }
    }
}

/** @Relation 无序且合并导入可能带多条错题，展示取时间最新、同刻 id 最大者。 */
internal fun p26LatestMark(mistakes: List<MistakeEntity>): MistakeEntity? =
    mistakes.maxWithOrNull(compareBy({ it.createdAt }, { it.id }))

/** ISO-8601 →「2026-11-14 录入」；空、非法值回退原串，与 P08/P09 展示口径一致。 */
internal fun formatP26RecordedAt(
    iso: String,
    zone: ZoneId = ZoneId.systemDefault(),
): String =
    try {
        val date = Instant.parse(iso).atZone(zone).toLocalDate()
        "%04d-%02d-%02d 录入".format(date.year, date.monthValue, date.dayOfMonth)
    } catch (_: DateTimeParseException) {
        iso
    }

private fun UserExampleWithIdioms.toView(zone: ZoneId): P26UserExampleRow {
    val mark = p26LatestMark(mistakes)
    return P26UserExampleRow(
        id = userExample.id,
        stem = userExample.stem.trim(),
        recordedAt = formatP26RecordedAt(userExample.createdAt, zone),
        idioms = idioms.map { it.word },
        mistake = mark?.let { P26MistakeMark(state = it.state, tagNames = it.tagNames) },
    )
}
