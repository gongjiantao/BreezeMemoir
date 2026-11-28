package com.go2gogogo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils

/**
 * 把笔记渲染成一张分享图：小红书风格的白卡 + 柔和渐变背景。
 */
object ShareImageRenderer {

    private const val WIDTH = 1080

    fun render(context: Context, note: Note): Bitmap {
        val outer = 56f
        val padding = 64f
        val cardWidth = WIDTH - outer * 2
        val contentWidth = (cardWidth - padding * 2).toInt()

        val titleText = plainText(note.title).ifBlank { "无标题" }
        val bodyText = plainText(note.preview)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            // 分享卡片固定浅色配色，不随深色模式变化
            color = Color.parseColor("#3A342C")
            textSize = 52f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4B453C")
            textSize = 38f
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#A79C8E")
            textSize = 28f
        }
        val accent = Color.parseColor("#8A6A4F")

        val titleLayout =
            buildLayout(titleText, titlePaint, contentWidth, 10f, 4)
        val bodyLayout =
            if (bodyText.isNotBlank()) buildLayout(bodyText, bodyPaint, contentWidth, 24f, 80) else null

        val pillHeight = 54f
        val gapPillTitle = 40f
        val gapTitleMeta = 14f
        val metaHeight = 36f
        val gapMetaDivider = 34f
        val dividerHeight = 2f
        val gapDividerBody = 40f
        val gapBodyBrand = 48f
        val brandHeight = 46f

        var contentHeight = pillHeight + gapPillTitle + titleLayout.height +
                gapTitleMeta + metaHeight + gapMetaDivider + dividerHeight
        if (bodyLayout != null) contentHeight += gapDividerBody + bodyLayout.height
        contentHeight += gapBodyBrand + brandHeight

        val cardTop = 112f
        val cardHeight = contentHeight + padding * 2
        val height = (cardTop + cardHeight + 120f).toInt()

        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawPaint(Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                intArrayOf(Color.parseColor("#FDF3ED"), Color.parseColor("#F6E3DB")),
                null,
                Shader.TileMode.CLAMP
            )
        })

        val decorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(70, 255, 255, 255)
        }
        canvas.drawCircle(WIDTH - 70f, 80f, 130f, decorPaint)
        canvas.drawCircle(40f, height - 60f, 160f, decorPaint)

        val cardRect = RectF(outer, cardTop, WIDTH - outer, cardTop + cardHeight)
        canvas.drawRoundRect(
            RectF(
                cardRect.left + 6f,
                cardRect.top + 12f,
                cardRect.right + 6f,
                cardRect.bottom + 12f
            ),
            44f,
            44f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#185A4230") }
        )
        canvas.drawRoundRect(
            cardRect,
            44f,
            44f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        )

        val left = outer + padding
        val right = WIDTH - outer - padding
        var cursorY = cardTop + padding

        val pillText = note.category
        val pillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 26f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val pillRect = RectF(
            left,
            cursorY,
            left + pillPaint.measureText(pillText) + 40f,
            cursorY + pillHeight
        )
        canvas.drawRoundRect(
            pillRect,
            pillHeight / 2,
            pillHeight / 2,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F6E8DA") }
        )
        canvas.drawText(pillText, pillRect.left + 20f, pillRect.centerY() + 9f, pillPaint)

        val dateText = note.displayDate
        canvas.drawText(
            dateText,
            right - metaPaint.measureText(dateText),
            pillRect.centerY() + 10f,
            metaPaint
        )

        cursorY += pillHeight + gapPillTitle
        canvas.save()
        canvas.translate(left, cursorY)
        titleLayout.draw(canvas)
        canvas.restore()
        cursorY += titleLayout.height + gapTitleMeta

        canvas.drawText("记录于 $dateText", left, cursorY + 28f, metaPaint)
        cursorY += metaHeight + gapMetaDivider

        canvas.drawLine(
            left,
            cursorY,
            right,
            cursorY,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F0E5DA")
                strokeWidth = 2f
            }
        )
        cursorY += dividerHeight + gapDividerBody

        if (bodyLayout != null) {
            canvas.save()
            canvas.translate(left, cursorY)
            bodyLayout.draw(canvas)
            canvas.restore()
            cursorY += bodyLayout.height + gapBodyBrand
        }

        drawBrand(context, canvas, left, cursorY, right)

        return bitmap
    }

    private fun buildLayout(
        text: String,
        paint: TextPaint,
        width: Int,
        lineSpacing: Float,
        maxLines: Int
    ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setLineSpacing(lineSpacing, 1f)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setMaxLines(maxLines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()

    private fun plainText(content: String): String = content.lines()
        .joinToString("\n") { line ->
            NoteEditText.AUDIO_TOKEN_REGEX.replace(line, "")
                .removePrefix(NoteEditText.BULLET_PREFIX)
                .removePrefix(NoteEditText.CHECKBOX_CHECKED + " ")
                .removePrefix(NoteEditText.CHECKBOX_UNCHECKED + " ")
        }
        .trim()

    private fun drawBrand(
        context: Context,
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float
    ) {
        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F2D06B")
        }
        canvas.drawRoundRect(
            RectF(left, top, left + 36f, top + 36f),
            9f,
            9f,
            iconPaint
        )
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#A98B3E")
            strokeWidth = 3f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(left + 9f, top + 12f, left + 27f, top + 12f, linePaint)
        canvas.drawLine(left + 9f, top + 21f, left + 22f, top + 21f, linePaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8C7D6B")
            textSize = 30f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        canvas.drawText("晚风手记", left + 50f, top + 27f, brandPaint)

        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B4A797")
            textSize = 24f
        }
        val tag = "记录每一个瞬间"
        canvas.drawText(tag, right - tagPaint.measureText(tag), top + 26f, tagPaint)
    }
}
