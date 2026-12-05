package com.chenyubang.feature.capture

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.chenyubang.core.ui.tokens.Tokens
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** P19 题干框 2–5 行高度内滚动：完整文本保留，超长时显示滚动指示。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h812dp-xhdpi")
class OcrStemScrollUiTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var stemScrollState: ScrollState

    @Test
    fun longStemKeepsFullTextAndShowsScrollIndicator() {
        val stem =
            buildString {
                repeat(8) { append("下列各句中加点成语使用是否恰当：第${it + 1}行，\n") }
                append("最恰当的一项是：")
            }
        setContent(stem)
        composeTestRule.onNodeWithText(stem, substring = true).assertExists()
        composeTestRule.onNodeWithContentDescription("题干可滚动").assertExists()
    }

    @Test
    fun longStemCanScrollToBottomBySwipe() {
        val stem =
            buildString {
                repeat(8) { append("下列各句中加点成语使用是否恰当：第${it + 1}行，\n") }
                append("的一项是：")
            }
        setContent(stem)
        assertTrue(stemScrollState.maxValue > 0)
        repeat(3) {
            composeTestRule.onNodeWithTag(STEM_INPUT_TAG).performTouchInput { swipeUp(durationMillis = 1000) }
            composeTestRule.waitForIdle()
        }
        assertTrue(stemScrollState.value >= stemScrollState.maxValue)
        composeTestRule.onNodeWithText("的一项是：", substring = true).assertExists()
    }

    @Test
    fun shortStemHasNoScrollIndicator() {
        setContent("题干第一行\n题干第二行")
        composeTestRule.onNodeWithContentDescription("题干可滚动").assertDoesNotExist()
    }

    private fun setContent(stem: String) {
        composeTestRule.setContent {
            stemScrollState = rememberScrollState()
            OcrFields(
                draft = OcrDraft(stem = stem, options = List(OcrOptionKeys.size) { "" }),
                colors = Tokens.Light,
                onChange = {},
                onRerun = {},
                onNext = {},
                stemScrollState = stemScrollState,
            )
        }
        composeTestRule.waitForIdle()
    }
}
