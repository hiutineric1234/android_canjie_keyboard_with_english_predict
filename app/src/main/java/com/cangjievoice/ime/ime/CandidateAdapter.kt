package com.cangjievoice.ime.ime

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.cangjievoice.ime.R
import com.cangjievoice.ime.engine.Candidate
import com.cangjievoice.ime.engine.CandidateType

class CandidateAdapter(
    private val skin: KeyboardSkin,
    private val isGridMode: Boolean = false,
    private val onCandidateClick: (Candidate) -> Unit,
) : RecyclerView.Adapter<CandidateAdapter.VH>() {

    private var items: List<Candidate> = emptyList()

    fun submitList(newItems: List<Candidate>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val layout = if (isGridMode) R.layout.item_candidate_grid else R.layout.item_candidate
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return VH(view, isGridMode)
    }

    override fun onViewRecycled(holder: VH) {
        holder.clear()
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position], isFirst = position == 0, isLast = position == items.lastIndex)
    }

    inner class VH(itemView: View, private val grid: Boolean) : RecyclerView.ViewHolder(itemView) {
        private val bubble: LinearLayout? = if (grid) {
            itemView.findViewById(R.id.candidateGridCell)
        } else {
            itemView.findViewById(R.id.candidateBubble)
        }
        private val mainTv: TextView = itemView.findViewById(
            if (grid) R.id.tvGridMain else R.id.tvCandidateMain
        )
        private val hintTv: TextView = itemView.findViewById(
            if (grid) R.id.tvGridHint else R.id.tvCandidateHint
        )
        private val divider: View? = if (grid) null else itemView.findViewById(R.id.candidateDivider)

        init {
            hintTv.typeface = skin.typeface
        }

        fun clear() {
            mainTv.text = ""
            hintTv.text = ""
            itemView.contentDescription = null
            itemView.setOnClickListener(null)
        }

        fun bind(candidate: Candidate, isFirst: Boolean, isLast: Boolean) {
            val ctx = itemView.context
            val personal = candidate.type == CandidateType.PERSONAL
            val correction = candidate.type == CandidateType.CANGJIE_CORRECTION
            itemView.contentDescription = if (correction)
                ctx.getString(R.string.cangjie_correction_description, candidate.text, candidate.hint.removePrefix("≈"))
            else null
            mainTv.maxWidth = if (personal) (ctx.resources.displayMetrics.widthPixels * 0.64f).toInt() else Int.MAX_VALUE
            mainTv.ellipsize = if (personal) android.text.TextUtils.TruncateAt.MIDDLE else null
            mainTv.text = candidate.text
            mainTv.setTypeface(skin.typeface, if (isFirst && !grid && !correction) Typeface.BOLD else Typeface.NORMAL)

            if (candidate.hint.isNotEmpty()) {
                hintTv.text = candidate.hint
                hintTv.visibility = View.VISIBLE
            } else {
                hintTv.visibility = View.GONE
            }

            when (candidate.type) {
                CandidateType.PERSONAL,
                CandidateType.ENGLISH_WORD -> {
                    bubble?.let(skin::applySuggestion)
                    mainTv.setTextColor(skin.suggestionText)
                    hintTv.setTextColor(skin.suggestionText)
                }
                CandidateType.EN_TO_ZH -> {
                    bubble?.setBackgroundResource(R.drawable.bg_candidate_en_zh)
                    mainTv.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                    hintTv.setTextColor(ContextCompat.getColor(ctx, R.color.cand_en_zh_hint))
                }
                CandidateType.NEXT_WORD,
                CandidateType.CANGJIE_CORRECTION,
                CandidateType.CANGJIE_EXACT,
                CandidateType.CANGJIE_PREFIX -> {
                    if (grid) {
                        bubble?.setBackgroundResource(R.drawable.bg_key_normal)
                    } else {
                        bubble?.background = null
                    }
                    mainTv.setTextColor(
                        if (isFirst && !grid && !correction) skin.accent else ContextCompat.getColor(ctx, R.color.text_primary)
                    )
                    hintTv.setTextColor(if (correction) skin.suggestionText else ContextCompat.getColor(ctx, R.color.text_hint))
                }
            }

            divider?.visibility = if (isLast || candidate.type == CandidateType.ENGLISH_WORD ||
                candidate.type == CandidateType.PERSONAL || candidate.type == CandidateType.EN_TO_ZH) {
                View.GONE
            } else {
                View.VISIBLE
            }

            itemView.setOnClickListener {
                // Ignore taps on recycled cells while a new code or prediction list is binding.
                if (items.getOrNull(bindingAdapterPosition) === candidate) onCandidateClick(candidate)
            }
        }
    }
}
