package com.chenyubang.feature.me

import com.chenyubang.core.data.ExamScopeSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/** T-P01-01：「进入＝保存当前勾选」，「跳过＝不改默认」，两者结果可区分。 */
@OptIn(ExperimentalCoroutinesApi::class)
class P14ExamScopeEnterSkipTest {
    private val initial =
        ExamScopeSelection(
            national = true,
            provincial = true,
            institution = true,
            provinces = setOf("北京"),
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `进入保存当前勾选`() =
        runBlocking {
            val saved = mutableListOf<Pair<ExamScopeSelection, Boolean>>()
            val model = P14ExamScopeViewModel(ExamScopeSaver { scope, complete -> saved += scope to complete })
            model.reset(initial, listOf("北京", "广东"))
            model.toggleType(ExamScopeType.National)
            var returned: ExamScopeSelection? = null
            model.save(complete = true, onSaved = { returned = it })
            yield()

            assertFalse(saved.single().first.national)
            assertEquals(true, saved.single().second)
            assertEquals(saved.single().first, returned)
        }

    @Test
    fun `跳过沿用进入时的默认范围`() =
        runBlocking {
            val saved = mutableListOf<Pair<ExamScopeSelection, Boolean>>()
            val model = P14ExamScopeViewModel(ExamScopeSaver { scope, complete -> saved += scope to complete })
            model.reset(initial, listOf("北京", "广东"))
            model.toggleType(ExamScopeType.National)
            model.toggleProvince("广东")
            var returned: ExamScopeSelection? = null
            model.skip(onSaved = { returned = it })
            yield()

            assertEquals(initial, saved.single().first)
            assertEquals(true, saved.single().second)
            assertEquals(initial, returned)
        }
}
