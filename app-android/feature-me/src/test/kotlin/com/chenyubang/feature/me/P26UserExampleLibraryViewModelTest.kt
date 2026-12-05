package com.chenyubang.feature.me

import com.chenyubang.core.data.IdiomEntity
import com.chenyubang.core.data.MistakeEntity
import com.chenyubang.core.data.UserExampleEntity
import com.chenyubang.core.data.UserExampleWithIdioms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.ZoneId

/** P26 状态映射：保留查询顺序、一题多归属、最新错题标记与未标错空标记。 */
@OptIn(ExperimentalCoroutinesApi::class)
class P26UserExampleLibraryViewModelTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun mapsAllExamplesInQueryOrderWithIdiomsAndMarks() =
        runBlocking {
            val model =
                P26UserExampleLibraryViewModel(
                    loadExamples = { flowOf(listOf(marked(), unmarked())) },
                    zone = ZoneId.of("UTC"),
                )
            model.load()
            val state = model.state.value
            assertFalse(state.loading)
            assertFalse(state.failed)
            assertEquals(listOf("ue-marked", "ue-plain"), state.rows.map { it.id })
            assertEquals(listOf("2026-11-14 录入", "2026-10-28 录入"), state.rows.map { it.recordedAt })
            assertEquals(listOf("按部就班", "别出心裁"), state.rows.first().idioms)
            assertEquals(P26MistakeMark("待复习", listOf("望文生义")), state.rows.first().mistake)
            assertNull(state.rows.last().mistake)
        }

    @Test
    fun keepsLatestMistakeMarkWhenSeveralExist() =
        runBlocking {
            val older =
                mistake("m-old", "2026-11-14T09:20:00Z", "已掌握", emptyList())
            val latest =
                mistake("m-new", "2026-11-15T09:20:00Z", "待复习", listOf("对象误用"))
            val row = marked().copy(mistakes = listOf(older, latest))
            val model =
                P26UserExampleLibraryViewModel(loadExamples = { flowOf(listOf(row)) }, zone = ZoneId.of("UTC"))
            model.load()
            assertEquals(P26MistakeMark("待复习", listOf("对象误用")), model.state.value.rows.single().mistake)
        }

    @Test
    fun emptyFlowShowsEmptyStateWithoutError() =
        runBlocking {
            val model = P26UserExampleLibraryViewModel(loadExamples = { flowOf(emptyList()) })
            model.load()
            assertEquals(P26UserExampleLibraryUiState(loading = false), model.state.value)
        }

    private fun marked() =
        UserExampleWithIdioms(
            userExample =
                UserExampleEntity(
                    id = "ue-marked",
                    stem = "  填入最恰当的一项。  ",
                    createdAt = "2026-11-14T09:20:00Z",
                    isMistake = true,
                ),
            idioms = listOf(idiom("按部就班"), idiom("别出心裁")),
            mistakes = listOf(mistake("m-1", "2026-11-14T09:20:00Z", "待复习", listOf("望文生义"))),
        )

    private fun unmarked() =
        UserExampleWithIdioms(
            userExample =
                UserExampleEntity(
                    id = "ue-plain",
                    stem = "下面句子中加点成语使用不正确的是。",
                    createdAt = "2026-10-28T08:00:00Z",
                ),
            idioms = listOf(idiom("墨守成规")),
            mistakes = emptyList(),
        )

    private fun idiom(word: String) =
        IdiomEntity(
            id = "idiom-$word",
            word = word,
            pinyin = "test",
            initials = "t",
            sense = "测试释义。",
            color = "emerald",
            frequency = 5,
        )

    private fun mistake(
        id: String,
        createdAt: String,
        state: String,
        tags: List<String>,
    ) = MistakeEntity(
        id = id,
        userExampleId = "ue-marked",
        stem = "题干",
        optionA = "A",
        optionB = "B",
        optionC = "C",
        optionD = "D",
        tagNames = tags,
        state = state,
        createdAt = createdAt,
    )
}
