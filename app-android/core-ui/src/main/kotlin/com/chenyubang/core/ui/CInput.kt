package com.chenyubang.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chenyubang.core.ui.tokens.Tokens

private const val ERROR_HINT_LINE_HEIGHT = 1.55f
private const val INPUT_LINE_HEIGHT = 1.5f
private const val FOCUS_RING_WIDTH = 2
private const val ERROR_HINT_TOP = 4

private fun Modifier.focusRing(
    color: Color,
    radius: Dp,
): Modifier =
    drawBehind {
        val ring = FOCUS_RING_WIDTH.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(-ring / 2f, -ring / 2f),
            size = Size(size.width + ring, size.height + ring),
            cornerRadius = CornerRadius(radius.toPx() + ring / 2f),
            style = Stroke(width = ring),
        )
    }

/** 输入框（规范 §5.3）：默认 / 聚焦 / 校验错误 / 禁用，三态几何一致不跳布局。 */
@Composable
fun CInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    error: Boolean = false,
    errorHint: String? = null,
    autoFocus: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
) {
    val c = LocalColorSet.current
    var focused by remember { mutableStateOf(false) }
    val localFocusRequester = remember { FocusRequester() }
    val focusRequester = focusRequester ?: localFocusRequester
    LaunchedEffect(autoFocus) {
        if (autoFocus) focusRequester.requestFocus()
    }
    val shape = RoundedCornerShape(Tokens.Radius.r5.dp)
    val background = if (enabled) c.inputbg else c.disbg
    val foreground = inputForeground(c, enabled, error)
    val border = inputBorder(c, enabled, error, focused)
    val fontSize = Tokens.FontRole.input.sp
    val lineHeight = fontSize.value * INPUT_LINE_HEIGHT
    Column(modifier = modifier.fillMaxWidth()) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(color = foreground, fontSize = fontSize, lineHeight = lineHeight.sp),
            cursorBrush = SolidColor(c.accent),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Tokens.Space.inputMinH.dp)
                    .focusRequester(focusRequester)
                    .onFocusChanged { state ->
                        focused = state.isFocused
                        onFocusChanged?.invoke(state.isFocused)
                    }
                    .then(
                        if (focused && enabled && !error) {
                            Modifier.focusRing(c.tintbg, Tokens.Radius.r5.dp)
                        } else {
                            Modifier
                        },
                    )
                    .background(background, shape)
                    .border(1.dp, border, shape)
                    .padding(horizontal = Tokens.Space.inputX.dp),
            decorationBox = { inner ->
                InputDecoration(value, placeholder, c.text3, fontSize, inner, leadingIcon, trailing)
            },
        )
        if (error && errorHint != null) {
            ErrorHint(text = errorHint, color = c.errfg)
        }
    }
}

private fun inputForeground(
    c: Tokens.ColorSet,
    enabled: Boolean,
    error: Boolean,
): Color =
    when {
        !enabled -> c.disfg
        error -> c.errfg
        else -> c.text
    }

private fun inputBorder(
    c: Tokens.ColorSet,
    enabled: Boolean,
    error: Boolean,
    focused: Boolean,
): Color =
    when {
        !enabled -> c.disline
        error -> c.errline
        focused -> c.accent
        else -> c.line
    }

@Composable
private fun InputDecoration(
    value: String,
    placeholder: String,
    placeholderColor: Color,
    fontSize: TextUnit,
    inner: @Composable () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val lineHeight = fontSize.value * INPUT_LINE_HEIGHT
    val inputModifier = Modifier.fillMaxWidth().heightIn(min = Tokens.Space.inputMinH.dp)
    if (leadingIcon == null && trailing == null) {
        Box(inputModifier, contentAlignment = Alignment.CenterStart) {
            Placeholder(value, placeholder, placeholderColor, fontSize, lineHeight)
            inner()
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(Modifier.width(Tokens.Space.inputX.dp))
            }
            Box(
                Modifier.weight(1f).heightIn(min = Tokens.Space.inputMinH.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Placeholder(value, placeholder, placeholderColor, fontSize, lineHeight)
                inner()
            }
            if (trailing != null) {
                Spacer(Modifier.width(Tokens.Space.inputX.dp))
                trailing()
            }
        }
    }
}

@Composable
private fun Placeholder(
    value: String,
    placeholder: String,
    color: Color,
    fontSize: TextUnit,
    lineHeight: Float,
) {
    if (value.isEmpty()) Text(text = placeholder, color = color, fontSize = fontSize, lineHeight = lineHeight.sp)
}

@Composable
private fun ErrorHint(
    text: String,
    color: Color,
) {
    Text(
        text = text,
        color = color,
        fontSize = Tokens.FontRole.supporting.sp,
        lineHeight = (Tokens.FontRole.supporting * ERROR_HINT_LINE_HEIGHT).sp,
        modifier = Modifier.padding(top = ERROR_HINT_TOP.dp),
    )
}
