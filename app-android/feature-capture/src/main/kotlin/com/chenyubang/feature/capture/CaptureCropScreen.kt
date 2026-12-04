package com.chenyubang.feature.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chenyubang.core.ui.CButton
import com.chenyubang.core.ui.tokens.Tokens
import com.chenyubang.docscan.DocScan
import com.chenyubang.docscan.QuadGeometry
import com.chenyubang.docscan.ScanFilterMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREVIEW_HEIGHT_DP = 132
private const val QUAD_VALUE_COUNT = 8

/** 坏图/大图解码抛错统一收敛到 failed 态，不让 LaunchedEffect 崩掉整页。 */
internal fun loadCropBitmap(
    path: String,
    loader: (String) -> Bitmap? = CropImage::load,
): Bitmap? = runCatching { loader(path) }.getOrNull()

/**
 * P18 裁切与摆正（信息架构 v1.4 §3，第 2 步）：读取 P17 的图片，先做纸张四角检测；
 * 成功用四边形框（四角可拖 + 滤镜三态 + 拉正预览），失败回退旧矩形框与旋转/摆正。
 * [initialCrop] 来自路由：P19 返回时还原框选/摆正与 quad（IA 第 29 条）。
 */
@Composable
@Suppress("LongMethod")
fun CaptureCropScreen(
    imagePath: String,
    initialCrop: CropFrame?,
    onRetake: () -> Unit,
    onNext: (CropSelection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = if (isSystemInDarkTheme()) Tokens.Dark else Tokens.Light
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(imagePath) { CropState(initialCrop) }
    val handleRetake: () -> Unit = {
        CaptureImageStore.delete(imagePath)
        onRetake()
    }
    LaunchedEffect(imagePath) {
        val loaded = withContext(Dispatchers.IO) { loadCropBitmap(imagePath) }
        val detected = if (loaded != null) withContext(Dispatchers.IO) { DocScan.detectQuad(loaded) } else null
        state.applyLoaded(loaded, detected)
    }
    LaunchedEffect(state.quadRevision, state.filterMode, state.bitmap) {
        val quad = state.quad
        val source = state.bitmap
        state.rectified =
            if (quad != null && source != null) {
                withContext(Dispatchers.IO) { DocScan.rectify(source, quad, state.filterMode) }
            } else {
                null
            }
    }
    Column(modifier.fillMaxSize().background(colors.page)) {
        CropHeader(onBack = handleRetake, colors = colors)
        Column(
            Modifier.fillMaxWidth().weight(1f)
                .padding(start = Tokens.Space.pageX.dp, end = Tokens.Space.pageX.dp, top = Tokens.Space.cropTop.dp),
        ) {
            CropPreview(state, colors, Modifier.fillMaxWidth().weight(1f))
            Text(
                if (state.isQuadMode) {
                    "已识别纸张四角，拖动四角可微调；切换滤镜所见即所得。"
                } else {
                    "已自动给出题目边界，拖动四角可调整；只留这一道题，邻题去掉识别更准。"
                },
                color = colors.text3,
                fontSize = Tokens.FontRole.caption.sp,
                modifier =
                    Modifier.padding(
                        top = Tokens.Space.cropHintTop.dp,
                        bottom = Tokens.Space.cropHintBottom.dp,
                    ),
            )
            if (state.isQuadMode) {
                FilterRow(state.filterMode, state::setFilter, colors)
                Spacer(Modifier.height(Tokens.Space.cropAdjustTop.dp))
                RectifiedPreview(
                    state.rectified,
                    Modifier.fillMaxWidth().height(PREVIEW_HEIGHT_DP.dp),
                )
                Spacer(Modifier.height(Tokens.Space.cropAdjustTop.dp))
            }
            CropActionRow(
                enabled = state.bitmap != null && !state.exporting,
                onRotate = state::rotate,
                onAdjust = state::toggleAdjust,
                onRetake = handleRetake,
                colors = colors,
                quadMode = state.isQuadMode,
            )
            if (!state.isQuadMode && state.showAdjust) {
                AdjustPanel(state.fineDegrees, colors, onReset = state::resetAngle, onFineChange = state::setAngle)
            }
            Spacer(Modifier.height(Tokens.Space.cropRowBottom.dp))
            if (state.exportFailed) {
                Text(
                    "裁切失败，请重试或重拍",
                    color = colors.warnfg,
                    fontSize = Tokens.FontRole.supporting.sp,
                    modifier = Modifier.padding(bottom = Tokens.Space.cropAdjustTop.dp),
                )
            }
            CButton(
                text = if (state.exporting) "正在裁切…" else "下一步 · 识别",
                onClick = { state.beginExport(context, scope, onNext) },
                enabled = state.bitmap != null && state.canvasSize.width > 0 && state.canvasSize.height > 0,
                loading = state.exporting,
                modifier = Modifier.fillMaxWidth().padding(bottom = Tokens.Space.pageX.dp),
            )
        }
    }
}

@Composable
private fun CropPreview(
    state: CropState,
    colors: Tokens.ColorSet,
    modifier: Modifier,
) {
    CropCanvasBox(
        view = state.view,
        colors = colors,
        onCropChange = state::applyCrop,
        onSizeChange = state::applyCanvasSize,
        onQuadChange = state::applyQuad,
        onQuadCommit = state::commitQuad,
        modifier = modifier,
    )
}

@Composable
private fun RectifiedPreview(
    bitmap: Bitmap?,
    modifier: Modifier,
) {
    Box(
        modifier.clip(RoundedCornerShape(Tokens.Radius.r6.dp)).background(Tokens.Dark.cam),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap == null) {
            Text(
                "正在生成拉正预览…",
                color = Tokens.Dark.camhint,
                fontSize = Tokens.FontRole.supporting.sp,
            )
        } else {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "拉正预览",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** P18 的图片、框选与导出进度；换图（新拍照）时随 remember(imagePath) 重建。 */
@Suppress("TooManyFunctions")
private class CropState(initialCrop: CropFrame?) {
    private val initialFrame = initialCrop
    private var pendingInitialRestore = initialCrop != null
    var bitmap by mutableStateOf<Bitmap?>(null)
    var crop by mutableStateOf(initialCrop?.toRectF())
    var quarterTurns by mutableStateOf(initialCrop?.quarterTurns ?: 0)
    var fineDegrees by mutableStateOf(initialCrop?.fineDegrees ?: 0f)
    var quad by mutableStateOf<FloatArray?>(null)
    var filterMode by mutableStateOf(ScanFilterMode.COLOR)
    var rectified by mutableStateOf<Bitmap?>(null)
    var quadRevision by mutableStateOf(0)
    var showAdjust by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var exporting by mutableStateOf(false)
    var exportFailed by mutableStateOf(false)
    var canvasSize by mutableStateOf(IntSize.Zero)
    private var pendingSourceCrop: RectF? = null

    val isQuadMode: Boolean get() = quad?.size == QUAD_VALUE_COUNT
    val view: CropView get() = CropView(bitmap, crop, quarterTurns, fineDegrees, failed, quad)

    fun applyLoaded(
        loaded: Bitmap?,
        detected: FloatArray? = null,
    ) {
        bitmap = loaded
        if (crop == null) {
            val restored = initialFrame?.quad
            val restoredQuad = restored?.takeIf { it.size == QUAD_VALUE_COUNT }?.toFloatArray()
            if (restoredQuad != null && QuadGeometry.isQuad(restoredQuad)) {
                quad = restoredQuad
            } else {
                pendingSourceCrop = loaded?.let { CropImage.suggest(it) }
                if (detected != null && QuadGeometry.isQuad(detected)) {
                    quad = detected
                    pendingSourceCrop = null
                }
            }
        }
        failed = loaded == null
        initializeCrop()
        syncCropFromQuad()
        quadRevision++
    }

    fun applyCanvasSize(size: IntSize) {
        val previous = canvasSize
        canvasSize = size
        val source = bitmap
        if (source != null && size.width > 0 && size.height > 0) {
            if (isQuadMode) {
                syncCropFromQuad()
            } else {
                val current = crop
                if (current == null || pendingInitialRestore) {
                    initializeCrop()
                } else if (previous.width > 0 && previous.height > 0 && previous != size) {
                    crop =
                        CropDisplayGeometry.remapCrop(
                            current,
                            CropViewport(
                                source.width,
                                source.height,
                                previous.width.toFloat(),
                                previous.height.toFloat(),
                                quarterTurns,
                                fineDegrees,
                            ),
                            CropViewport(
                                source.width,
                                source.height,
                                size.width.toFloat(),
                                size.height.toFloat(),
                                quarterTurns,
                                fineDegrees,
                            ),
                        )
                }
            }
        }
    }

    private fun initializeCrop() {
        val source = bitmap
        val size = canvasSize
        if (source == null || size.width <= 0 || size.height <= 0) return
        val canRestore =
            pendingInitialRestore &&
                initialFrame?.let { it.containerWidth > 0 && it.containerHeight > 0 } == true
        if (canRestore) {
            val frame = requireNotNull(initialFrame)
            crop =
                CropDisplayGeometry.remapCrop(
                    requireNotNull(crop),
                    CropViewport(
                        source.width,
                        source.height,
                        frame.containerWidth.toFloat(),
                        frame.containerHeight.toFloat(),
                        quarterTurns,
                        fineDegrees,
                    ),
                    CropViewport(
                        source.width,
                        source.height,
                        size.width.toFloat(),
                        size.height.toFloat(),
                        quarterTurns,
                        fineDegrees,
                    ),
                )
            pendingInitialRestore = false
        } else {
            val suggested = pendingSourceCrop ?: return
            crop =
                CropDisplayGeometry.sourceCropToDisplay(
                    suggested,
                    CropViewport(
                        source.width,
                        source.height,
                        size.width.toFloat(),
                        size.height.toFloat(),
                        quarterTurns,
                        fineDegrees,
                    ),
                )
            pendingSourceCrop = null
        }
    }

    /** quad 是预览/拖拽/导出的唯一参数源；矩形框取其显示包围盒，保证 P19 字段仍有效。 */
    private fun syncCropFromQuad() {
        val source = bitmap
        val values = quad
        val size = canvasSize
        if (source == null || values == null) return
        if (size.width <= 0 || size.height <= 0) return
        val view = CropViewport(source.width, source.height, size.width.toFloat(), size.height.toFloat(), 0, 0f)
        val points = QuadDisplayGeometry.quadToDisplay(values, view)
        crop =
            RectF(
                (points.minOf { it.x } / size.width).coerceIn(0f, 1f),
                (points.minOf { it.y } / size.height).coerceIn(0f, 1f),
                (points.maxOf { it.x } / size.width).coerceIn(0f, 1f),
                (points.maxOf { it.y } / size.height).coerceIn(0f, 1f),
            )
    }

    fun applyCrop(rect: RectF) {
        crop = rect
    }

    fun applyQuad(values: FloatArray) {
        quad = values
        syncCropFromQuad()
    }

    fun commitQuad() {
        quadRevision++
    }

    fun setFilter(mode: ScanFilterMode) {
        filterMode = mode
    }

    fun rotate() {
        quarterTurns = (quarterTurns + 1) % ROTATION_QUARTERS
    }

    fun toggleAdjust() {
        showAdjust = !showAdjust
    }

    fun resetAngle() {
        fineDegrees = 0f
    }

    fun setAngle(value: Float) {
        fineDegrees = value
    }

    fun beginExport(
        context: Context,
        scope: CoroutineScope,
        onNext: (CropSelection) -> Unit,
    ) {
        val source = bitmap
        val current = crop
        if (source == null || current == null || exporting) return
        exportFailed = false
        exporting = true
        val base = CropFrame.of(RectF(current), quarterTurns, fineDegrees, canvasSize)
        val frame = if (isQuadMode) base.copy(quad = requireNotNull(quad).toList()) else base
        val containerWidth = canvasSize.width.toFloat()
        val containerHeight = canvasSize.height.toFloat()
        val mode = filterMode
        scope.launch {
            val path =
                withContext(Dispatchers.IO) {
                    val target = CaptureImageStore.newCaptureFile(context)
                    val request = CropExport(source, frame, containerWidth, containerHeight, target, mode)
                    if (CropImage.export(request)) target.absolutePath else null
                }
            exporting = false
            if (path == null) exportFailed = true else onNext(CropSelection(path, frame))
        }
    }
}
