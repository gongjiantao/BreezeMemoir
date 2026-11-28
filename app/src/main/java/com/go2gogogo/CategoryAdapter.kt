package com.go2gogogo

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** 笔记本页的分类列表 */
class CategoryAdapter(
    private val onCategoryClick: (String) -> Unit,
    private val onMoreClick: (CategoryItem, View) -> Unit
) : RecyclerView.Adapter<CategoryAdapter.CategoryViewHolder>() {

    data class CategoryItem(
        val name: String,
        val count: Int,
        val iconRes: Int
    )

    private var items: List<CategoryItem> = emptyList()

    fun submit(newItems: List<CategoryItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CategoryViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_category, parent, false)
        return CategoryViewHolder(view)
    }

    override fun onBindViewHolder(holder: CategoryViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class CategoryViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val icon: ImageView = itemView.findViewById(R.id.categoryIcon)
        private val name: TextView = itemView.findViewById(R.id.categoryName)
        private val count: TextView = itemView.findViewById(R.id.categoryCount)
        private val lock: ImageView = itemView.findViewById(R.id.categoryLock)
        private val more: ImageButton = itemView.findViewById(R.id.categoryMore)

        fun bind(item: CategoryItem) {
            icon.setImageResource(item.iconRes)
            name.text = item.name
            count.text = itemView.context.getString(R.string.category_note_count, item.count)

            val hasActions = item.name != Note.CATEGORY_UNCATEGORIZED
            lock.visibility = if (hasActions) View.VISIBLE else View.GONE
            more.visibility = if (hasActions) View.VISIBLE else View.GONE

            itemView.setOnClickListener { onCategoryClick(item.name) }
            more.setOnClickListener { onMoreClick(item, more) }
        }
    }

    companion object {
        fun iconFor(category: String): Int = when (category) {
            Note.CATEGORY_DIARY -> R.drawable.ic_category_book
            Note.CATEGORY_TODO -> R.drawable.ic_category_todo
            Note.CATEGORY_IDEA -> R.drawable.ic_category_idea
            Note.CATEGORY_WISH -> R.drawable.ic_category_wish
            Note.CATEGORY_PLAN -> R.drawable.ic_category_plan
            else -> R.drawable.ic_category_inbox
        }
    }
}
