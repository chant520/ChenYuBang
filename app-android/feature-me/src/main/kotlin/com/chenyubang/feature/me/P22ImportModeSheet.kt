package com.chenyubang.feature.me

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import com.chenyubang.core.data.ImportMode
import com.chenyubang.core.ui.CBadge
import com.chenyubang.core.ui.CBadgeKind
import com.chenyubang.core.ui.CButton
import com.chenyubang.core.ui.CButtonVariant
import com.chenyubang.core.ui.CCard
import com.chenyubang.core.ui.COverlay
import com.chenyubang.core.ui.CTag
import com.chenyubang.core.ui.tokens.Tokens

/**
 * P22 备份恢复方式（底部 sheet，路由 sheet/import-mode）。两卡为可点 CTA；覆盖追加二次确认。
 * C05 已拍板按备份恢复口径：确认文案列数据范围与自动留底，不编造题库条目数（用户拍板 2026-11-28）。
 */
@Composable
fun P22ImportModeSheet(
    vm: P15BackupViewModel,
    onFinished: (Boolean) -> Unit,
) {
    P22ImportModeSheetContent(
        onConfirm = { vm.confirmImport(it, onFinished) },
        onCancel = {
            vm.discardImport()
            onFinished(false)
        },
    )
}

/** 可测性最小重构：Sheet 主体改由回调注入，二次确认是本页内状态，不新建跨页机制。 */
@Composable
internal fun P22ImportModeSheetContent(
    initialConfirmOverwrite: Boolean = false,
    onConfirm: (ImportMode) -> Unit = {},
    onCancel: () -> Unit = {},
) {
    val colors = if (isSystemInDarkTheme()) Tokens.Dark else Tokens.Light
    var confirmOverwrite by rememberSaveable { mutableStateOf(initialConfirmOverwrite) }

    if (confirmOverwrite) {
        COverlay(title = "确认覆盖恢复", centered = true, onCancel = { confirmOverwrite = false }) {
            Text(
                text = P22_OVERWRITE_CONFIRM,
                color = colors.text2,
                fontSize = Tokens.FontRole.body.sp,
            )
            CButton(
                text = "确认覆盖恢复",
                onClick = {
                    confirmOverwrite = false
                    onConfirm(ImportMode.OVERWRITE)
                },
                variant = CButtonVariant.DangerFilled,
            )
            CButton(text = "取消", onClick = { confirmOverwrite = false }, variant = CButtonVariant.Ghost)
        }
        return
    }

    COverlay(
        title = "读入这份备份，用哪种方式",
        centered = false,
        onCancel = onCancel,
    ) {
        Text(
            text = "两种方式结果不同，选之前看清楚。",
            color = colors.text2,
            fontSize = Tokens.FontRole.supporting.sp,
            lineHeight = (Tokens.FontRole.supporting * DESC_LINE_HEIGHT).sp,
        )

        ModeCards(
            colors = colors,
            onOverwrite = { confirmOverwrite = true },
            onMerge = { onConfirm(ImportMode.MERGE) },
        )

        CButton(
            text = "取消",
            onClick = onCancel,
            variant = CButtonVariant.Ghost,
        )
    }
}

/** 覆盖/合并两卡：可点 CTA + 徽标 + 真实语义说明，与 iOS modeCards 结构对齐。 */
@Composable
private fun ModeCards(
    colors: Tokens.ColorSet,
    onOverwrite: () -> Unit,
    onMerge: () -> Unit,
) {
    CCard(soft = true) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("用覆盖方式恢复", color = colors.text, fontSize = Tokens.Font.n13.sp)
            CBadge("会丢现有数据", CBadgeKind.Error)
        }
        Text(
            text = "用备份文件替换本机现有记录。本机现在的错题、录入题、收藏、学习状态都会被清掉，之后无法找回。",
            color = colors.text2,
            fontSize = Tokens.Font.n13.sp,
        )
        CButton("用覆盖方式恢复", onOverwrite, Modifier.fillMaxWidth())
    }
    CCard(soft = true) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("用合并方式恢复", color = colors.text, fontSize = Tokens.Font.n13.sp)
            CTag("保留本机")
        }
        Text(
            text = "把文件里的记录并入本机，同一道题以本机记录为准，重复的不会叠加。",
            color = colors.text2,
            fontSize = Tokens.Font.n13.sp,
        )
        CButton("用合并方式恢复", onMerge, Modifier.fillMaxWidth())
    }
}

/** C05 逐字口径（与 iOS BackupScreen.replaceConfirmText 对齐）：列数据范围与自动留底，不编造题库条目数。 */
private const val P22_OVERWRITE_CONFIRM = "将替换本机错题、录入题、收藏、学习状态。导入前会自动留底，可从留底备份恢复。"

private const val DESC_LINE_HEIGHT = 1.7f
