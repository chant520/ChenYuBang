package com.chenyubang.feature.me

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.chenyubang.core.data.PackFailureCause
import com.chenyubang.core.data.PackVersionState
import com.chenyubang.core.data.PackVersionStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-P16-03：独立失败态屏同标题、两类副句、三条可点退路各有去向。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h812dp-xhdpi")
class P16FailureScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun render(
        cause: PackFailureCause,
        onRetry: () -> Unit = {},
        onBack: () -> Unit = {},
        onOpenLibrary: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            P16PackContent(
                state =
                    PackVersionState(
                        status = PackVersionStatus.RECOVERABLE_FAIL,
                        version = "v1.0.0",
                        failureCause = cause,
                    ),
                onCheck = onRetry,
                onBack = onBack,
                onOpenLibrary = onOpenLibrary,
            )
        }
    }

    @Test
    fun checkFailureSharesTitleAndDistinctSubtitle() {
        render(PackFailureCause.Check)
        composeTestRule.onAllNodesWithText("题库更新失败")[0].assertIsDisplayed()
        composeTestRule.onAllNodesWithText("检查更新时没有连上网络")[0].assertIsDisplayed()
        composeTestRule.onAllNodesWithText("下载中途中断，可重试").assertCountEquals(0)
    }

    @Test
    fun downloadFailureSharesTitleAndDistinctSubtitle() {
        render(PackFailureCause.Download)
        composeTestRule.onAllNodesWithText("题库更新失败")[0].assertIsDisplayed()
        composeTestRule.onAllNodesWithText("下载中途中断，可重试")[0].assertIsDisplayed()
        composeTestRule.onAllNodesWithText("检查更新时没有连上网络").assertCountEquals(0)
    }

    @Test
    fun threeExitsAreClickable() {
        var retries = 0
        var backs = 0
        var libraries = 0
        render(
            PackFailureCause.Check,
            onRetry = { retries++ },
            onBack = { backs++ },
            onOpenLibrary = { libraries++ },
        )
        composeTestRule.onAllNodesWithText("重试")[0].performClick()
        composeTestRule.onAllNodesWithText("查看当前题库")[0].performClick()
        composeTestRule.onAllNodesWithText("返回")[0].performClick()
        assertEquals(1, retries)
        assertEquals(1, libraries)
        assertEquals(1, backs)
    }
}
