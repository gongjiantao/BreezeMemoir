package com.go2gogogo

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 把笔记数据与录音文件打包成 zip，用于换机迁移或本地留档 */
object NoteBackup {

    data class Result(val noteCount: Int, val audioCount: Int, val missingAudio: Int = 0)

    fun export(context: Context, uri: Uri): Result {
        val repository = NoteRepository(context)
        val notes = repository.load()
        val json = repository.encode(notes)
        val recordings = notes.asSequence()
            .flatMap { it.audios.asSequence() }
            .map { File(it.path) }
            .filter { it.isFile }
            .distinctBy { it.name }
            .toList()

        context.contentResolver.openOutputStream(uri)?.use { stream ->
            ZipOutputStream(stream.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(ENTRY_NOTES))
                zip.write(json.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                recordings.forEach { file ->
                    zip.putNextEntry(ZipEntry(ENTRY_RECORDINGS + file.name))
                    file.inputStream().buffered().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        } ?: error("无法写入备份文件")

        return Result(notes.size, recordings.size)
    }

    fun import(context: Context, uri: Uri): Result {
        val tempDir = File(context.cacheDir, "restore").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val noteJson = extract(context, uri, tempDir) ?: error("备份文件中缺少笔记数据")
            runCatching { JSONArray(noteJson) }.getOrElse { error("备份数据无法解析") }

            val repository = NoteRepository(context)
            val rawNotes = repository.decode(noteJson)
            val targetDir = File(context.filesDir, "recordings").apply { mkdirs() }
            val extractedDir = File(tempDir, "recordings")

            var missing = 0
            val notes = rawNotes.map { note ->
                val keptIds = mutableSetOf<Long>()
                val audios = note.audios.mapNotNull { audio ->
                    val file = File(extractedDir, File(audio.path).name)
                    if (!file.isFile) {
                        missing++
                        return@mapNotNull null
                    }
                    val target = File(targetDir, file.name)
                    file.copyTo(target, overwrite = true)
                    keptIds.add(audio.id)
                    audio.copy(path = target.absolutePath)
                }
                val droppedIds = note.audios.map { it.id }.filterNot { it in keptIds }
                note.copy(
                    content = droppedIds.fold(note.content) { text, id ->
                        text.replace("${NoteEditText.AUDIO_START}$id${NoteEditText.AUDIO_END}", "")
                    },
                    audios = audios
                )
            }

            // 整体恢复：清掉备份里不存在的旧录音，避免残留占用空间
            val restoredNames = notes.flatMap { it.audios }.map { File(it.path).name }.toSet()
            targetDir.listFiles()?.forEach { file ->
                if (file.name !in restoredNames) file.delete()
            }

            repository.replaceAll(notes)
            return Result(notes.size, notes.sumOf { it.audios.size }, missing)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun extract(context: Context, uri: Uri, tempDir: File): String? {
        val notesFile = File(tempDir, ENTRY_NOTES)
        val recordingsDir = File(tempDir, "recordings").apply { mkdirs() }
        var found = false

        context.contentResolver.openInputStream(uri)?.use { stream ->
            ZipInputStream(stream.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory) {
                        when {
                            name == ENTRY_NOTES || name.endsWith("/$ENTRY_NOTES") -> {
                                notesFile.outputStream().use { zip.copyTo(it) }
                                found = true
                            }
                            name.startsWith(ENTRY_RECORDINGS) && !name.contains("..") -> {
                                val fileName = name.substringAfterLast('/')
                                if (fileName.isNotBlank()) {
                                    File(recordingsDir, fileName).outputStream().use { zip.copyTo(it) }
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } ?: error("无法读取备份文件")

        return if (found) notesFile.readText() else null
    }

    private const val ENTRY_NOTES = "notes.json"
    private const val ENTRY_RECORDINGS = "recordings/"
}
