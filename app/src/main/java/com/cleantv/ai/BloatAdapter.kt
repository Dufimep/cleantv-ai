package com.cleantv.ai

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class BloatAdapter(var disabled: Set<String>) : RecyclerView.Adapter<BloatAdapter.VH>() {

    data class Item(val candidate: BloatCandidate, var checked: Boolean = false)

    private val items = ArrayList<Item>()

    val selected: List<BloatCandidate>
        get() = items.filter { it.checked }.map { it.candidate }

    fun submit(list: List<BloatCandidate>) {
        items.clear()
        list.forEach { items.add(Item(it)) }
        notifyDataSetChanged()
    }

    fun selectSafe() {
        items.forEach { it.checked = it.candidate.confidence >= 2 }
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_bloat, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val check: CheckBox = view.findViewById(R.id.check)
        private val label: TextView = view.findViewById(R.id.label)
        private val pkg: TextView = view.findViewById(R.id.pkg)
        private val reason: TextView = view.findViewById(R.id.reason)
        private val chip: TextView = view.findViewById(R.id.chip)

        fun bind(item: Item) {
            val c = item.candidate
            label.text = c.label
            pkg.text = c.pkg
            val off = disabled.contains(c.pkg)
            reason.text = if (off) "${c.reason} · sudah dinonaktifkan" else c.reason
            chip.text = if (off) "NONAKTIF" else c.category
            chip.setTextColor(
                when {
                    off -> itemView.context.getColor(R.color.warn)
                    c.confidence >= 3 -> itemView.context.getColor(R.color.accent)
                    c.confidence == 2 -> itemView.context.getColor(R.color.blue)
                    else -> itemView.context.getColor(R.color.muted)
                }
            )
            check.isChecked = item.checked
            itemView.setOnClickListener {
                item.checked = !item.checked
                notifyItemChanged(bindingAdapterPosition)
            }
        }
    }
}
