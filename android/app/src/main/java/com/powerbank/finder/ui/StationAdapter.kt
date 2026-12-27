package com.powerbank.finder.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.powerbank.finder.R
import com.powerbank.finder.model.Station
import java.util.Locale

class StationAdapter(
    private val items: List<Station>,
    private val onClick: (Station) -> Unit
) : RecyclerView.Adapter<StationAdapter.VH>() {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val number: TextView = view.findViewById(R.id.number)
        val name: TextView = view.findViewById(R.id.tvName)
        val meta: TextView = view.findViewById(R.id.tvMeta)
        val distance: TextView = view.findViewById(R.id.tvDistance)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_station, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val s = items[position]
        holder.number.text = (position + 1).toString()
        holder.name.text = s.name
        holder.meta.text = s.address.ifBlank { "查看详情" }
        holder.distance.text = if (s.distanceM < 1000)
            String.format(Locale.CHINA, "%.0f 米", s.distanceM)
        else String.format(Locale.CHINA, "%.1f 公里", s.distanceM / 1000)
        holder.itemView.setOnClickListener { onClick(s) }
    }

    override fun getItemCount() = items.size
}
