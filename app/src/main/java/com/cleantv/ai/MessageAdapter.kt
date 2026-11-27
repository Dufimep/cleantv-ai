package com.cleantv.ai

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class ChatMessage(val isUser: Boolean, val text: String)

class MessageAdapter : RecyclerView.Adapter<MessageAdapter.VH>() {

    private val items = ArrayList<ChatMessage>()

    fun add(message: ChatMessage) {
        items.add(message)
        notifyItemInserted(items.size - 1)
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_message, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val bubble: TextView = view.findViewById(R.id.bubble)

        fun bind(message: ChatMessage) {
            bubble.text = message.text
            bubble.setBackgroundResource(
                if (message.isUser) R.drawable.bg_bubble_user else R.drawable.bg_bubble_ai
            )
            val lp = bubble.layoutParams as FrameLayout.LayoutParams
            lp.gravity = if (message.isUser) android.view.Gravity.END else android.view.Gravity.START
            bubble.layoutParams = lp
        }
    }
}
