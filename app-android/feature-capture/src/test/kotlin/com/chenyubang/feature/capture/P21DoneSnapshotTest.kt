package com.chenyubang.feature.capture

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.chenyubang.core.ui.ChenYuBangTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** P21 保存成功快照（规范 §11.1）：单归属 / 多归属各浅深两态，新增基线不覆盖旧图。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h812dp-xhdpi")
class P21DoneSnapshotTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun capture(
        night: Boolean,
        multi: Boolean,
        isMistake: Boolean = true,
    ) {
        composeTestRule.setContent {
            val base = LocalConfiguration.current
            val nightBits = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            val config = Configuration(base)
            config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightBits
            CompositionLocalProvider(LocalConfiguration provides config) {
                ChenYuBangTheme(darkTheme = night) {
                    P21DoneScreen(
                        idioms = if (multi) MULTI else SINGLE,
                        isMistake = isMistake,
                        onOpenIdiom = {},
                        onOpenMistakes = {},
                        onContinue = {},
                    )
                }
            }
        }
        composeTestRule.onRoot().captureRoboImage()
    }

    /** C09：多归属只显首条 + N，未标错整行不渲染「去错题本」。 */
    @Test
    fun multiAttributionShowsFirstAndCountAndMistakeButtonForMistake() {
        composeTestRule.setContent {
            P21DoneScreen(
                idioms = MULTI,
                isMistake = true,
                onOpenIdiom = {},
                onOpenMistakes = {},
                onContinue = {},
            )
        }
        composeTestRule.onNodeWithText("归到了 别出心裁 等 3 个成语下").assertIsDisplayed()
        composeTestRule.onNodeWithText("去错题本").assertIsDisplayed()
    }

    @Test
    fun multiAttributionHidesMistakeButtonWhenNotMistake() {
        composeTestRule.setContent {
            P21DoneScreen(
                idioms = MULTI,
                isMistake = false,
                onOpenIdiom = {},
                onOpenMistakes = {},
                onContinue = {},
            )
        }
        composeTestRule.onNodeWithText("归到了 别出心裁 等 3 个成语下").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("去错题本").assertCountEquals(0)
    }

    /** 文案断言：归属轻提示逐字按 2026-11-29 拍板口径。 */
    @Test
    fun ownershipHintCopyMatchesApprovedWording() {
        composeTestRule.setContent {
            P21DoneScreen(
                idioms = SINGLE,
                isMistake = true,
                onOpenIdiom = {},
                onOpenMistakes = {},
                onContinue = {},
            )
        }
        composeTestRule.onNodeWithText("在成语详情里可随时增删这道题的归属").assertIsDisplayed()
    }

    @Test
    fun singleAttributionLight() = capture(night = false, multi = false)

    @Test
    fun singleAttributionDark() = capture(night = true, multi = false)

    @Test
    fun multiAttributionLight() = capture(night = false, multi = true)

    @Test
    fun multiAttributionDark() = capture(night = true, multi = true)

    /** C09：未标错题隐藏「去错题本」，新增基线不覆盖旧图。 */
    @Test
    fun unmarkedSingleLight() = capture(night = false, multi = false, isMistake = false)

    @Test
    fun unmarkedSingleDark() = capture(night = true, multi = false, isMistake = false)

    @Test
    fun unmarkedMultiLight() = capture(night = false, multi = true, isMistake = false)

    @Test
    fun unmarkedMultiDark() = capture(night = true, multi = true, isMistake = false)

    private companion object {
        val SINGLE = listOf(IdiomRef("id-anbu", "按部就班"))
        val MULTI =
            listOf(
                IdiomRef("id-biechu", "别出心裁"),
                IdiomRef("id-moshou", "墨守成规"),
                IdiomRef("id-anbu", "按部就班"),
            )
    }
}
