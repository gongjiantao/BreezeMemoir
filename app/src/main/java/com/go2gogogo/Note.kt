package com.go2gogogo

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 笔记中的一条录音 */
data class AudioAttachment(
    val id: Long,
    val path: String,
    val durationMs: Long,
    val createdAt: Long
) {
    val displayDuration: String
        get() = formatDuration(durationMs)

    /** 形如 20261124 - 165947 */
    val displayTimestamp: String
        get() = SimpleDateFormat("yyyyMMdd - HHmmss", Locale.getDefault()).format(Date(createdAt))
}

/** 毫秒转 00:00:02 */
fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000).coerceAtLeast(0)
    return String.format(
        Locale.US,
        "%02d:%02d:%02d",
        totalSeconds / 3600,
        (totalSeconds % 3600) / 60,
        totalSeconds % 60
    )
}

data class Note(
    val id: Long,
    val content: String,
    val updatedAt: Long,
    val pinned: Boolean = false,
    val category: String = CATEGORY_UNCATEGORIZED,
    val audios: List<AudioAttachment> = emptyList()
) {
    /** 自动识别标题：取第一行非空文字（去掉列表/勾选标记与录音块） */
    val title: String
        get() = content.lineSequence()
            .map { it.cleanLine() }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

    /** 卡片摘要：标题行之后的剩余内容 */
    val preview: String
        get() {
            val lines = content.lines().map { it.cleanLine() }
            val titleIndex = lines.indexOfFirst { it.isNotBlank() }
            if (titleIndex < 0) return ""
            return lines.drop(titleIndex + 1)
                .joinToString("\n")
                .trim()
        }

    val displayDate: String
        get() = SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date(updatedAt))

    val hasAudio: Boolean
        get() = audios.isNotEmpty()

    private fun String.cleanLine(): String {
        val withoutToken = NoteEditText.AUDIO_TOKEN_REGEX.replace(this, "")
        return withoutToken.stripLineMarker().trim()
    }

    private fun String.stripLineMarker(): String = when {
        startsWith(NoteEditText.BULLET_PREFIX) -> removePrefix(NoteEditText.BULLET_PREFIX)
        startsWith(NoteEditText.CHECKBOX_CHECKED + " ") ->
            removePrefix(NoteEditText.CHECKBOX_CHECKED + " ")
        startsWith(NoteEditText.CHECKBOX_UNCHECKED + " ") ->
            removePrefix(NoteEditText.CHECKBOX_UNCHECKED + " ")
        else -> this
    }

    companion object {
        const val CATEGORY_UNCATEGORIZED = "未分类"
        const val CATEGORY_DIARY = "日记"
        const val CATEGORY_TODO = "待办"
        const val CATEGORY_IDEA = "想法"
        const val CATEGORY_WISH = "想买"
        const val CATEGORY_PLAN = "计划"

        val CATEGORIES = listOf(
            CATEGORY_UNCATEGORIZED,
            CATEGORY_IDEA,
            CATEGORY_PLAN,
            CATEGORY_DIARY,
            CATEGORY_TODO,
            CATEGORY_WISH
        )
    }
}
