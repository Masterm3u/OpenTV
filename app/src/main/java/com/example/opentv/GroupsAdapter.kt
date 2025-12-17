package com.example.opentv

import android.graphics.Color
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class GroupsAdapter(
    private var groups: List<Category>,
    private val onGroupSelected: (Category) -> Unit, // Clic (Cache le menu)
    private val onGroupFocused: (Category) -> Unit,  // Focus (Charge le contenu)
    private val onLeftPressed: () -> Unit            // Touche Gauche (Ouvre menu latéral)
) : RecyclerView.Adapter<GroupsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(android.R.id.text1)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_1, parent, false)

        val textView = view.findViewById<TextView>(android.R.id.text1)
        textView.setTextColor(Color.WHITE)

        view.isFocusable = true
        view.isFocusableInTouchMode = true

        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val group = groups[position]
        holder.tvName.text = group.name

        // 1. CLIC : On sélectionne le groupe
        holder.itemView.setOnClickListener {
            onGroupSelected(group)
        }

        // 2. FOCUS : Chargement dynamique
        holder.itemView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                v.setBackgroundColor(Color.parseColor("#E50914"))
                holder.tvName.setTypeface(null, android.graphics.Typeface.BOLD)
                onGroupFocused(group)
            } else {
                v.setBackgroundColor(Color.TRANSPARENT)
                holder.tvName.setTypeface(null, android.graphics.Typeface.NORMAL)
            }
        }

        // 3. TOUCHES (Navigation)
        holder.itemView.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    // GAUCHE : On ouvre le menu latéral (Settings, TV, etc.)
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        onLeftPressed()
                        return@setOnKeyListener true
                    }

                    // DROITE (NOUVEAU) : On fait comme un clic (Pleine largeur)
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        onGroupSelected(group)
                        return@setOnKeyListener true
                    }
                }
            }
            false
        }
    }

    override fun getItemCount() = groups.size

    fun updateGroups(newGroups: List<Category>) {
        groups = newGroups
        notifyDataSetChanged()
    }
}