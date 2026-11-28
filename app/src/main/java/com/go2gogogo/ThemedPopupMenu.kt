package com.go2gogogo

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat

/** 与 App 主题一致的轻量弹出菜单：白色圆角卡片 + 主题色文字 */
class ThemedPopupMenu(
    private val context: Context,
    private val items: List<String>,
    private val selectedIndex: Int = -1,
    private val destructiveIndex: Int = -1,
    private val onSelect: (Int) -> Unit
) {
    private val density = context.resources.displayMetrics.density
    private var popup: PopupWindow? = null

    fun show(anchor: View) {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }

        items.forEachIndexed { index, label ->
            val colorRes = when {
                index == destructiveIndex -> R.color.record_pause
                index == selectedIndex -> R.color.editor_accent
                else -> R.color.text_primary
            }
            val item = TextView(context).apply {
                text = label
                textSize = 15f
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), 0, dp(20), 0)
                layoutParams = LinearLayout.LayoutParams(dp(168), dp(46))
                setTextColor(ContextCompat.getColor(context, colorRes))
                if (index == selectedIndex) {
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                }
                background = ContextCompat.getDrawable(context, R.drawable.bg_popup_item)
                setOnClickListener {
                    popup?.dismiss()
                    onSelect(index)
                }
            }
            container.addView(item)
        }

        val window = PopupWindow(
            container,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            setBackgroundDrawable(ContextCompat.getDrawable(context, R.drawable.bg_popup_menu))
            isOutsideTouchable = true
            elevation = 10f * density
        }
        popup = window
        // 锚点靠右时右对齐，避免超出屏幕；靠左时左对齐，菜单自然展开
        val location = IntArray(2)
        anchor.getLocationOnScreen(location)
        val screenWidth = context.resources.displayMetrics.widthPixels
        val alignEnd = location[0] + anchor.width / 2 > screenWidth / 2
        val xOffset = if (alignEnd) anchor.width - dp(168) else 0
        window.showAsDropDown(anchor, xOffset, dp(6))
    }

    fun dismiss() {
        popup?.dismiss()
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
