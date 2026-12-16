package com.muraly.dualspace

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(
    private val onClick: (AppRow) -> Unit,
    private val onLongClick: ((AppRow, View) -> Unit)? = null
) : RecyclerView.Adapter<AppAdapter.Holder>() {

    private var rows: List<AppRow> = emptyList()

    fun submit(list: List<AppRow>) {
        rows = list
        notifyDataSetChanged()
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.icon)
        val label: TextView = view.findViewById(R.id.label)
        val version: TextView = view.findViewById(R.id.version)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = rows[position]
        holder.label.text = row.label
        if (row.version.isNotEmpty()) {
            holder.version.text = "v" + row.version
            holder.version.visibility = View.VISIBLE
        } else {
            holder.version.visibility = View.GONE
        }
        if (row.icon != null) {
            holder.icon.setImageDrawable(row.icon)
        } else {
            holder.icon.setImageResource(R.drawable.ic_launcher)
        }
        holder.itemView.setOnClickListener { onClick(row) }
        val long = onLongClick
        if (long != null) {
            holder.itemView.setOnLongClickListener {
                long(row, holder.itemView)
                true
            }
        } else {
            holder.itemView.setOnLongClickListener(null)
            holder.itemView.isLongClickable = false
        }
    }

    override fun getItemCount(): Int = rows.size
}
