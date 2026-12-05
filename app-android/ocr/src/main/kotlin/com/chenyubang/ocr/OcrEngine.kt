package com.chenyubang.ocr

/**
 * 端侧离线 OCR 契约（开发规范 v1.10 §2.3）。
 *
 * 硬约束：
 *  - 不允许任何网络调用；ML Kit 中文需要首次下载模型，等于新增第三处联网，当前口径禁止。
 *  - 输入是 P18 导出的裁切图本地路径，输出只保留「题干 + 四个选项」的文本行。
 *  - **送识别前必须上采样**：短边 ≥1400px（代理实测同一张图原尺寸直跑会丢整行选项，2× 放大后全对，见 docs/OCR实测记录.md）。
 *  - 引擎＝PaddleOCR mobile（Paddle-Lite 2.10 + 官方 PP-OCRv3 det/rec .nb，模型随包）；模型 opt 版本须与 so 一致；真机精度复测后置（B1），不得以代理数字宣称达标。
 */
interface OcrEngine {
    suspend fun recognize(imagePath: String): OcrResult
}

/**
 * 字段对应的原图行框。坐标基于送识别的 upscale 后图；画到 UI 的裁切图缩略前必须按
 * `scaleX = 显示位图宽度 / upscaledWidth`、`scaleY = 显示位图高度 / upscaledHeight` 换算
 * （显示位图由 CropImage.load 载入，可能与 cropPath 文件像素数不同）。
 */
data class OcrBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    /** upscale 图坐标 → 显示位图坐标。 */
    fun scaled(
        scaleX: Float,
        scaleY: Float,
    ): OcrBox =
        copy(
            left = left * scaleX,
            top = top * scaleY,
            right = right * scaleX,
            bottom = bottom * scaleY,
        )
}

data class OcrResult(
    val stem: String?,
    val options: Map<String, String>,
    val rawLines: List<String>,
    val durationMs: Long,
    /** 底层失败类别（模型/JNI/IO），只用于诊断与映射 P19 文案，不写日志、不展示原文。 */
    val failureReason: String? = null,
    /** 末四行推测的选项：P19 标注「推测选项，请复核」。 */
    val guessedOptions: Boolean = false,
    /** 字段→原图行框，key 为 stem / A / B / C / D；一字段跨多行时取各行并集。坐标为 upscale 后图尺度。 */
    val fieldBoxes: Map<String, OcrBox> = emptyMap(),
    /** 送识别的 upscale 后图尺寸；UI 换算框坐标的分母，0 表示本结果无框。 */
    val upscaledWidth: Int = 0,
    val upscaledHeight: Int = 0,
    /** 送识别图的中位行高（upscale 后像素）；0 表示无效，过小说明裁剪区域不足。 */
    val medianLineHeightPx: Float = 0f,
) {
    val completedOptionCount: Int get() = options.size
    val isEmpty: Boolean get() = stem.isNullOrBlank() && options.isEmpty()
    val failed: Boolean get() = failureReason != null
    val failureText: String? get() = failureReason?.let { P19_FAILURE_TEXT }

    companion object {
        /** P19 失败态文案，与 CaptureOcrChrome.OcrFailure 保持一致。 */
        const val P19_FAILURE_TEXT = "图像已拿到，没有识别出文字"
    }
}

/**
 * 占位实现：用于没有端侧引擎的运行环境（如不加载 Paddle-Lite 的测试）。
 * 它返回空结果，页面按 P19 失败态呈现；不是「实测通过」的实现。
 */
class UnavailableOcrEngine : OcrEngine {
    override suspend fun recognize(imagePath: String): OcrResult =
        OcrResult(stem = null, options = emptyMap(), rawLines = emptyList(), durationMs = 0)
}
