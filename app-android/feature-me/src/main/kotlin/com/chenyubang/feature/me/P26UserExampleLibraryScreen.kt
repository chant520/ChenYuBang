package com.chenyubang.feature.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chenyubang.core.ui.CBar
import com.chenyubang.core.ui.CBarKind
import com.chenyubang.core.ui.CChromeGlyph
import com.chenyubang.core.ui.CChromeIcon
import com.chenyubang.core.ui.CEmptyState
import com.chenyubang.core.ui.CList
import com.chenyubang.core.ui.CSkeletonBlock
import com.chenyubang.core.ui.CTag
import com.chenyubang.core.ui.CTagStyle
import com.chenyubang.core.ui.tokens.Tokens

private const val SKELETON_ROWS = 3
private const val STEM_MAX_LINES = 2

/**
 * P26「我的题库」主体：顶部返回与页名由 RouteHeader 统一提供，这里只渲染全量录入题。
 * 本版不做搜索 / 筛选 / 批量管理，也不设拍照入口。
 */
@Composable
fun P26UserExampleLibraryContent(
    state: P26UserExampleLibraryUiState,
    onOpenExample: (String) -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val colors = if (isSystemInDarkTheme()) Tokens.Dark else Tokens.Light
    LazyColumn(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.page)
                .padding(horizontal = Tokens.Space.pageX.dp, vertical = Tokens.Space.contentTop.dp),
        verticalArrangement = Arrangement.spacedBy(Tokens.Space.block.dp),
    ) {
        when {
            state.failed ->
                item {
                    CBar(
                        kind = CBarKind.Warn,
                        title = "录入题读取失败，请重试",
                        subtitle = "只读本机题库，不联网。",
                        actionText = "重试",
                        onAction = onRetry,
                    )
                }
            state.loading ->
                repeat(SKELETON_ROWS) {
                    item { CSkeletonBlock(height = Tokens.Space.hitMin.dp, modifier = Modifier.fillMaxWidth()) }
                }
            state.rows.isEmpty() ->
                item {
                    CEmptyState(
                        title = "还没有录入题",
                        description = "录入的题会按时间倒序出现在这里。",
                    )
                }
            else ->
                item {
                    CList {
                        state.rows.forEachIndexed { index, row ->
                            UserExampleRow(
                                row = row,
                                showDivider = index != state.rows.lastIndex,
                                onClick = { onOpenExample(row.id) },
                            )
                        }
                    }
                }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserExampleRow(
    row: P26UserExampleRow,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val colors = if (isSystemInDarkTheme()) Tokens.Dark else Tokens.Light
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = Tokens.Space.hitMin.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = "查看录入题：${row.stem}" }
                .padding(horizontal = Tokens.Space.lrowX.dp, vertical = Tokens.Space.lrowY.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = row.stem,
                color = colors.text2,
                fontSize = Tokens.FontRole.supporting.sp,
                lineHeight = (Tokens.FontRole.supporting * P26_STEM_LINE_HEIGHT).sp,
                maxLines = STEM_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CChromeGlyph(
                kind = CChromeIcon.Chevron,
                color = colors.accent,
                modifier = Modifier.padding(start = Tokens.Space.lt1Gap.dp).size(Tokens.Icon.n15.dp),
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = Tokens.Space.lmetaTop.dp),
            horizontalArrangement = Arrangement.spacedBy(Tokens.Space.lmetaGap.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.Space.lmetaGap.dp),
        ) {
            Text(
                text = row.recordedAt,
                color = colors.text3,
                fontSize = Tokens.FontRole.caption.sp,
            )
            CTag(text = row.idioms.joinToString("、").ifBlank { "暂未关联成语" }, style = CTagStyle.Ghost)
            val mark = row.mistake
            if (mark == null) {
                CTag(text = "未标错", style = CTagStyle.Ghost)
            } else {
                CTag(text = "已标错", style = CTagStyle.Solid)
                CTag(text = mark.state, style = CTagStyle.Ghost)
                mark.tagNames.forEach { tag -> CTag(text = tag, style = CTagStyle.Ghost) }
            }
        }
    }
    if (showDivider) {
        HorizontalDivider(color = colors.line2)
    }
}

private const val P26_STEM_LINE_HEIGHT = 1.6f
