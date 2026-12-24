package com.cangjievoice.ime.clipboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.cangjievoice.ime.R

class ClipboardAdapter(
    private val onPaste: (ClipboardItem) -> Unit,
    private val onTogglePin: (ClipboardItem) -> Unit,
    private val onDelete: (ClipboardItem) -> Unit,
) : RecyclerView.Adapter<ClipboardAdapter.ClipViewHolder>() {

    private var items: List<ClipboardItem> = emptyList()

    fun submitList(newItems: List<ClipboardItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ClipViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_clipboard_card, parent, false)
        return ClipViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ClipViewHolder, position: Int) {
        holder.bind(items[position])
    }

    inner class ClipViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val previewText: TextView = itemView.findViewById(R.id.tvClipPreview)
        private val pinBtn: ImageButton = itemView.findViewById(R.id.btnClipPin)
        private val deleteBtn: ImageButton = itemView.findViewById(R.id.btnClipDelete)

        fun bind(item: ClipboardItem) {
            previewText.text = item.text.trim()
            val pinColor = ContextCompat.getColor(
                itemView.context,
                if (item.isPinned) R.color.accent_blue else R.color.text_secondary
            )
            pinBtn.setColorFilter(pinColor)
            pinBtn.contentDescription = if (item.isPinned) "取消釘選" else "釘選"

            itemView.setBackgroundResource(
                if (item.isPinned) R.drawable.bg_clip_card_pinned else R.drawable.bg_clip_card
            )

            itemView.setOnClickListener { onPaste(item) }
            pinBtn.setOnClickListener { onTogglePin(item) }
            deleteBtn.setOnClickListener { onDelete(item) }
        }
    }
}
