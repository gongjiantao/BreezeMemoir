package com.go2gogogo

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.style.ReplacementSpan

/**
 * 正文中的录音块：随文字一起排版、换行，宽度撑满一行。
 * 点击播放，长按由外部弹出删除提示；播放时切换为暂停图标并绘制进度条。
 */
class AudioSpan(
    val audioId: Long,
    private val duration: String,
    private val timestamp: String,
    val widthPx: Int,
    private val heightPx: Int,
    private val density: Float,
    private val cardColor: Int,
    private val borderColor: Int,
    private val primaryColor: Int,
    private val secondaryColor: Int
) : ReplacementSpan() {

    var isPlaying = false
    var progress = 0f

    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?
    ): Int {
        if (fm != null) {
            fm.ascent = -heightPx
            fm.descent = 0
            fm.top = -heightPx
            fm.bottom = 0
        }
        return widthPx
    }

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
        val margin = 5f * density
        val rect = RectF(x, top + margin, x + widthPx, bottom - margin)
        val radius = 10f * density

        canvas.drawRoundRect(
            rect,
            radius,
            radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = cardColor
            }
        )
        canvas.drawRoundRect(
            rect,
            radius,
            radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f * density
                color = borderColor
            }
        )

        val padding = 16f * density
        val durationPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 16f * density
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondaryColor
            textSize = 10.5f * density
        }
        val centerY = rect.centerY()
        // 播放时整体上移一点，给底部进度条留出空间
        val contentOffset = if (progress > 0f || isPlaying) -2f * density else 0f
        val durationBaseline = centerY - 3f * density + contentOffset
        canvas.drawText(duration, rect.left + padding, durationBaseline, durationPaint)
        canvas.drawText(timestamp, rect.left + padding, durationBaseline + 16f * density, timePaint)

        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = primaryColor
        }
        val iconSize = 14f * density
        val iconCx = rect.right - padding - iconSize / 2f
        val iconCy = centerY + contentOffset
        if (isPlaying) {
            val barWidth = 4f * density
            val barHeight = 15f * density
            val gap = 5f * density
            val barRadius = 1.2f * density
            val leftBar = RectF(
                iconCx - gap / 2f - barWidth,
                iconCy - barHeight / 2f,
                iconCx - gap / 2f,
                iconCy + barHeight / 2f
            )
            val rightBar = RectF(
                iconCx + gap / 2f,
                iconCy - barHeight / 2f,
                iconCx + gap / 2f + barWidth,
                iconCy + barHeight / 2f
            )
            canvas.drawRoundRect(leftBar, barRadius, barRadius, iconPaint)
            canvas.drawRoundRect(rightBar, barRadius, barRadius, iconPaint)
        } else {
            val triangle = 11f * density
            val path = Path().apply {
                moveTo(iconCx - triangle * 0.35f, iconCy - triangle * 0.55f)
                lineTo(iconCx - triangle * 0.35f, iconCy + triangle * 0.55f)
                lineTo(iconCx + triangle * 0.55f, iconCy)
                close()
            }
            canvas.drawPath(path, iconPaint)
        }

        if (isPlaying || progress > 0f) {
            val barLeft = rect.left + padding
            val barRight = rect.right - padding
            val barTop = rect.bottom - 11f * density
            val barHeight = 3f * density
            val barRadius = barHeight / 2f
            canvas.drawRoundRect(
                RectF(barLeft, barTop, barRight, barTop + barHeight),
                barRadius,
                barRadius,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = borderColor
                }
            )
            val filledWidth = (barRight - barLeft) * progress.coerceIn(0f, 1f)
            if (filledWidth > 0f) {
                canvas.drawRoundRect(
                    RectF(barLeft, barTop, barLeft + filledWidth, barTop + barHeight),
                    barRadius,
                    barRadius,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = primaryColor
                    }
                )
            }
        }
    }
}
