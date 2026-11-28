package com.go2gogogo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.widget.OverScroller
import androidx.appcompat.widget.AppCompatEditText
import kotlin.math.abs

/**
 * 支持圆点列表、可勾选方块与正文内录音块的编辑框。
 * 方块与录音块使用 ReplacementSpan 绘制，不会改变行高。
 */
class NoteEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatEditText(context, attrs) {

    private val density = resources.displayMetrics.density
    private val markerColor = context.getColor(R.color.editor_accent)
    private val checkedTextColor = context.getColor(R.color.checked_text)
    private val cardColor = context.getColor(R.color.card_background)
    private val cardBorderColor = context.getColor(R.color.audio_card_border)
    private val secondaryColor = context.getColor(R.color.text_tertiary)
    private val checkboxSize = (20 * density).toInt()
    private val audioCardHeight = (62 * density).toInt()
    private val appliedSpans = mutableListOf<Any>()
    private var initialized = false

    /** 根据录音 id 查找录音信息，用于绘制录音块 */
    var audioProvider: ((Long) -> AudioAttachment?)? = null

    var onAudioClick: ((AudioAttachment) -> Unit)? = null
    var onAudioLongClick: ((AudioAttachment) -> Unit)? = null

    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minimumFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val scroller = OverScroller(context)
    private var velocityTracker: VelocityTracker? = null

    /** 稿纸横线：跟随正文一起滚动 */
    private val ruledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private var ruledEnabled = false
    private var ruledInset = 0f
    private val ruledBaselineGap = 2f * density
    private var audioPressRunnable: Runnable? = null
    private var pressedAudio: AudioAttachment? = null
    private var isScrolling = false
    private var downX = 0f
    private var downY = 0f

    // 播放状态：activeAudioId 为当前显示进度的录音，playingAudioId 为正在出声的录音
    private var activeAudioId: Long? = null
    private var playingAudioId: Long? = null
    private var activeProgress = 0f

    init {
        initialized = true
    }

    fun toggleBullet() {
        val editable = text ?: return
        val selection = selectionStart.coerceAtLeast(0)
        val lineStart = lineStartOf(editable, selection)
        val lineEnd = lineEndOf(editable, selection)
        val line = editable.subSequence(lineStart, lineEnd).toString()

        if (line.startsWith(BULLET_PREFIX)) {
            editable.delete(lineStart, lineStart + BULLET_PREFIX.length)
            setSelection((selection - BULLET_PREFIX.length).coerceIn(0, editable.length))
        } else {
            editable.insert(lineStart, BULLET_PREFIX)
            setSelection((selection + BULLET_PREFIX.length).coerceAtMost(editable.length))
        }
        refreshStyles()
    }

    /** 点击方块按钮：光标行没有方块则添加，已有方块则移除 */
    fun toggleCheckbox() {
        val editable = text ?: return
        val selection = selectionStart.coerceAtLeast(0)
        val lineStart = lineStartOf(editable, selection)
        val lineEnd = lineEndOf(editable, selection)
        val line = editable.subSequence(lineStart, lineEnd).toString()

        if (line.startsWith(CHECKBOX_UNCHECKED) || line.startsWith(CHECKBOX_CHECKED)) {
            val removeLength =
                if (line.length >= 2 && line[1] == ' ') 2 else 1
            editable.delete(lineStart, lineStart + removeLength)
            setSelection((selection - removeLength).coerceIn(0, editable.length))
        } else {
            editable.insert(lineStart, "$CHECKBOX_UNCHECKED ")
            setSelection((selection + CHECKBOX_PREFIX_LENGTH).coerceAtMost(editable.length))
        }
        refreshStyles()
    }

    /** 重新绘制方块、勾选行与录音块 */
    fun refreshStyles() {
        if (!initialized) return
        val editable = text ?: return
        if (BaseInputConnection.getComposingSpanStart(editable) != -1) return

        appliedSpans.forEach { editable.removeSpan(it) }
        appliedSpans.clear()

        var lineStart = 0
        while (lineStart <= editable.length) {
            val newline = editable.indexOf("\n", lineStart)
            val lineEnd = if (newline < 0) editable.length else newline
            if (lineEnd > lineStart) {
                val marker = editable[lineStart]
                if (marker == CHECKBOX_UNCHECKED_CHAR || marker == CHECKBOX_CHECKED_CHAR) {
                    val checked = marker == CHECKBOX_CHECKED_CHAR
                    appliedSpans += CheckboxSpan(
                        color = markerColor,
                        checked = checked,
                        sizePx = checkboxSize,
                        density = density
                    ).also {
                        editable.setSpan(
                            it,
                            lineStart,
                            lineStart + 1,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                    if (checked && lineEnd > lineStart + 1) {
                        appliedSpans += ForegroundColorSpan(checkedTextColor).also {
                            editable.setSpan(
                                it,
                                lineStart + 1,
                                lineEnd,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                        }
                    }
                }
            }
            if (newline < 0) break
            lineStart = newline + 1
        }

        val contentWidth = (
            (width - paddingLeft - paddingRight).takeIf { it > 0 }
                ?: (resources.displayMetrics.widthPixels - (32 * density).toInt())
            ).coerceAtLeast((200 * density).toInt())

        AUDIO_TOKEN_REGEX.findAll(editable).forEach { match ->
            val id = match.groupValues[1].toLongOrNull() ?: return@forEach
            val audio = audioProvider?.invoke(id) ?: return@forEach
            val span = AudioSpan(
                audioId = id,
                duration = audio.displayDuration,
                timestamp = audio.displayTimestamp,
                widthPx = contentWidth,
                heightPx = audioCardHeight,
                density = density,
                cardColor = cardColor,
                borderColor = cardBorderColor,
                primaryColor = markerColor,
                secondaryColor = secondaryColor
            )
            span.isPlaying = id == playingAudioId
            span.progress = if (id == activeAudioId) activeProgress else 0f
            editable.setSpan(
                span,
                match.range.first,
                match.range.last + 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            appliedSpans += span
        }
    }

    /** 刷新录音块的播放状态与进度（0~1），不重建 span，避免打断输入 */
    fun updateAudioPlayback(playingId: Long?, activeId: Long?, progress: Float) {
        activeAudioId = activeId
        playingAudioId = playingId
        activeProgress = progress
        // 直接改动 span 内部状态时部分机型不会重绘，重建 span 可确保刷新
        refreshStyles()
        invalidate()
    }

    override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        refreshStyles()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) post { refreshStyles() }
    }

    override fun onDraw(canvas: Canvas) {
        if (ruledEnabled) drawRuledPaper(canvas)
        super.onDraw(canvas)
    }

    /** 开启稿纸横线，横线按排版行位置绘制，随内容滚动 */
    fun setRuledPaper(lineColor: Int, insetPx: Float) {
        ruledPaint.color = lineColor
        ruledInset = insetPx
        ruledEnabled = true
        invalidate()
    }

    private fun drawRuledPaper(canvas: Canvas) {
        val layout = layout ?: return
        if (layout.lineCount == 0) return
        val startX = compoundPaddingLeft + ruledInset
        val endX = width - compoundPaddingRight - ruledInset
        if (endX <= startX) return

        val offset = totalPaddingTop - scrollY
        val first = layout.getLineForVertical(scrollY)
        val last = layout.getLineForVertical(scrollY + height)
        var lastY = 0f
        for (i in first..last) {
            val y = layout.getLineBaseline(i) + offset + ruledBaselineGap
            canvas.drawLine(startX, y, endX, y, ruledPaint)
            lastY = y
        }
        // 正文不足一屏时，按行距把横线补齐到页面底部
        val lineHeight = paint.fontMetrics.let { it.descent - it.ascent } + lineSpacingExtra
        var y = lastY + lineHeight
        while (y < height - paddingBottom) {
            canvas.drawLine(startX, y, endX, y, ruledPaint)
            y += lineHeight
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val tracker = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
        tracker.addMovement(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                isScrolling = false
                val audio = audioAt(event.x, event.y)
                if (audio != null) {
                    pressedAudio = audio
                    downX = event.x
                    downY = event.y
                    val runnable = Runnable {
                        val target = pressedAudio ?: return@Runnable
                        audioPressRunnable = null
                        onAudioLongClick?.invoke(target)
                        pressedAudio = null
                    }
                    audioPressRunnable = runnable
                    postDelayed(runnable, longPressTimeout)
                    return true
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (pressedAudio != null) {
                    if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                        cancelAudioPress()
                    }
                    return true
                }
                // 滑动页面时隐藏光标，只有点击才显示
                if (!isScrolling &&
                    (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)
                ) {
                    isScrolling = true
                    isCursorVisible = false
                }
            }

            MotionEvent.ACTION_UP -> {
                val pressed = pressedAudio
                if (pressed != null) {
                    val wasLongPress = audioPressRunnable == null
                    cancelAudioPress()
                    recycleTracker()
                    if (!wasLongPress) onAudioClick?.invoke(pressed)
                    return true
                }
                if (!isScrolling && isFocused) isCursorVisible = true
                isScrolling = false
                val offset = getOffsetForPosition(event.x, event.y)
                if (toggleCheckboxAt(offset) || toggleCheckboxAt(offset - 1)) {
                    recycleTracker()
                    return true
                }
                startFlingIfNeeded(tracker)
                recycleTracker()
            }

            MotionEvent.ACTION_CANCEL -> {
                recycleTracker()
                scroller.forceFinished(true)
                if (pressedAudio != null) {
                    cancelAudioPress()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    /** 手指快速滑动后按速度继续惯性滚动 */
    private fun startFlingIfNeeded(tracker: VelocityTracker) {
        if (selectionStart != selectionEnd) return
        tracker.computeCurrentVelocity(1000)
        val velocityY = tracker.yVelocity
        if (abs(velocityY) < minimumFlingVelocity) return
        val contentHeight = (layout?.height ?: 0) + totalPaddingTop + totalPaddingBottom
        val maxScroll = (contentHeight - height).coerceAtLeast(0)
        if (maxScroll == 0) return
        scroller.fling(0, scrollY, 0, -velocityY.toInt(), 0, 0, 0, maxScroll)
        postInvalidateOnAnimation()
    }

    private fun recycleTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, scroller.currY)
            postInvalidateOnAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        cancelAudioPress()
        super.onDetachedFromWindow()
    }

    private fun cancelAudioPress() {
        audioPressRunnable?.let { removeCallbacks(it) }
        audioPressRunnable = null
        pressedAudio = null
    }

    /**
     * 按触摸坐标命中录音块。除了 token 文本本身，还把整张卡片（含上下留白）算作命中区域，
     * 避免点在卡片边缘时落到文字上、触发系统长按选中与复制。
     */
    private fun audioAt(x: Float, y: Float): AudioAttachment? {
        val editable = text ?: return null
        val spans = editable.getSpans(0, editable.length, AudioSpan::class.java)
        if (spans.isEmpty()) return null

        val layout = layout
        if (layout == null) {
            val offset = getOffsetForPosition(x, y)
            val hit = spans.firstOrNull {
                offset >= editable.getSpanStart(it) && offset < editable.getSpanEnd(it)
            } ?: return null
            return audioProvider?.invoke(hit.audioId)
        }

        // 用录音块所在行自身的绘制矩形做命中判断，避免依赖触摸点换算的行导致偏差
        val slack = 4 * density
        val hit = spans.firstOrNull { span ->
            val start = editable.getSpanStart(span)
            val line = layout.getLineForOffset(start)
            val top = layout.getLineTop(line) + totalPaddingTop - scrollY
            val bottom = layout.getLineBottom(line) + totalPaddingTop - scrollY
            val left = layout.getPrimaryHorizontal(start) + totalPaddingLeft - scrollX
            y >= top - slack && y <= bottom + slack &&
                x >= left - slack && x <= left + span.widthPx + slack
        }
        if (hit != null) return audioProvider?.invoke(hit.audioId)

        val offset = getOffsetForPosition(x, y)
        val fallback = spans.firstOrNull {
            offset >= editable.getSpanStart(it) && offset < editable.getSpanEnd(it)
        } ?: return null
        return audioProvider?.invoke(fallback.audioId)
    }

    private fun toggleCheckboxAt(index: Int): Boolean {
        val editable = text ?: return false
        if (index !in 0 until editable.length) return false
        val current = editable[index]
        if (current != CHECKBOX_UNCHECKED_CHAR && current != CHECKBOX_CHECKED_CHAR) return false

        val selection = selectionStart.coerceAtLeast(0)
        val next = if (current == CHECKBOX_UNCHECKED_CHAR) CHECKBOX_CHECKED else CHECKBOX_UNCHECKED
        editable.replace(index, index + 1, next)
        setSelection(selection.coerceIn(0, editable.length))
        refreshStyles()
        return true
    }

    private fun lineStartOf(editable: CharSequence, position: Int): Int {
        if (position <= 0) return 0
        val index = editable.toString().lastIndexOf('\n', position - 1)
        return if (index < 0) 0 else index + 1
    }

    private fun lineEndOf(editable: CharSequence, position: Int): Int {
        val index = editable.toString().indexOf('\n', position.coerceAtMost(editable.length))
        return if (index < 0) editable.length else index
    }

    companion object {
        const val BULLET_PREFIX = "• "
        const val CHECKBOX_UNCHECKED = "☐"
        const val CHECKBOX_CHECKED = "☑"
        const val AUDIO_START = '\uE000'
        const val AUDIO_END = '\uE001'

        val AUDIO_TOKEN_REGEX = Regex("\\uE000(\\d+)\\uE001")

        private const val CHECKBOX_UNCHECKED_CHAR = '☐'
        private const val CHECKBOX_CHECKED_CHAR = '☑'
        private const val CHECKBOX_PREFIX_LENGTH = 2

        fun parseAudioIds(content: CharSequence): Set<Long> =
            AUDIO_TOKEN_REGEX.findAll(content)
                .mapNotNull { it.groupValues[1].toLongOrNull() }
                .toSet()
    }
}
