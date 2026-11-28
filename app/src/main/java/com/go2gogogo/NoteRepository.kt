package com.go2gogogo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class NoteRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<Note> {
        val raw = prefs.getString(KEY_NOTES, null) ?: return emptyList()
        return decode(raw)
    }

    /** 把 JSON 字符串解析为笔记列表，供备份导入复用 */
    fun decode(raw: String): List<Note> = runCatching {
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                add(parseNote(array.getJSONObject(i)))
            }
        }
    }.getOrDefault(emptyList())
        .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt })

    /** 用导入的数据整体替换现有笔记 */
    fun replaceAll(notes: List<Note>) = write(notes)

    /** 把笔记序列化为 JSON，供备份导出使用 */
    fun encode(notes: List<Note>): String {
        val array = JSONArray()
        notes.forEach { note ->
            array.put(JSONObject().apply {
                put("id", note.id)
                put("content", note.content)
                put("updatedAt", note.updatedAt)
                put("pinned", note.pinned)
                put("category", note.category)
                put("audios", JSONArray().apply {
                    note.audios.forEach { audio ->
                        put(JSONObject().apply {
                            put("id", audio.id)
                            put("path", audio.path)
                            put("durationMs", audio.durationMs)
                            put("createdAt", audio.createdAt)
                        })
                    }
                })
            })
        }
        return array.toString()
    }

    fun find(id: Long): Note? = load().firstOrNull { it.id == id }

    fun save(note: Note) {
        val notes = load().toMutableList()
        val index = notes.indexOfFirst { it.id == note.id }
        if (index >= 0) notes[index] = note else notes.add(note)
        write(notes)
    }

    fun delete(id: Long) {
        write(load().filterNot { it.id == id })
    }

    private fun parseNote(item: JSONObject): Note {
        val audios = mutableListOf<AudioAttachment>()
        val audioArray = item.optJSONArray("audios")
        if (audioArray != null) {
            for (i in 0 until audioArray.length()) {
                val audio = audioArray.optJSONObject(i) ?: continue
                audios.add(
                    AudioAttachment(
                        id = audio.optLong("id"),
                        path = audio.optString("path"),
                        durationMs = audio.optLong("durationMs"),
                        createdAt = audio.optLong("createdAt")
                    )
                )
            }
        }
        return Note(
            id = item.getLong("id"),
            content = item.optString("content"),
            updatedAt = item.optLong("updatedAt"),
            pinned = item.optBoolean("pinned", false),
            category = item.optString("category", Note.CATEGORY_UNCATEGORIZED)
                .ifBlank { Note.CATEGORY_UNCATEGORIZED },
            audios = audios
        )
    }

    private fun write(notes: List<Note>) {
        prefs.edit().putString(KEY_NOTES, encode(notes)).apply()
    }

    private companion object {
        const val PREFS_NAME = "notes_store"
        const val KEY_NOTES = "notes"
    }
}
