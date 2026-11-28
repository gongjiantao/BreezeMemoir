package com.go2gogogo

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class NoteAdapter(
    private val onNoteClick: (Note) -> Unit,
    private val onMoreClick: (Note, View) -> Unit
) : RecyclerView.Adapter<NoteAdapter.NoteViewHolder>() {

    private var allNotes: List<Note> = emptyList()
    private var visibleNotes: List<Note> = emptyList()
    private var query: String = ""
    private var category: String? = null

    fun submit(notes: List<Note>) {
        allNotes = notes
        applyFilter()
    }

    fun filter(keyword: String) {
        query = keyword.trim()
        applyFilter()
    }

    fun setCategory(name: String?) {
        category = name
        applyFilter()
    }

    private fun applyFilter() {
        var result = allNotes
        category?.let { selected ->
            result = result.filter { it.category == selected }
        }
        if (query.isNotEmpty()) {
            result = result.filter { it.content.contains(query, ignoreCase = true) }
        }
        visibleNotes = result
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NoteViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_note, parent, false)
        return NoteViewHolder(view)
    }

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int) {
        holder.bind(visibleNotes[position])
    }

    override fun getItemCount(): Int = visibleNotes.size

    inner class NoteViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val title: TextView = itemView.findViewById(R.id.noteTitle)
        private val content: TextView = itemView.findViewById(R.id.noteContent)
        private val tag: TextView = itemView.findViewById(R.id.noteTag)
        private val date: TextView = itemView.findViewById(R.id.noteDate)
        private val pinIndicator: ImageView = itemView.findViewById(R.id.notePin)
        private val audioIndicator: ImageView = itemView.findViewById(R.id.noteAudio)
        private val moreButton: ImageButton = itemView.findViewById(R.id.noteMore)

        fun bind(note: Note) {
            title.text = note.title.ifBlank { itemView.context.getString(R.string.voice_note) }
            content.text = note.preview
            content.visibility = if (note.preview.isBlank()) View.GONE else View.VISIBLE
            tag.text = note.category
            date.text = note.displayDate
            pinIndicator.visibility = if (note.pinned) View.VISIBLE else View.GONE
            audioIndicator.visibility = if (note.hasAudio) View.VISIBLE else View.GONE
            itemView.setOnClickListener { onNoteClick(note) }
            moreButton.setOnClickListener { onMoreClick(note, moreButton) }
        }
    }
}
