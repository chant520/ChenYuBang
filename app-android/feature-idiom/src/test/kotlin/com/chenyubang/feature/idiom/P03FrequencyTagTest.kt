package com.chenyubang.feature.idiom

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-P03-03：默认「按考试范围」隐藏「考频 N」，仅「按考频」视图显示。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h812dp-xhdpi")
class P03FrequencyTagTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val items = listOf(LibraryIdiom("i-1", "按部就班", "àn bù jiù bān", "ABJB", 5))

    private fun render(dimension: LibraryDimension) {
        composeTestRule.setContent {
            P03LibraryContent(
                state =
                    P03LibraryUiState(
                        dimension = dimension,
                        page = LibraryBrowse.page(items, dimension, null),
                        loading = false,
                    ),
            )
        }
    }

    @Test
    fun onlyFrequencyDimensionOptsIn() {
        org.junit.Assert.assertFalse(LibraryDimension.Scope.showsFrequencyTag)
        org.junit.Assert.assertFalse(LibraryDimension.Initial.showsFrequencyTag)
        org.junit.Assert.assertTrue(LibraryDimension.Frequency.showsFrequencyTag)
    }

    @Test
    fun defaultDimensionHidesFrequencyTag() {
        render(LibraryDimension.Scope)
        composeTestRule.onAllNodesWithText("按部就班")[0].assertIsDisplayed()
        composeTestRule.onAllNodesWithText("考频 5").assertCountEquals(0)
    }

    @Test
    fun initialDimensionHidesFrequencyTag() {
        render(LibraryDimension.Initial)
        composeTestRule.onAllNodesWithText("考频 5").assertCountEquals(0)
    }

    @Test
    fun frequencyDimensionShowsFrequencyTag() {
        render(LibraryDimension.Frequency)
        composeTestRule.onAllNodesWithText("考频 5")[0].assertIsDisplayed()
    }
}
