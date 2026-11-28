package com.go2gogogo

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** 编辑页的横线稿纸背景 */
class RuledPaperDrawable(
    private val lineGap: Float,
    lineColor: Int,
    private val horizontalInset: Float,
    private val firstLineOffset: Float = lineGap
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor
        strokeWidth = 1f
    }

    override fun draw(canvas: Canvas) {
        var y = bounds.top + firstLineOffset
        while (y < bounds.bottom) {
            canvas.drawLine(bounds.left + horizontalInset, y, bounds.right - horizontalInset, y, paint)
            y += lineGap
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
