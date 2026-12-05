package com.chenyubang.feature.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.chenyubang.core.ui.tokens.Tokens
import com.chenyubang.ocr.OcrBox
import com.chenyubang.ocr.OcrEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SMALL_TEXT_LINE_HEIGHT_PX = 60f

/**
 * P19 识别结果（信息架构 v1.4 §3，第 3 步；规范 §4.5）：
 * 对 P18 导出的裁切图跑端侧识别，结果落到可编辑的题干与 A–D 选项；
 * 识别不到文字走失败态三条退路；返回回 P18 且框选范围保留。
 */
@Suppress("LongMethod")
@Composable
fun CaptureOcrScreen(
    cropPath: String,
    engine: OcrEngine,
    initialDraft: OcrDraft?,
    actions: OcrScreenActions,
    modifier: Modifier = Modifier,
) {
    val colors = if (isSystemInDarkTheme()) Tokens.Dark else Tokens.Light
    val edit = rememberSaveable(saver = OcrEditSaver) { OcrEdit(initialDraft) }
    var thumbnail by remember { mutableStateOf<ImageBitmap?>(null) }
    var zoom by remember { mutableStateOf(false) }
    var focusedField by remember { mutableStateOf<String?>(null) }
    val stemFocus = remember { FocusRequester() }
    val optionFocus = remember { List(OcrOptionKeys.size) { FocusRequester() } }

    LaunchedEffect(cropPath) {
        thumbnail = withContext(Dispatchers.IO) { CropImage.load(cropPath) }?.asImageBitmap()
    }
    LaunchedEffect(cropPath, edit.attempt) { edit.recognize(engine, cropPath) }

    Column(modifier.fillMaxSize().background(colors.page)) {
        OcrHeader(onBack = actions.onBack, colors = colors)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).imePadding()
                .padding(
                    start = Tokens.Space.pageX.dp,
                    end = Tokens.Space.pageX.dp,
                    top = Tokens.Space.ocrTop.dp,
                    bottom = Tokens.Space.pageX.dp,
                ),
        ) {
            OcrCompareArea(
                thumbnail = thumbnail,
                lineCount = edit.lineCount,
                fieldBoxes = edit.fieldBoxes,
                upscaledWidth = edit.upscaledWidth,
                upscaledHeight = edit.upscaledHeight,
                smallTextHint =
                    !edit.scanning &&
                        !edit.failed &&
                        edit.medianLineHeightPx > 0f &&
                        edit.medianLineHeightPx < SMALL_TEXT_LINE_HEIGHT_PX,
                focusedField = focusedField,
                onFieldTap = { key ->
                    focusedField = key
                    if (key == STEM_FIELD) {
                        stemFocus.requestFocus()
                    } else {
                        optionFocus.getOrNull(OcrOptionKeys.indexOf(key))?.requestFocus()
                    }
                },
                onZoom = { zoom = true },
                colors = colors,
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line2))
            Spacer(Modifier.height(Tokens.Space.ocrRowBottom.dp))
            when {
                edit.scanning -> OcrScanning(colors)
                edit.failed ->
                    OcrFailure(
                        colors,
                        actions.copy(onRetake = {
                            CaptureImageStore.delete(cropPath)
                            actions.onRetake()
                        }),
                    )
                else ->
                    OcrFields(
                        draft = edit.draft(),
                        guessed = edit.guessed,
                        colors = colors,
                        onChange = { edit.apply(it) },
                        onRerun = { edit.rerun() },
                        onNext = { actions.onNext(edit.trimmed()) },
                        focusedField = focusedField,
                        onFocusField = { focusedField = it },
                        stemFocusRequester = stemFocus,
                        optionFocusRequesters = optionFocus,
                    )
            }
        }
    }
    val preview = thumbnail
    if (zoom && preview != null) {
        OcrZoomDialog(preview, colors) { zoom = false }
    }
}

/** P19 的可编辑文本与识别进度；跨 P19→P20→返回 由 rememberSaveable 保管。 */
internal class OcrEdit(initial: OcrDraft?) {
    var stem by mutableStateOf(initial?.stem.orEmpty())
    var options by mutableStateOf(initial?.paddedOptions() ?: List(OcrOptionKeys.size) { "" })
    var loaded by mutableStateOf(initial != null)
    var attempt by mutableStateOf(0)
    var lineCount by mutableStateOf(0)
    var failed by mutableStateOf(false)
    var scanning by mutableStateOf(false)
    var guessed by mutableStateOf(false)
    var fieldBoxes by mutableStateOf<Map<String, OcrBox>>(emptyMap())
    var upscaledWidth by mutableStateOf(0)
    var upscaledHeight by mutableStateOf(0)
    var medianLineHeightPx by mutableStateOf(0f)

    fun draft(): OcrDraft = OcrDraft(stem = stem, options = options)

    fun apply(draft: OcrDraft) {
        stem = draft.stem
        options = draft.paddedOptions()
    }

    fun trimmed(): OcrDraft = OcrDraft(stem = stem.trim(), options = options.map { it.trim() })

    fun rerun() {
        loaded = false
        medianLineHeightPx = 0f
        attempt++
    }

    suspend fun recognize(
        engine: OcrEngine,
        path: String,
    ) {
        if (loaded) return
        scanning = true
        try {
            val result =
                runCatching { engine.recognize(path) }.getOrElse { failure ->
                    if (failure is CancellationException) throw failure
                    null
                }
            if (result == null) {
                // 引擎自身抛错也收敛到 P19 失败态（文案由 OcrFailure 固定呈现）。
                failed = true
                // 失败态不绘框：清空上次成功识别残留的框与尺寸，避免按旧框绘制。
                fieldBoxes = emptyMap()
                upscaledWidth = 0
                upscaledHeight = 0
                medianLineHeightPx = 0f
            } else {
                lineCount = result.rawLines.size
                failed = result.failed || result.isEmpty
                guessed = result.guessedOptions
                fieldBoxes = result.fieldBoxes
                upscaledWidth = result.upscaledWidth
                upscaledHeight = result.upscaledHeight
                medianLineHeightPx = result.medianLineHeightPx
                if (!failed) {
                    stem = result.stem.orEmpty()
                    options = OcrOptionKeys.map { key -> result.options[key].orEmpty() }
                }
            }
            loaded = true
        } finally {
            // 成功、引擎失败、取消都必须复位，避免卡在「正在识别…」。
            scanning = false
        }
    }
}

private const val SAVED_STEM = 0
private const val SAVED_OPTIONS = 1
private const val SAVED_LOADED = 2
private const val SAVED_ATTEMPT = 3
private const val SAVED_LINE_COUNT = 4
private const val SAVED_FAILED = 5
private const val SAVED_SCANNING = 6
private const val SAVED_GUESSED = 7
private const val SAVED_FIELD_KEYS = 8
private const val SAVED_FIELD_VALUES = 9
private const val SAVED_UPSCALED_W = 10
private const val SAVED_UPSCALED_H = 11
private const val SAVED_MEDIAN_LINE_HEIGHT = 12

@Suppress("MagicNumber")
internal val OcrEditSaver =
    listSaver<OcrEdit, Any>(
        save = { edit ->
            val keys = ArrayList<String>(edit.fieldBoxes.keys)
            val values = ArrayList<Float>(keys.size * 4)
            keys.forEach { key ->
                val box = edit.fieldBoxes.getValue(key)
                values.add(box.left)
                values.add(box.top)
                values.add(box.right)
                values.add(box.bottom)
            }
            listOf(
                edit.stem,
                ArrayList(edit.options),
                edit.loaded,
                edit.attempt,
                edit.lineCount,
                edit.failed,
                edit.scanning,
                edit.guessed,
                keys,
                values,
                edit.upscaledWidth,
                edit.upscaledHeight,
                edit.medianLineHeightPx,
            )
        },
        restore = { saved ->
            OcrEdit(null).apply {
                stem = saved[SAVED_STEM] as String
                @Suppress("UNCHECKED_CAST")
                options = saved[SAVED_OPTIONS] as List<String>
                loaded = saved[SAVED_LOADED] as Boolean
                attempt = saved[SAVED_ATTEMPT] as Int
                lineCount = saved[SAVED_LINE_COUNT] as Int
                failed = saved[SAVED_FAILED] as Boolean
                if (saved.size > SAVED_SCANNING) scanning = saved[SAVED_SCANNING] as Boolean
                if (saved.size > SAVED_GUESSED) guessed = saved[SAVED_GUESSED] as Boolean
                if (saved.size > SAVED_FIELD_VALUES) {
                    @Suppress("UNCHECKED_CAST")
                    val keys = saved[SAVED_FIELD_KEYS] as List<String>

                    @Suppress("UNCHECKED_CAST")
                    val values = saved[SAVED_FIELD_VALUES] as List<Float>
                    fieldBoxes =
                        keys.mapIndexed { index, key ->
                            val i = index * 4
                            key to OcrBox(values[i], values[i + 1], values[i + 2], values[i + 3])
                        }.toMap()
                }
                if (saved.size > SAVED_UPSCALED_H) {
                    upscaledWidth = saved[SAVED_UPSCALED_W] as Int
                    upscaledHeight = saved[SAVED_UPSCALED_H] as Int
                }
                if (saved.size > SAVED_MEDIAN_LINE_HEIGHT) {
                    medianLineHeightPx = saved[SAVED_MEDIAN_LINE_HEIGHT] as Float
                }
            }
        },
    )
