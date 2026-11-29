package com.chenyubang.feature.capture

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.chenyubang.core.ui.tokens.Tokens
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-P20-02：未勾「做错」两栏标「选填」，勾选后展开为「必填」；默认态无预填。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h812dp-xhdpi")
class P20OptionalFieldsTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun render(isMistake: Boolean) {
        composeTestRule.setContent {
            FormFieldsCard(
                state = P20CaptureState(form = P20FormState(isMistake = isMistake)),
                actions = P20CaptureActions(),
                colors = Tokens.Light,
            )
        }
    }

    @Test
    fun uncheckedMarksOptionalAndKeepsEmpty() {
        render(isMistake = false)
        composeTestRule.onAllNodesWithText("我的答案（选填）")[0].assertIsDisplayed()
        composeTestRule.onAllNodesWithText("我的错因（选填）")[0].assertIsDisplayed()
        composeTestRule.onAllNodesWithText("我的答案（必填）").assertCountEquals(0)
        composeTestRule.onAllNodesWithText("我的错因（必填）").assertCountEquals(0)
    }

    @Test
    fun checkedExpandsToRequired() {
        render(isMistake = true)
        composeTestRule.onAllNodesWithText("我的答案（必填）")[0].assertIsDisplayed()
        composeTestRule.onAllNodesWithText("我的错因（必填）")[0].assertIsDisplayed()
        composeTestRule.onAllNodesWithText("我的答案（选填）").assertCountEquals(0)
    }
}
