package com.example.opentv

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class HistoryAdapter(
    private var streams: List<Stream>,
    private val onStreamSelected: (Stream) -> Unit,
    private val onStreamLongPressed: (Stream) -> Unit // Nouveau callback pour suppression
) : RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val imgIcon: ImageView = view.findViewById(R.id.imgIcon)
        val tvName: TextView = view.findViewById(R.id.tvName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        if (position < 0 || position >= streams.size) return
        val stream = streams[position]

        holder.tvName.text = stream.name

        try {
            Glide.with(holder.itemView.context)
                .load(stream.iconUrl)
                .placeholder(android.R.drawable.ic_menu_gallery)
                .error(android.R.drawable.ic_menu_gallery)
                .into(holder.imgIcon)
        } catch (e: Exception) {
            holder.imgIcon.setImageResource(android.R.drawable.ic_menu_gallery)
        }

        holder.itemView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                v.setBackgroundColor(Color.parseColor("#E50914"))
                v.scaleX = 1.15f
                v.scaleY = 1.15f
                v.elevation = 10f
            } else {
                v.setBackgroundColor(Color.TRANSPARENT)
                v.scaleX = 1.0f
                v.scaleY = 1.0f
                v.elevation = 0f
            }
        }

        // Clic simple (Lecture)
        holder.itemView.setOnClickListener {
            onStreamSelected(stream)
        }

        // Clic Long (Suppression)
        holder.itemView.setOnLongClickListener {
            onStreamLongPressed(stream)
            true // true indique qu'on a géré l'événement (ne déclenche pas le clic simple après)
        }
    }

    override fun getItemCount() = streams.size

    fun updateHistory(newStreams: List<Stream>) {
        streams = newStreams
        notifyDataSetChanged()
    }
}