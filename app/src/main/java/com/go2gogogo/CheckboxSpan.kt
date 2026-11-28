package com.go2gogogo

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.style.ReplacementSpan

/**
 * 清单方块：用替换 span 绘制，不改变行高，避免插入方块后整行文字上移。
 */
class CheckboxSpan(
    private val color: Int,
    private val checked: Boolean,
    private val sizePx: Int,
    private val density: Float
) : ReplacementSpan() {

    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?
    ): Int = sizePx

    override fun draw(
        canvas: Canvas,
        text: CharSequence,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint
    ) {
        val metrics = paint.fontMetrics
        val centerY = y + (metrics.ascent + metrics.descent) / 2f
        val half = sizePx / 2f
        val stroke = 1.7f * density
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = this@CheckboxSpan.color
        }
        val inset = stroke / 2f + 0.4f * density
        val rect = RectF(x, centerY - half, x + sizePx, centerY + half)
        rect.inset(inset, inset)
        val radius = 4.2f * density
        canvas.drawRoundRect(rect, radius, radius, boxPaint)

        if (checked) {
            val width = rect.width()
            val height = rect.height()
            val path = Path().apply {
                moveTo(rect.left + width * 0.25f, rect.top + height * 0.52f)
                lineTo(rect.left + width * 0.43f, rect.top + height * 0.70f)
                lineTo(rect.left + width * 0.77f, rect.top + height * 0.31f)
            }
            canvas.drawPath(path, boxPaint)
        }
    }
}
