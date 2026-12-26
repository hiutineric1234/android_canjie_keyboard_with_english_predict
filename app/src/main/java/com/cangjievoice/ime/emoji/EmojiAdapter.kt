package com.cangjievoice.ime.emoji

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.cangjievoice.ime.R
import com.cangjievoice.ime.databinding.ItemEmojiBinding

internal class EmojiAdapter(
    private val accent: Int,
    private val select: (String) -> Unit,
    private val openTones: (String) -> Unit,
) : RecyclerView.Adapter<EmojiAdapter.VH>() {
    var assets: EmojiAssets? = null
    val catalog get() = assets?.catalog
    var inTonePicker = false
    private var items = emptyList<String>()
    val largeTones get() = inTonePicker && items.size == 6

    fun submitList(newItems: List<String>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemEmojiBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.toneHint.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(accent)
        }
        return VH(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) = with(holder.binding) {
        val emoji = items[position]
        val label = catalog?.label(emoji) ?: emoji
        // Always probe the original system typeface, even if this holder previously
        // displayed a Noto glyph. Only the preview changes, never the committed emoji.
        val loaded = assets
        val fallback = if (holder.systemPaint.hasGlyph(emoji)) null else loaded?.previews?.fallbackFor(emoji)
        val height = if (largeTones) 78 else 44
        root.layoutParams.height = (height * root.resources.displayMetrics.density).toInt()
        tvEmojiItem.typeface = if (fallback == null) holder.systemPaint.typeface else loaded?.previewFont
        tvEmojiItem.textSize = if (largeTones) 32f else 25f
        tvEmojiItem.text = fallback ?: emoji
        val tones = !inTonePicker && !catalog?.variants(emoji).isNullOrEmpty()
        toneHint.isVisible = tones
        root.contentDescription = if (tones) root.context.getString(R.string.emoji_tone_hint, label) else label
        root.setOnClickListener { select(emoji) }
        root.setOnLongClickListener(if (tones) View.OnLongClickListener { openTones(emoji); true } else null)
        root.isLongClickable = tones
    }

    class VH(val binding: ItemEmojiBinding) : RecyclerView.ViewHolder(binding.root) {
        val systemPaint = android.graphics.Paint(binding.tvEmojiItem.paint)
    }
}
