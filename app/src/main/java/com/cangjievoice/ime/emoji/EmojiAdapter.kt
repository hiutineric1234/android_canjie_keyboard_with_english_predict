package com.cangjievoice.ime.emoji

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.cangjievoice.ime.R

class EmojiAdapter(
    private val onEmojiClick: (String) -> Unit,
) : RecyclerView.Adapter<EmojiAdapter.VH>() {

    private var items: List<String> = emptyList()

    fun submitList(newItems: List<String>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val tv = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_emoji, parent, false) as TextView
        return VH(tv)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val emoji = items[position]
        holder.tv.text = emoji
        holder.tv.setOnClickListener { onEmojiClick(emoji) }
    }

    class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
}
