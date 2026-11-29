package com.chenyubang.core.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/// 最近中心命中映射：20dp 行高 / 1dp 间距，首行中心 y=10。
@RunWith(RobolectricTestRunner::class)
class CLetterIndexHitTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun nearestCenterMapping() {
        assertEquals(0, letterIndexForOffset(0f, 4))
        assertEquals(0, letterIndexForOffset(10f, 4))
        assertEquals(0, letterIndexForOffset(20f, 4))
        assertEquals(1, letterIndexForOffset(31f, 4))
        assertEquals(1, letterIndexForOffset(41f, 4))
        assertEquals(2, letterIndexForOffset(52f, 4))
        assertEquals(3, letterIndexForOffset(73f, 4))
        assertEquals(3, letterIndexForOffset(999f, 4))
        assertEquals(0, letterIndexForOffset(-999f, 4))
        assertEquals(-1, letterIndexForOffset(30f, 0))
    }

    @Test
    fun accessibilityClickSelectsLetter() {
        val selected = mutableListOf<String>()
        composeTestRule.setContent {
            CLetterIndex(letters = listOf("A", "B", "C"), selected = null, onSelect = { selected.add(it) })
        }
        composeTestRule.onNodeWithContentDescription("首字母 B").performClick()
        assertEquals(listOf("B"), selected)
    }
}
