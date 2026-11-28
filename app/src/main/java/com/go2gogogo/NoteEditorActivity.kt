package com.go2gogogo

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import java.io.File

class NoteEditorActivity : AppCompatActivity() {

    private lateinit var repository: NoteRepository
    private var noteId: Long = 0L
    private lateinit var currentNote: Note

    private lateinit var input: NoteEditText
    private lateinit var categoryButton: TextView
    private lateinit var pinButton: ImageButton
    private lateinit var recordingPanel: View
    private lateinit var recordTimer: TextView
    private lateinit var recordPauseButton: ImageButton

    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordStartAt = 0L
    private var pausedAccum = 0L
    private var pauseStartedAt = 0L
    private var isRecording = false
    private var isPaused = false
    private var pendingAudioInsertAt = -1

    private val handler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            recordTimer.text = formatDuration(currentRecordElapsed())
            if (isRecording) handler.postDelayed(this, 200)
        }
    }

    private var player: MediaPlayer? = null
    private var activeAudioId: Long? = null
    private var activeProgress = 0f

    private val playbackRunnable = object : Runnable {
        override fun run() {
            val mediaPlayer = player ?: return
            val id = activeAudioId ?: return
            val durationMs = currentNote.audios.firstOrNull { it.id == id }?.durationMs
                ?.takeIf { it > 0 }
                ?: runCatching { mediaPlayer.duration.toLong() }.getOrDefault(0L)
            val position = runCatching { mediaPlayer.currentPosition.toLong() }.getOrDefault(0L)
            activeProgress = if (durationMs > 0) {
                (position.toFloat() / durationMs).coerceIn(0f, 1f)
            } else {
                0f
            }
            syncPlaybackUi()
            if (runCatching { mediaPlayer.isPlaying }.getOrDefault(false)) {
                handler.postDelayed(this, 100)
            }
        }
    }

    private val recordPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startRecording()
            } else {
                Toast.makeText(this, R.string.record_permission_denied, Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_note_editor)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            val night = (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }

        repository = NoteRepository(this)
        noteId = intent.getLongExtra(EXTRA_NOTE_ID, System.currentTimeMillis())
        val existing = repository.find(noteId)
        currentNote = existing ?: Note(
            id = noteId,
            content = "",
            updatedAt = System.currentTimeMillis()
        )
        migrateLegacyAudios()

        val header = findViewById<View>(R.id.editorHeader)
        val toolbar = findViewById<View>(R.id.editorToolbar)
        val panel = findViewById<View>(R.id.recordingPanel)
        recordingPanel = panel
        val density = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.editorRoot)) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            header.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            toolbar.setPadding(
                systemBars.left,
                0,
                systemBars.right,
                maxOf(systemBars.bottom, ime.bottom)
            )
            panel.setPadding(
                (24 * density).toInt(),
                (26 * density).toInt(),
                (24 * density).toInt(),
                systemBars.bottom + (18 * density).toInt()
            )
            insets
        }

        findViewById<View>(R.id.marginLines).background = MarginLineDrawable(
            lineColor = ContextCompat.getColor(this, R.color.editor_margin_line),
            positions = floatArrayOf(5.5f * density, 8.2f * density),
            strokeWidth = 1.3f * density
        )

        input = findViewById(R.id.noteInput)
        // 横线间距与首行基线跟随实际字号与行距，避免文字漂浮在横线上方
        val textMetrics = input.paint.fontMetrics
        val lineGap = (textMetrics.descent - textMetrics.ascent) + input.lineSpacingExtra
        findViewById<View>(R.id.editorBody).background = RuledPaperDrawable(
            lineGap = lineGap,
            lineColor = ContextCompat.getColor(this, R.color.editor_line),
            horizontalInset = 14f * density,
            firstLineOffset = input.totalPaddingTop - textMetrics.ascent + 2f * density
        )

        categoryButton = findViewById(R.id.categoryButton)
        pinButton = findViewById(R.id.pinButton)
        recordTimer = findViewById(R.id.recordTimer)
        recordPauseButton = findViewById(R.id.recordPause)

        input.audioProvider = { id -> currentNote.audios.firstOrNull { it.id == id } }
        input.onAudioClick = { playAudio(it) }
        input.onAudioLongClick = { confirmDeleteAudio(it) }

        input.setText(currentNote.content)
        input.setSelection(0)
        input.refreshStyles()
        input.doAfterTextChanged { text ->
            val content = text?.toString().orEmpty()
            if (content == currentNote.content) return@doAfterTextChanged
            val validIds = NoteEditText.parseAudioIds(content)
            val removed = currentNote.audios.filter { it.id !in validIds }
            removed.forEach { runCatching { File(it.path).delete() } }
            currentNote = currentNote.copy(
                content = content,
                audios = currentNote.audios.filter { it.id in validIds },
                updatedAt = System.currentTimeMillis()
            )
            persist()
        }

        findViewById<ImageButton>(R.id.listButton).setOnClickListener { input.toggleBullet() }
        findViewById<ImageButton>(R.id.checklistButton).setOnClickListener { input.toggleCheckbox() }
        findViewById<ImageButton>(R.id.voiceButton).setOnClickListener { onVoiceClicked() }

        categoryButton.setOnClickListener { showCategoryMenu() }
        pinButton.setOnClickListener { togglePinned() }
        findViewById<ImageButton>(R.id.shareButton).setOnClickListener { openSharePreview() }

        findViewById<View>(R.id.recordClose).setOnClickListener { finishRecording(false) }
        findViewById<View>(R.id.recordDone).setOnClickListener { finishRecording(true) }
        recordPauseButton.setOnClickListener { toggleRecordPause() }

        updateCategoryLabel()
        updatePinButton()

        if (existing == null) {
            input.requestFocus()
            input.post {
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.ime())
            }
        } else {
            // 打开已有笔记时不自动聚焦、不显示光标，从第一行开始阅读
            input.clearFocus()
            val root = findViewById<View>(R.id.editorRoot)
            root.isFocusableInTouchMode = true
            root.requestFocus()
            input.post { input.scrollTo(0, 0) }
        }
    }

    /** 兼容旧数据：录音只存在列表中、正文没有占位符时补齐到文末 */
    private fun migrateLegacyAudios() {
        if (currentNote.audios.isEmpty()) return
        if (NoteEditText.parseAudioIds(currentNote.content).isNotEmpty()) return
        val tokens = currentNote.audios.joinToString("\n") {
            "${NoteEditText.AUDIO_START}${it.id}${NoteEditText.AUDIO_END}"
        }
        val base = currentNote.content.trimEnd()
        currentNote = currentNote.copy(
            content = if (base.isBlank()) tokens else "$base\n$tokens"
        )
        repository.save(currentNote)
    }

    private fun persist() {
        if (currentNote.content.isBlank() && currentNote.audios.isEmpty()) {
            repository.delete(noteId)
        } else {
            repository.save(currentNote)
        }
    }

    private fun updateCategoryLabel() {
        categoryButton.text = currentNote.category
    }

    private fun showCategoryMenu() {
        val selected = Note.CATEGORIES.indexOf(currentNote.category)
        ThemedPopupMenu(
            context = this,
            items = Note.CATEGORIES,
            selectedIndex = selected
        ) { index ->
            val name = Note.CATEGORIES[index]
            currentNote = currentNote.copy(
                category = name,
                updatedAt = System.currentTimeMillis()
            )
            updateCategoryLabel()
            persist()
        }.show(categoryButton)
    }

    private fun togglePinned() {
        currentNote = currentNote.copy(
            pinned = !currentNote.pinned,
            updatedAt = System.currentTimeMillis()
        )
        updatePinButton()
        persist()
    }

    private fun updatePinButton() {
        val colorRes = if (currentNote.pinned) R.color.pin_active else R.color.pin_inactive
        pinButton.imageTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, colorRes))
        pinButton.contentDescription = getString(
            if (currentNote.pinned) R.string.unpin_note else R.string.pin_note
        )
    }

    private fun openSharePreview() {
        if (currentNote.content.isBlank() && currentNote.audios.isEmpty()) {
            Toast.makeText(this, R.string.share_empty_note, Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent(this, SharePreviewActivity::class.java)
                .putExtra(SharePreviewActivity.EXTRA_NOTE_ID, noteId)
        )
    }

    // ---------- 录音 ----------

    private fun onVoiceClicked() {
        if (isRecording) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startRecording()
        } else {
            recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startRecording() {
        if (isRecording) return
        stopPlayback()
        pendingAudioInsertAt = if (input.hasFocus()) input.selectionStart else -1

        val dir = File(filesDir, "recordings").apply { mkdirs() }
        val file = File(dir, "rec_${System.currentTimeMillis()}.m4a")

        val mediaRecorder = MediaRecorder()
        try {
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mediaRecorder.setAudioEncodingBitRate(128_000)
            mediaRecorder.setAudioSamplingRate(44_100)
            mediaRecorder.setOutputFile(file.absolutePath)
            mediaRecorder.prepare()
            mediaRecorder.start()
        } catch (e: Exception) {
            runCatching { mediaRecorder.release() }
            file.delete()
            Toast.makeText(this, R.string.record_failed, Toast.LENGTH_SHORT).show()
            return
        }

        recorder = mediaRecorder
        recordingFile = file
        isRecording = true
        isPaused = false
        recordStartAt = SystemClock.elapsedRealtime()
        pausedAccum = 0L

        input.clearFocus()
        WindowCompat.getInsetsController(window, window.decorView)
            .hide(WindowInsetsCompat.Type.ime())
        recordPauseButton.setImageResource(R.drawable.ic_pause)
        recordTimer.text = formatDuration(0)
        recordingPanel.visibility = View.VISIBLE
        handler.removeCallbacks(timerRunnable)
        handler.post(timerRunnable)
    }

    private fun currentRecordElapsed(): Long {
        if (!isRecording) return 0L
        val now = if (isPaused) pauseStartedAt else SystemClock.elapsedRealtime()
        return (now - recordStartAt - pausedAccum).coerceAtLeast(0L)
    }

    private fun toggleRecordPause() {
        if (!isRecording) return
        val mediaRecorder = recorder ?: return
        if (isPaused) {
            runCatching { mediaRecorder.resume() }
            pausedAccum += SystemClock.elapsedRealtime() - pauseStartedAt
            isPaused = false
            recordPauseButton.setImageResource(R.drawable.ic_pause)
        } else {
            runCatching { mediaRecorder.pause() }
            pauseStartedAt = SystemClock.elapsedRealtime()
            isPaused = true
            recordPauseButton.setImageResource(R.drawable.ic_play_arrow)
        }
        recordTimer.text = formatDuration(currentRecordElapsed())
    }

    /** 结束录音；save 为 true 时保存并插入录音块，否则丢弃 */
    private fun finishRecording(save: Boolean) {
        if (!isRecording) {
            recordingPanel.visibility = View.GONE
            return
        }
        val duration = currentRecordElapsed()
        val file = recordingFile
        val mediaRecorder = recorder
        var stopped = true
        try {
            mediaRecorder?.stop()
        } catch (e: Exception) {
            stopped = false
        }
        runCatching { mediaRecorder?.release() }
        recorder = null
        recordingFile = null
        isRecording = false
        isPaused = false
        handler.removeCallbacks(timerRunnable)
        recordingPanel.visibility = View.GONE

        if (!save) {
            file?.delete()
            pendingAudioInsertAt = -1
            return
        }
        if (!stopped || file == null || !file.exists() || file.length() == 0L) {
            file?.delete()
            pendingAudioInsertAt = -1
            Toast.makeText(this, R.string.record_failed, Toast.LENGTH_SHORT).show()
            return
        }

        val now = System.currentTimeMillis()
        val audio = AudioAttachment(
            id = now,
            path = file.absolutePath,
            durationMs = duration,
            createdAt = now
        )
        currentNote = currentNote.copy(
            audios = currentNote.audios + audio,
            updatedAt = now
        )
        val insertAt = pendingAudioInsertAt
        pendingAudioInsertAt = -1
        insertAudioToken(audio.id, insertAt)
        persist()
    }

    /** 把录音占位符插入到光标位置；没有聚焦时追加到文末 */
    private fun insertAudioToken(audioId: Long, requestedPosition: Int) {
        val editable = input.text ?: return
        val length = editable.length
        val position = if (requestedPosition in 0..length) requestedPosition else length
        val content = editable.toString()
        val lineStart = if (position == 0) {
            0
        } else {
            content.lastIndexOf('\n', position - 1).let { if (it < 0) 0 else it + 1 }
        }
        val lineEnd = content.indexOf('\n', position).let { if (it < 0) length else it }
        val before = content.substring(lineStart, position)
        val after = content.substring(position, lineEnd)
        val prefix = if (before.isNotBlank()) "\n" else ""
        val suffix = if (after.isNotBlank()) "\n" else ""
        val token = "$prefix${NoteEditText.AUDIO_START}$audioId${NoteEditText.AUDIO_END}$suffix"

        editable.insert(position, token)
        input.setSelection((position + token.length).coerceAtMost(editable.length))
        input.refreshStyles()
    }

    private fun playAudio(audio: AudioAttachment) {
        // 再次点击同一条录音：暂停 / 继续
        player?.let { current ->
            if (activeAudioId == audio.id) {
                if (runCatching { current.isPlaying }.getOrDefault(false)) {
                    runCatching { current.pause() }
                    handler.removeCallbacks(playbackRunnable)
                } else {
                    runCatching { current.start() }
                    handler.post(playbackRunnable)
                }
                syncPlaybackUi()
                return
            }
        }

        stopPlayback()
        if (!File(audio.path).exists()) {
            Toast.makeText(this, R.string.record_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val mediaPlayer = MediaPlayer()
        try {
            mediaPlayer.setDataSource(audio.path)
            mediaPlayer.prepare()
            mediaPlayer.setOnCompletionListener { stopPlayback() }
            mediaPlayer.start()
        } catch (e: Exception) {
            runCatching { mediaPlayer.release() }
            Toast.makeText(this, R.string.record_failed, Toast.LENGTH_SHORT).show()
            return
        }
        player = mediaPlayer
        activeAudioId = audio.id
        activeProgress = 0f
        handler.post(playbackRunnable)
        syncPlaybackUi()
    }

    private fun syncPlaybackUi() {
        val id = activeAudioId
        if (id == null) {
            input.updateAudioPlayback(null, null, 0f)
            return
        }
        val playing = runCatching { player?.isPlaying }.getOrNull() == true
        input.updateAudioPlayback(if (playing) id else null, id, activeProgress)
    }

    private fun stopPlayback() {
        handler.removeCallbacks(playbackRunnable)
        player?.let {
            runCatching { if (it.isPlaying) it.stop() }
            runCatching { it.release() }
        }
        player = null
        activeAudioId = null
        activeProgress = 0f
        input.updateAudioPlayback(null, null, 0f)
    }

    private fun confirmDeleteAudio(audio: AudioAttachment) {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_delete_audio)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.findViewById<View>(R.id.dialogCancel).setOnClickListener { dialog.dismiss() }
        dialog.findViewById<View>(R.id.dialogConfirm).setOnClickListener {
            dialog.dismiss()
            removeAudio(audio)
        }
        dialog.show()
        val width = (resources.displayMetrics.widthPixels * 0.82f).toInt()
        dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun removeAudio(audio: AudioAttachment) {
        if (activeAudioId == audio.id) stopPlayback()
        val editable = input.text ?: return
        val match = NoteEditText.AUDIO_TOKEN_REGEX.findAll(editable)
            .firstOrNull { it.groupValues[1].toLongOrNull() == audio.id }
        if (match != null) {
            editable.delete(match.range.first, match.range.last + 1)
        }
        runCatching { File(audio.path).delete() }
        // 删除换行符后可能留下空行，交给文本变化统一保存
        input.refreshStyles()
    }

    override fun onStop() {
        super.onStop()
        if (isRecording) finishRecording(false)
        stopPlayback()
    }

    companion object {
        const val EXTRA_NOTE_ID = "note_id"
    }
}
