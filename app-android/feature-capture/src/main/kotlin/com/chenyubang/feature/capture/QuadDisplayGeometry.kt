package com.chenyubang.feature.capture

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.hypot

private const val QUAD_COORDS = 2
private const val CORNER_COUNT = 4
private const val QUAD_VALUES = 8
private const val EPSILON = 1e-6f
private const val MATRIX_SCALE_X = 0
private const val MATRIX_SKEW_Y = 1
private const val MATRIX_TRANSLATE_X = 2
private const val MATRIX_SKEW_X = 3
private const val MATRIX_SCALE_Y = 4
private const val MATRIX_TRANSLATE_Y = 5
private const val MATRIX_SIZE = 9

/**
 * 四边形四角在「源图归一化 ↔ 容器像素」间的可逆映射。
 * 复用 CropDisplayGeometry.displayMatrix（FIT_CENTER），保证预览/拖拽/导出同源。
 */
internal object QuadDisplayGeometry {
    fun sourceToDisplay(
        x: Float,
        y: Float,
        view: CropViewport,
    ): Offset {
        val values = displayValues(view)
        return Offset(
            values[MATRIX_SCALE_X] * x + values[MATRIX_SKEW_X] * y + values[MATRIX_TRANSLATE_X],
            values[MATRIX_SKEW_Y] * x + values[MATRIX_SCALE_Y] * y + values[MATRIX_TRANSLATE_Y],
        )
    }

    fun displayToSource(
        point: Offset,
        view: CropViewport,
    ): Offset {
        val values = displayValues(view)
        val a = values[MATRIX_SCALE_X]
        val b = values[MATRIX_SKEW_X]
        val c = values[MATRIX_SKEW_Y]
        val d = values[MATRIX_SCALE_Y]
        val determinant = a * d - b * c
        if (abs(determinant) < EPSILON) return Offset.Zero
        val dx = point.x - values[MATRIX_TRANSLATE_X]
        val dy = point.y - values[MATRIX_TRANSLATE_Y]
        return Offset((d * dx - b * dy) / determinant, (-c * dx + a * dy) / determinant)
    }

    fun quadToDisplay(
        quad: FloatArray,
        view: CropViewport,
    ): List<Offset> =
        (0 until CORNER_COUNT).map { i ->
            sourceToDisplay(
                quad[i * QUAD_COORDS] * view.imageWidth,
                quad[i * QUAD_COORDS + 1] * view.imageHeight,
                view,
            )
        }

    fun displayToQuad(
        points: List<Offset>,
        view: CropViewport,
    ): FloatArray {
        require(points.size == CORNER_COUNT)
        val values = FloatArray(QUAD_VALUES)
        points.forEachIndexed { i, point ->
            val source = displayToSource(point, view)
            values[i * QUAD_COORDS] = (source.x / view.imageWidth).coerceIn(0f, 1f)
            values[i * QUAD_COORDS + 1] = (source.y / view.imageHeight).coerceIn(0f, 1f)
        }
        return values
    }

    fun nearestCorner(
        points: List<Offset>,
        point: Offset,
        hitRadius: Float,
    ): Int? {
        val distances = points.map { hypot(it.x - point.x, it.y - point.y) }
        val best = distances.indices.minByOrNull { distances[it] } ?: return null
        return if (distances[best] <= hitRadius) best else null
    }

    private fun displayValues(view: CropViewport): FloatArray {
        val values = FloatArray(MATRIX_SIZE)
        CropDisplayGeometry.displayMatrix(view).getValues(values)
        return values
    }
}
