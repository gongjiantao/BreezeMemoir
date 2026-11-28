package com.go2gogogo

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var repository: NoteRepository
    private lateinit var noteAdapter: NoteAdapter
    private lateinit var categoryAdapter: CategoryAdapter
    private var notes: List<Note> = emptyList()

    private lateinit var tabTimeline: TextView
    private lateinit var tabNotebook: TextView
    private lateinit var notesList: RecyclerView
    private lateinit var categoryList: RecyclerView
    private var showingNotebook = false

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            uri?.let { startExport(it) }
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { confirmImport(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyNightMode()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            val night = isNightMode()
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
        val header = findViewById<View>(R.id.headerBar)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            header.setPadding(0, systemBars.top, 0, 0)
            insets
        }

        repository = NoteRepository(this)

        tabTimeline = findViewById(R.id.tabTimeline)
        tabNotebook = findViewById(R.id.tabNotebook)
        notesList = findViewById(R.id.notesList)
        categoryList = findViewById(R.id.categoryList)

        noteAdapter = NoteAdapter(
            onNoteClick = { openEditor(it.id) },
            onMoreClick = { note, anchor -> showNoteMenu(note, anchor) }
        )
        notesList.layoutManager =
            StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
        notesList.adapter = noteAdapter

        categoryAdapter = CategoryAdapter(
            onCategoryClick = { selectCategory(it) },
            onMoreClick = { item, anchor -> showCategoryMenu(item, anchor) }
        )
        categoryList.layoutManager = LinearLayoutManager(this)
        categoryList.adapter = categoryAdapter

        tabTimeline.setOnClickListener { showTimeline(resetFilter = true) }
        tabNotebook.setOnClickListener { showNotebook() }

        findViewById<ImageButton>(R.id.addButton).setOnClickListener {
            openEditor(System.currentTimeMillis())
        }
        findViewById<ImageButton>(R.id.settingsButton).setOnClickListener {
            showSettingsMenu(it)
        }

        findViewById<EditText>(R.id.searchInput).doAfterTextChanged {
            noteAdapter.filter(it?.toString().orEmpty())
        }

        updateTabStyles()
        maybeShowPrivacyConsent()
    }

    private fun maybeShowPrivacyConsent() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_PRIVACY_AGREED, false)) {
            bootstrapLocalContent()
            return
        }

        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_privacy_consent)
        dialog.setCancelable(false)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (resources.displayMetrics.widthPixels * 0.86f).toInt(),
                android.view.WindowManager.LayoutParams.WRAP_CONTENT
            )
        }
        dialog.findViewById<View>(R.id.privacyLink).setOnClickListener {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }
        dialog.findViewById<View>(R.id.privacyAgree).setOnClickListener {
            prefs.edit().putBoolean(KEY_PRIVACY_AGREED, true).apply()
            dialog.dismiss()
            bootstrapLocalContent()
        }
        dialog.findViewById<View>(R.id.privacyDisagree).setOnClickListener {
            dialog.dismiss()
            finishAffinity()
        }
        dialog.show()
    }

    /** 首次使用时生成一篇「致用户」，用户删除后不再重复生成 */
    private fun ensureWelcomeNote() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_WELCOME_ADDED, false)) return
        prefs.edit().putBoolean(KEY_WELCOME_ADDED, true).apply()
        if (repository.load().isNotEmpty()) return

        val now = System.currentTimeMillis()
        repository.save(
            Note(
                id = now,
                content = getString(R.string.welcome_note_content),
                updatedAt = now
            )
        )
    }

    /** 把旧版「致用户」正文升级为新版文案 */
    private fun migrateWelcomeNote() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_WELCOME_REFRESHED, false)) return
        prefs.edit().putBoolean(KEY_WELCOME_REFRESHED, true).apply()
        val old = repository.load().firstOrNull {
            it.content.startsWith("致用户") && it.content.contains("愿你有记录生活的耐心")
        } ?: return
        repository.save(old.copy(content = getString(R.string.welcome_note_content)))
    }

    private fun bootstrapLocalContent() {
        ensureWelcomeNote()
        migrateWelcomeNote()
        notes = repository.load()
        noteAdapter.submit(notes)
        updateCategories()
    }

    override fun onResume() {
        super.onResume()
        notes = repository.load()
        noteAdapter.submit(notes)
        updateCategories()
    }

    private fun showTimeline(resetFilter: Boolean) {
        showingNotebook = false
        notesList.visibility = View.VISIBLE
        categoryList.visibility = View.GONE
        if (resetFilter) noteAdapter.setCategory(null)
        updateTabStyles()
    }

    private fun showNotebook() {
        showingNotebook = true
        notesList.visibility = View.GONE
        categoryList.visibility = View.VISIBLE
        updateCategories()
        updateTabStyles()
    }

    private fun selectCategory(name: String) {
        noteAdapter.setCategory(name)
        showTimeline(resetFilter = false)
        notesList.scrollToPosition(0)
    }

    private fun updateCategories() {
        categoryAdapter.submit(
            Note.CATEGORIES.map { name ->
                CategoryAdapter.CategoryItem(
                    name = name,
                    count = notes.count { it.category == name },
                    iconRes = CategoryAdapter.iconFor(name)
                )
            }
        )
    }

    private fun updateTabStyles() {
        val activeColor = ContextCompat.getColor(this, R.color.text_primary)
        val inactiveColor = ContextCompat.getColor(this, R.color.text_tab_inactive)
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val normal = Typeface.create("sans-serif", Typeface.NORMAL)

        tabTimeline.setTextSize(if (showingNotebook) 17f else 25f)
        tabTimeline.typeface = if (showingNotebook) normal else medium
        tabTimeline.setTextColor(if (showingNotebook) inactiveColor else activeColor)

        tabNotebook.setTextSize(if (showingNotebook) 25f else 17f)
        tabNotebook.typeface = if (showingNotebook) medium else normal
        tabNotebook.setTextColor(if (showingNotebook) activeColor else inactiveColor)
    }

    private fun openEditor(noteId: Long) {
        startActivity(
            Intent(this, NoteEditorActivity::class.java)
                .putExtra(NoteEditorActivity.EXTRA_NOTE_ID, noteId)
        )
    }

    private fun showNoteMenu(note: Note, anchor: View) {
        ThemedPopupMenu(
            context = this,
            items = listOf(getString(R.string.delete_note)),
            destructiveIndex = 0
        ) {
            repository.delete(note.id)
            notes = repository.load()
            noteAdapter.submit(notes)
            updateCategories()
        }.show(anchor)
    }

    private fun showCategoryMenu(item: CategoryAdapter.CategoryItem, anchor: View) {
        ThemedPopupMenu(
            context = this,
            items = listOf(item.name)
        ) {
            selectCategory(item.name)
        }.show(anchor)
    }

    private fun showSettingsMenu(anchor: View) {
        ThemedPopupMenu(
            context = this,
            items = listOf(
                getString(R.string.backup_export),
                getString(R.string.backup_import),
                getString(R.string.appearance),
                getString(R.string.settings_privacy),
                getString(R.string.settings_about)
            )
        ) { index ->
            when (index) {
                0 -> {
                    if (notes.isEmpty()) {
                        Toast.makeText(
                            this@MainActivity, R.string.backup_empty, Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        exportBackupLauncher.launch(backupFileName())
                    }
                }
                1 -> importBackupLauncher.launch(
                    arrayOf(
                        "application/zip",
                        "application/octet-stream",
                        "application/x-zip-compressed"
                    )
                )
                2 -> showThemeMenu(anchor)
                3 -> startActivity(Intent(this, PrivacyPolicyActivity::class.java))
                else -> startActivity(Intent(this, AboutActivity::class.java))
            }
        }.show(anchor)
    }

    private fun showThemeMenu(anchor: View) {
        val current = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        val selected = when (current) {
            AppCompatDelegate.MODE_NIGHT_NO -> 1
            AppCompatDelegate.MODE_NIGHT_YES -> 2
            else -> 0
        }
        val items = listOf(
            getString(R.string.theme_follow_system),
            getString(R.string.theme_light),
            getString(R.string.theme_dark)
        )
        ThemedPopupMenu(
            context = this,
            items = items,
            selectedIndex = selected
        ) { index ->
            val mode = when (index) {
                1 -> AppCompatDelegate.MODE_NIGHT_NO
                2 -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt(KEY_NIGHT_MODE, mode)
                .apply()
            AppCompatDelegate.setDefaultNightMode(mode)
        }.show(anchor)
    }

    private fun applyNightMode() {
        val mode = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    private fun isNightMode(): Boolean =
        (resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun backupFileName(): String =
        "memo_backup_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}.zip"

    private fun startExport(uri: Uri) {
        Toast.makeText(this, R.string.backup_exporting, Toast.LENGTH_SHORT).show()
        Thread {
            val result = runCatching { NoteBackup.export(this, uri) }
            runOnUiThread {
                result.onSuccess {
                    Toast.makeText(
                        this,
                        getString(R.string.backup_export_done, it.noteCount, it.audioCount),
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure {
                    Toast.makeText(this, R.string.backup_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun confirmImport(uri: Uri) {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_delete_audio)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.findViewById<TextView>(R.id.dialogTitle).text = getString(R.string.backup_import)
        dialog.findViewById<TextView>(R.id.dialogMessage).text =
            getString(R.string.backup_import_confirm)
        dialog.findViewById<TextView>(R.id.dialogConfirm).text =
            getString(R.string.backup_import_action)
        dialog.findViewById<View>(R.id.dialogCancel).setOnClickListener { dialog.dismiss() }
        dialog.findViewById<View>(R.id.dialogConfirm).setOnClickListener {
            dialog.dismiss()
            startImport(uri)
        }
        dialog.show()
        val width = (resources.displayMetrics.widthPixels * 0.82f).toInt()
        dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun startImport(uri: Uri) {
        Toast.makeText(this, R.string.backup_importing, Toast.LENGTH_SHORT).show()
        Thread {
            val result = runCatching { NoteBackup.import(this, uri) }
            runOnUiThread {
                result.onSuccess {
                    notes = repository.load()
                    noteAdapter.submit(notes)
                    updateCategories()
                    Toast.makeText(
                        this,
                        getString(R.string.backup_import_done, it.noteCount),
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure {
                    Toast.makeText(this, R.string.backup_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private companion object {
        const val PREFS = "app_prefs"
        const val KEY_NIGHT_MODE = "night_mode_v2"
        const val KEY_PRIVACY_AGREED = "privacy_agreed"
        const val KEY_WELCOME_ADDED = "welcome_note_added"
        const val KEY_WELCOME_REFRESHED = "welcome_note_refreshed"
    }
}
