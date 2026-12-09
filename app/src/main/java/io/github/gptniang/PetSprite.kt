package io.github.gptniang

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.abs

/** Draws a single texture. Calculate the deformation weights once, outside the animation loop. */
internal class PetSprite {
    private val coordinates = FloatArray(VERTEX_COUNT * 2)
    private val blinkOffsets = FloatArray(VERTEX_COUNT)
    private val tailWeights = FloatArray(VERTEX_COUNT)
    private val strideWeights = FloatArray(VERTEX_COUNT)
    private val vertices = FloatArray(VERTEX_COUNT * 2)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    init {
        var vertex = 0
        for (row in 0..ROWS) {
            val y = row.toFloat() / ROWS
            val closedY = when {
                y < .354f || y > .475f -> y
                y < .375f -> interpolate(y, .354f, .375f, .354f, .387f)
                y < .441f -> interpolate(y, .375f, .441f, .387f, .400f)
                else -> interpolate(y, .441f, .475f, .400f, .475f)
            }
            val tailHeight = ((y - .58f) * 3.7f).coerceIn(0f, 1f)
            val strideHeight = ((y - .82f) / .18f).coerceAtLeast(0f) * .033f
            for (column in 0..COLUMNS) {
                val x = column.toFloat() / COLUMNS
                coordinates[vertex * 2] = x
                coordinates[vertex * 2 + 1] = y
                blinkOffsets[vertex] = maxOf(eyeWeight(x, .394f), eyeWeight(x, .586f)) * (closedY - y)
                tailWeights[vertex] = ((x - .68f) * 4.2f).coerceIn(0f, 1f) * tailHeight
                strideWeights[vertex] = when {
                    x < .36f || x > .61f -> 0f
                    x < .49f -> -strideHeight
                    else -> strideHeight
                }
                vertex++
            }
        }
    }

    fun draw(canvas: Canvas, texture: Bitmap, bounds: RectF, eyelids: Float, tail: Float, stride: Float) {
        if (eyelids == 0f && tail == 0f && stride == 0f) {
            canvas.drawBitmap(texture, null, bounds, paint)
            return
        }

        val width = bounds.width()
        val height = bounds.height()
        val tailX = tail * .033f
        val tailY = -tail * .055f
        for (vertex in 0 until VERTEX_COUNT) {
            val index = vertex * 2
            val weight = tailWeights[vertex]
            vertices[index] = bounds.left + (coordinates[index] + tailX * weight) * width
            vertices[index + 1] = bounds.top + (coordinates[index + 1] + eyelids * blinkOffsets[vertex] +
                tailY * weight + stride * strideWeights[vertex]) * height
        }
        canvas.drawBitmapMesh(texture, COLUMNS, ROWS, vertices, 0, null, 0, paint)
    }

    private fun eyeWeight(x: Float, center: Float) =
        ((.079f - abs(x - center)) / .026f).coerceIn(0f, 1f)

    private fun interpolate(value: Float, start: Float, end: Float, a: Float, b: Float) =
        a + (value - start) / (end - start) * (b - a)

    private companion object {
        const val COLUMNS = 24
        const val ROWS = 24
        const val VERTEX_COUNT = (COLUMNS + 1) * (ROWS + 1)
    }
}
