package com.chenyubang.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chenyubang.core.ui.tokens.Tokens
import kotlin.math.roundToInt

// 全页稿 v2 P03 字母索引条：字号 10px、行距 1px、选中字母 accent/700，其余 text3。
private const val LETTER_GAP = 1
private const val LETTER_RAIL_WIDTH = 24
private const val LETTER_ROW_HEIGHT = 20

/**
 * 触点 y → 最近字母中心索引；视觉行高 20dp、间距 1dp，首行中心 y=10dp，行 i 中心 y=10+i*(20+1)。
 * 命中区整列 44dp 宽，重叠带的触点按离哪个字母中心更近判定，避免 z-order 误选。
 */
internal fun letterIndexForOffset(
    offsetY: Float,
    count: Int,
): Int {
    if (count <= 0) return -1
    val raw = ((offsetY - LETTER_ROW_HEIGHT / 2f) / (LETTER_ROW_HEIGHT + LETTER_GAP)).roundToInt()
    return raw.coerceIn(0, count - 1)
}

/**
 * 字母索引条（P03 右侧字母快速定位，来源全页稿 A v2）。
 *
 * 设计稿为 10px 字号 + 1px 行距；触摸端把每字母行高抬到 20，避免 10px 字号下无法点中。
 * 选中字母 `--accent` + 700，其余 `--text3`。装饰性排版留在 core-ui，页面只传数据。
 * 点击由整列同高的透明命中层统一处理；每个字母仍保留独立无障碍节点。
 */
@Composable
fun CLetterIndex(
    letters: List<String>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalColorSet.current
    Box(
        modifier = modifier.width(LETTER_RAIL_WIDTH.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier.width(LETTER_RAIL_WIDTH.dp),
            verticalArrangement = Arrangement.spacedBy(LETTER_GAP.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            letters.forEach { letter ->
                val active = letter == selected
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(LETTER_ROW_HEIGHT.dp)
                            .background(
                                if (active) c.tintbg else Color.Transparent,
                                RoundedCornerShape(Tokens.Radius.r3.dp),
                            )
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = "首字母 $letter"
                                onClick {
                                    onSelect(letter)
                                    true
                                }
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = letter,
                        color = if (active) c.accent else c.text3,
                        fontSize = Tokens.FontRole.label.sp,
                        fontWeight = if (active) FontWeight.W700 else FontWeight.Normal,
                    )
                }
            }
        }
        // 整列同高透明命中层：宽 44dp 溢出 24dp 稿面宽度（稿面尺寸不变），父级统一处理 tap。
        // matchParentSize 不参与父级测量，requiredWidth 让命中层横向溢出且左右居中。
        Box(Modifier.matchParentSize()) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .fillMaxHeight()
                        .requiredWidth(Tokens.Space.hitMin.dp)
                        .pointerInput(letters) {
                            detectTapGestures { offset ->
                                val index = letterIndexForOffset(offset.y, letters.size)
                                if (index >= 0) onSelect(letters[index])
                            }
                        },
            )
        }
    }
}
