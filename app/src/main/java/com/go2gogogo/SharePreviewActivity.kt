package com.go2gogogo

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File

/** 分享预览：展示生成的笔记图片，支持保存到相册或分享到其他应用 */
class SharePreviewActivity : AppCompatActivity() {

    private var bitmap: Bitmap? = null
    private var noteId: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_share_preview)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            val night = (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }

        val header = findViewById<View>(R.id.shareHeader)
        val actions = findViewById<LinearLayout>(R.id.shareActions)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.shareRoot)) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            header.setPadding(header.paddingStart, systemBars.top, header.paddingEnd, 0)
            actions.setPadding(
                actions.paddingStart,
                actions.paddingTop,
                actions.paddingEnd,
                systemBars.bottom + (16 * resources.displayMetrics.density).toInt()
            )
            insets
        }

        noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L)
        val note = NoteRepository(this).find(noteId)
        if (note == null || (note.content.isBlank() && note.audios.isEmpty())) {
            Toast.makeText(this, R.string.share_empty_note, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val image = ShareImageRenderer.render(this, note)
        bitmap = image
        findViewById<ImageView>(R.id.shareImage).setImageBitmap(image)

        findViewById<View>(R.id.saveButton).setOnClickListener { saveToGallery() }
        findViewById<View>(R.id.shareAppButton).setOnClickListener { shareToApps() }
    }

    private fun saveToGallery() {
        val image = bitmap ?: return
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "memo_${noteId}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/晚风手记"
            )
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            Toast.makeText(this, R.string.save_failed, Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            contentResolver.openOutputStream(uri)?.use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }.onSuccess {
            Toast.makeText(this, R.string.saved_to_gallery, Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(this, R.string.save_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareToApps() {
        val image = bitmap ?: return
        runCatching {
            val dir = File(cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "memo_${noteId}.png")
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        }.onSuccess { uri ->
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, getString(R.string.share_to_apps)))
        }.onFailure {
            Toast.makeText(this, R.string.share_failed, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val EXTRA_NOTE_ID = "share_note_id"
    }
}
