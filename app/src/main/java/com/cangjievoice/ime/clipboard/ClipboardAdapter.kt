package com.cangjievoice.ime.clipboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import com.cangjievoice.ime.ime.KeyboardSkin
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.cangjievoice.ime.R

internal class ClipboardAdapter(
    private val skin: KeyboardSkin,
    private val onPaste: (ClipboardItem) -> Unit,
    private val onTogglePin: (ClipboardItem) -> Unit,
    private val onDelete: (ClipboardItem) -> Unit,
    private val onPastePicture: (PictureItem) -> Unit,
    private val onCopyPicture: (PictureItem) -> Unit,
    private val onPinPicture: (PictureItem) -> Unit,
    private val onDeletePicture: (PictureItem) -> Unit,
) : RecyclerView.Adapter<ClipboardAdapter.ClipViewHolder>() {

    private sealed class Row(val pinned: Boolean, val time: Long) {
        data class Text(val item: ClipboardItem) : Row(item.isPinned, item.timestamp)
        data class Picture(val item: PictureItem) : Row(item.isPinned, item.timestamp)
    }

    private var items: List<Row> = emptyList()

    fun submitList(texts: List<ClipboardItem>, pictures: List<PictureItem>) {
        val updated = (texts.map { Row.Text(it) } + pictures.map { Row.Picture(it) })
            .sortedWith(compareByDescending<Row> { it.pinned }.thenByDescending { it.time })
        if (items == updated) return
        items = updated
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ClipViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_clipboard_card, parent, false)
        return ClipViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ClipViewHolder, position: Int) = holder.bind(position)

    override fun onViewRecycled(holder: ClipViewHolder) = holder.clear()

    inner class ClipViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val text: TextView = itemView.findViewById(R.id.tvClipPreview)
        private val image: ImageView = itemView.findViewById(R.id.ivClipImage)
        private val pin: ImageButton = itemView.findViewById(R.id.btnClipPin)
        private val delete: ImageButton = itemView.findViewById(R.id.btnClipDelete)
        private val copy: ImageButton = itemView.findViewById(R.id.btnClipCopyImage)
        private val current get() = items.getOrNull(bindingAdapterPosition)

        init {
            itemView.setOnClickListener {
                when (val row = current) {
                    is Row.Text -> onPaste(row.item)
                    is Row.Picture -> onPastePicture(row.item)
                    null -> Unit
                }
            }
            pin.setOnClickListener {
                when (val row = current) {
                    is Row.Text -> onTogglePin(row.item)
                    is Row.Picture -> onPinPicture(row.item)
                    null -> Unit
                }
            }
            delete.setOnClickListener {
                when (val row = current) {
                    is Row.Text -> onDelete(row.item)
                    is Row.Picture -> onDeletePicture(row.item)
                    null -> Unit
                }
            }
            copy.setOnClickListener { (current as? Row.Picture)?.let { onCopyPicture(it.item) } }
        }

        fun clear() {
            image.setImageDrawable(null)
            text.text = ""
        }

        fun bind(position: Int) {
            val row = items[position]
            val picture = (row as? Row.Picture)?.item
            image.setImageBitmap(picture?.thumbnail)
            image.visibility = if (picture != null) View.VISIBLE else View.GONE
            copy.visibility = image.visibility
            text.visibility = if (picture != null) View.GONE else View.VISIBLE
            text.text = (row as? Row.Text)?.item?.text?.trim().orEmpty()
            pin.setColorFilter(if (row.pinned) skin.accent else itemView.context.getColor(R.color.text_secondary))
            pin.contentDescription = itemView.context.getString(if (row.pinned) R.string.clip_unpin else R.string.clip_pin)
            skin.applyCard(itemView, highlighted = row.pinned)
        }
    }
}
