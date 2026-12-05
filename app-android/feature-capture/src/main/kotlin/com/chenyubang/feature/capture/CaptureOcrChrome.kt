@file:OptIn(ExperimentalFoundationApi::class)

package com.chenyubang.feature.capture

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chenyubang.core.ui.CBar
import com.chenyubang.core.ui.CBarKind
import com.chenyubang.core.ui.CButton
import com.chenyubang.core.ui.CButtonVariant
import com.chenyubang.core.ui.CCard
import com.chenyubang.core.ui.CChromeGlyph
import com.chenyubang.core.ui.CChromeIcon
import com.chenyubang.core.ui.CImagePlaceholder
import com.chenyubang.core.ui.CInput
import com.chenyubang.core.ui.CLabel
import com.chenyubang.core.ui.CPlaceholderKind
import com.chenyubang.core.ui.CSpinner
import com.chenyubang.core.ui.CTag
import com.chenyubang.core.ui.tokens.Tokens
import com.chenyubang.ocr.OcrBox

internal const val STEM_FIELD = "stem"
internal const val STEM_INPUT_TAG = "stem-input"
private const val STEM_MIN_LINES = 2
private const val STEM_MAX_LINES = 5
private const val INPUT_LINE_HEIGHT = 1.5f

/** P19 顶部条：形态与 P18 相同（规范 §4.5「顶部条同 §4.4 形态」）。 */
@Composable
internal fun OcrHeader(
    onBack: () -> Unit,
    colors: Tokens.ColorSet,
) {
    CaptureStepHeader(
        title = "识别结果",
        step = "第 3 步 / 共 5 步",
        backDescription = "返回裁切",
        onBack = onBack,
        colors = colors,
    )
}

/** upscale 图坐标 → 对照区显示坐标：先换到显示位图像素，再按 Fit 缩放与留白落到容器。 */
private fun displayBoxes(
    bitmap: ImageBitmap,
    container: Size,
    boxes: Map<String, OcrBox>,
    upscaledWidth: Int,
    upscaledHeight: Int,
): Map<String, Rect> {
    val hasSource = upscaledWidth > 0 && upscaledHeight > 0
    val hasArea = container.width > 0f && container.height > 0f
    if (!hasSource || !hasArea) return emptyMap()
    val fit =
        ContentScale.Fit.computeScaleFactor(
            Size(bitmap.width.toFloat(), bitmap.height.toFloat()),
            container,
        )
    val scaledWidth = bitmap.width * fit.scaleX
    val scaledHeight = bitmap.height * fit.scaleY
    val offsetX = (container.width - scaledWidth) / 2f
    val offsetY = (container.height - scaledHeight) / 2f
    val toBitmapX = bitmap.width.toFloat() / upscaledWidth
    val toBitmapY = bitmap.height.toFloat() / upscaledHeight
    return boxes.mapValues { (_, box) ->
        val inBitmap = box.scaled(toBitmapX, toBitmapY)
        Rect(
            offsetX + inBitmap.left * fit.scaleX,
            offsetY + inBitmap.top * fit.scaleY,
            offsetX + inBitmap.right * fit.scaleX,
            offsetY + inBitmap.bottom * fit.scaleY,
        )
    }
}

/** P19 内嵌原图对照区：字段框常驻，聚焦字段用主色高亮，点框定位输入框，右上角保留放大入口。 */
@Suppress("LongMethod")
@Composable
internal fun OcrCompareArea(
    thumbnail: ImageBitmap? = null,
    lineCount: Int = 0,
    fieldBoxes: Map<String, OcrBox> = emptyMap(),
    upscaledWidth: Int = 0,
    upscaledHeight: Int = 0,
    smallTextHint: Boolean = false,
    focusedField: String? = null,
    onFieldTap: (String) -> Unit = {},
    onZoom: () -> Unit = {},
    colors: Tokens.ColorSet,
) {
    val shape = RoundedCornerShape(Tokens.Radius.r4.dp)
    val density = LocalDensity.current
    val hitPad = with(density) { Tokens.Space.hitMin.dp.toPx() / 2f }
    Column(Modifier.fillMaxWidth().padding(bottom = Tokens.Space.ocrRowBottom.dp)) {
        Box(
            Modifier.fillMaxWidth()
                .height(Tokens.Space.imgphHSmall.dp)
                .clip(shape)
                .background(colors.phbg)
                .border(1.dp, colors.phline, shape),
        ) {
            val preview = thumbnail
            if (preview != null) {
                Image(
                    bitmap = preview,
                    contentDescription = "裁切图，点字段框定位输入框",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Canvas(Modifier.fillMaxSize()) {
                    displayBoxes(
                        preview,
                        Size(size.width, size.height),
                        fieldBoxes,
                        upscaledWidth,
                        upscaledHeight,
                    ).forEach { (key, rect) ->
                        val active = key == focusedField
                        if (active) drawRect(color = colors.tintbg, topLeft = rect.topLeft, size = rect.size)
                        drawRect(
                            color = if (active) colors.accent else colors.text3,
                            topLeft = rect.topLeft,
                            size = rect.size,
                            style =
                                Stroke(
                                    width =
                                        if (active) {
                                            Tokens.Space.cropHandleStroke.dp.toPx()
                                        } else {
                                            Tokens.Space.cropEdge.dp.toPx()
                                        },
                                ),
                        )
                    }
                }
                Box(
                    Modifier.fillMaxSize().pointerInput(preview, fieldBoxes, upscaledWidth, upscaledHeight, hitPad) {
                        detectTapGestures { offset ->
                            displayBoxes(
                                preview,
                                Size(size.width.toFloat(), size.height.toFloat()),
                                fieldBoxes,
                                upscaledWidth,
                                upscaledHeight,
                            ).entries.firstOrNull { it.value.inflate(hitPad).contains(offset) }?.key?.let(onFieldTap)
                        }
                    },
                )
            } else {
                CChromeGlyph(
                    kind = CChromeIcon.Gallery,
                    color = colors.text3,
                    modifier = Modifier.align(Alignment.Center).size(Tokens.Icon.n24.dp),
                )
            }
            Box(
                Modifier.align(Alignment.TopEnd).size(Tokens.Space.hitMin.dp)
                    .clickable(onClick = onZoom)
                    .semantics { contentDescription = "裁切图，可点开放大" },
                contentAlignment = Alignment.Center,
            ) {
                CChromeGlyph(CChromeIcon.Expand, colors.text3, Modifier.size(Tokens.Icon.n18.dp))
            }
        }
        Spacer(Modifier.height(Tokens.Space.ocrThumbGap.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "裁切图 · 点字段框定位，点右上角放大",
                color = colors.text3,
                fontSize = Tokens.FontRole.caption.sp,
                modifier = Modifier.weight(1f),
            )
            CTag("识别到 $lineCount 行")
        }
        if (smallTextHint) {
            Spacer(Modifier.height(Tokens.Space.ocrThumbGap.dp))
            CTag("裁剪区域过小，请返回放大题目区域后重新识别")
        }
    }
}

/** 裁切图放大层：点任意处关闭，不改变任何字段。 */
@Composable
internal fun OcrZoomDialog(
    bitmap: ImageBitmap,
    colors: Tokens.ColorSet,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(colors.page)
                .clickable(onClick = onDismiss)
                .padding(Tokens.Space.pageX.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = "裁切图放大",
                contentScale = ContentScale.Fit,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            Text("点击任意处关闭", color = colors.text3, fontSize = Tokens.FontRole.caption.sp)
        }
    }
}

@Composable
internal fun OcrScanning(colors: Tokens.ColorSet) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = Tokens.Space.ocrFailGap.dp),
        horizontalArrangement = Arrangement.spacedBy(Tokens.Space.ocrThumbGap.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CSpinner(color = colors.accent, modifier = Modifier.size(Tokens.Icon.n14.dp))
        Text("正在识别…", color = colors.text2, fontSize = Tokens.FontRole.supporting.sp)
    }
}

/** 题干：2 行起自适应，最多 5 行，超出在框内滚动；软键盘弹出时随焦点滚动避让。 */
@Composable
private fun OcrStemInput(
    value: String = "",
    onValueChange: (String) -> Unit = {},
    focusRequester: FocusRequester? = null,
    bringIntoViewRequester: BringIntoViewRequester? = null,
    onFocus: () -> Unit = {},
    providedScrollState: ScrollState? = null,
    colors: Tokens.ColorSet,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Tokens.Radius.r5.dp)
    val fontSize = Tokens.FontRole.input.sp
    val lineHeight = (Tokens.FontRole.input * INPUT_LINE_HEIGHT).sp
    val minHeight = (Tokens.FontRole.input * INPUT_LINE_HEIGHT).dp * STEM_MIN_LINES + Tokens.Space.inputY.dp * 2
    val fieldState = rememberTextFieldState(value)
    // 新 BasicTextField 在焦点/选区变化时由内部 TextFieldScroll 把光标滚入可视区；
    // 这里只取出 scrollState 绘制指示条，外层 bringIntoView 仅负责页面级避让。
    val defaultScrollState = rememberScrollState()
    val scrollState = providedScrollState ?: defaultScrollState
    LaunchedEffect(value) {
        val current = fieldState.text.toString()
        if (value != current) fieldState.edit { replace(0, length, value) }
    }
    LaunchedEffect(fieldState.text) {
        val current = fieldState.text.toString()
        if (current != value) onValueChange(current)
    }
    BasicTextField(
        state = fieldState,
        textStyle = TextStyle(color = colors.text, fontSize = fontSize, lineHeight = lineHeight),
        cursorBrush = SolidColor(colors.accent),
        // TextFieldLineLimits 表达原 maxLines=5 / 2 行起语义，超出由 BasicTextField 内部滚动，文本不截断。
        lineLimits =
            TextFieldLineLimits.MultiLine(
                minHeightInLines = STEM_MIN_LINES,
                maxHeightInLines = STEM_MAX_LINES,
            ),
        scrollState = scrollState,
        decorator =
            TextFieldDecorator { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) {
                    if (fieldState.text.isEmpty()) {
                        Text("识别出的题干", color = colors.text3, fontSize = fontSize, lineHeight = lineHeight)
                    }
                    Box(Modifier.fillMaxWidth().padding(end = Tokens.Space.cropHandleStroke.dp)) { inner() }
                    StemScrollIndicator(scrollState, colors, Modifier.align(Alignment.CenterEnd))
                }
            },
        modifier =
            modifier.fillMaxWidth()
                .testTag(STEM_INPUT_TAG)
                .heightIn(min = minHeight, max = Tokens.Space.imgphH.dp)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { state ->
                    focused = state.isFocused
                    if (state.isFocused) onFocus()
                }
                .then(
                    if (bringIntoViewRequester != null) {
                        Modifier.bringIntoViewRequester(bringIntoViewRequester)
                    } else {
                        Modifier
                    },
                )
                .background(colors.inputbg, shape)
                .border(1.dp, if (focused) colors.accent else colors.line, shape)
                .padding(horizontal = Tokens.Space.inputX.dp, vertical = Tokens.Space.inputY.dp),
    )
}

/** 题干滚动指示条：仅超长时出现，位置随 BasicTextField 内部 scrollState 变化。 */
@Composable
private fun StemScrollIndicator(
    scrollState: ScrollState,
    colors: Tokens.ColorSet,
    modifier: Modifier = Modifier,
) {
    if (scrollState.maxValue <= 0) return
    val width = Tokens.Space.cropHandleStroke.dp
    Canvas(
        modifier.fillMaxHeight()
            .width(width)
            .semantics(mergeDescendants = true) { contentDescription = "题干可滚动" },
    ) {
        val trackWidth = Tokens.Space.cropEdge.dp.toPx()
        val centerX = size.width / 2f
        drawLine(
            color = colors.line2,
            start = Offset(centerX, 0f),
            end = Offset(centerX, size.height),
            strokeWidth = trackWidth,
        )
        val viewport = scrollState.viewportSize.coerceAtLeast(1)
        val thumbHeight = (size.height * viewport / (viewport + scrollState.maxValue)).coerceAtLeast(trackWidth)
        val thumbTop = (size.height - thumbHeight) * scrollState.value.toFloat() / scrollState.maxValue
        drawRoundRect(
            color = colors.text3,
            topLeft = Offset(0f, thumbTop),
            size = Size(size.width, thumbHeight),
            cornerRadius = CornerRadius(size.width / 2f),
        )
    }
}

/** 成功态：可编辑的题干与 A–D 选项，识别有缺漏就地补。 */
@Composable
internal fun OcrFields(
    draft: OcrDraft,
    colors: Tokens.ColorSet,
    onChange: (OcrDraft) -> Unit,
    onRerun: () -> Unit,
    onNext: () -> Unit,
    guessed: Boolean = false,
    focusedField: String? = null,
    onFocusField: (String) -> Unit = {},
    stemFocusRequester: FocusRequester? = null,
    optionFocusRequesters: List<FocusRequester> = emptyList(),
    stemScrollState: ScrollState? = null,
) {
    val options = draft.paddedOptions()
    val stemBring = remember { BringIntoViewRequester() }
    val optionBring = remember { List(OcrOptionKeys.size) { BringIntoViewRequester() } }
    // 点原图题干框由 CaptureOcrScreen 调 stemFocus.requestFocus()；BasicTextField 内部把光标滚入可视区，
    // 这里只把整个题干框带入页面可视区，不额外驱动内部滚动。
    LaunchedEffect(focusedField) {
        when (val key = focusedField) {
            STEM_FIELD -> stemBring.bringIntoView()
            in OcrOptionKeys -> optionBring[OcrOptionKeys.indexOf(key)].bringIntoView()
            else -> Unit
        }
    }
    CLabel("题干")
    OcrStemInput(
        value = draft.stem,
        onValueChange = { onChange(draft.copy(stem = it, options = options)) },
        focusRequester = stemFocusRequester,
        bringIntoViewRequester = stemBring,
        onFocus = { onFocusField(STEM_FIELD) },
        providedScrollState = stemScrollState,
        colors = colors,
        modifier = Modifier.padding(bottom = Tokens.Space.ocrInputGap.dp),
    )
    CLabel("选项")
    options.forEachIndexed { index, value ->
        val key = OcrOptionKeys[index]
        CInput(
            value = value,
            onValueChange = { next ->
                val updated = options.toMutableList().also { it[index] = next }
                onChange(draft.copy(options = updated))
            },
            placeholder = "选项 $key",
            focusRequester = optionFocusRequesters.getOrNull(index),
            onFocusChanged = { focused -> if (focused) onFocusField(key) },
            modifier =
                Modifier.padding(bottom = Tokens.Space.ocrInputGap.dp)
                    .bringIntoViewRequester(optionBring[index]),
        )
    }
    Text(
        if (guessed) "推测选项，请复核；识别有缺漏就在这里逐字补" else "识别有缺漏就在这里逐字补",
        color = colors.text3,
        fontSize = Tokens.FontRole.caption.sp,
        modifier = Modifier.padding(bottom = Tokens.Space.ocrHintBottom.dp),
    )
    CButton(
        "重新识别",
        onRerun,
        variant = CButtonVariant.Ghost,
        modifier =
            Modifier.fillMaxWidth().padding(
                top = Tokens.Space.ocrGhostTop.dp,
                bottom = Tokens.Space.ocrGhostBottom.dp,
            ),
    )
    CButton("下一步", onNext, modifier = Modifier.fillMaxWidth())
}

/** 失败态：橙只用于占位与警示条两处提示，主行动仍为绿（规范 §4.5）。 */
@Composable
internal fun OcrFailure(
    colors: Tokens.ColorSet,
    actions: OcrScreenActions,
) {
    CImagePlaceholder(
        kind = CPlaceholderKind.Warn,
        modifier = Modifier.fillMaxWidth(),
        text = "图像已拿到，没有识别出文字",
    )
    Spacer(Modifier.height(Tokens.Space.ocrFailGap.dp))
    CBar(
        kind = CBarKind.Warn,
        title = "这张图没识别出文字",
        subtitle = "可以重拍、回上一步重新框选，或直接手动补字。",
    )
    Spacer(Modifier.height(Tokens.Space.ocrFailGap.dp))
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.Space.ocrFailGap.dp)) {
        CButton("重拍这张", actions.onRetake, modifier = Modifier.fillMaxWidth())
        CButton(
            "回上一步重新框选",
            actions.onBack,
            variant = CButtonVariant.Ghost,
            modifier = Modifier.fillMaxWidth(),
        )
        CButton("手动补字", actions.onManual, variant = CButtonVariant.Ghost, modifier = Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(Tokens.Space.ocrFailGap.dp))
    CCard(soft = true) {
        Text(
            "重拍这张：回到拍照页重新拍一张。\n" +
                "回上一步重新框选：只框这一道题，邻题不要。\n" +
                "手动补字：直接进入修正页，以空文本起填。",
            color = colors.text2,
            fontSize = Tokens.FontRole.supporting.sp,
        )
    }
    Text(
        "手动补字不影响已拍的图，之后还能再识别。",
        color = colors.text3,
        fontSize = Tokens.FontRole.caption.sp,
        modifier = Modifier.padding(top = Tokens.Space.ocrNoteTop.dp),
    )
}
