package com.chefinventory.app.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chefinventory.app.databinding.ItemLocationBinding
import com.chefinventory.app.ui.model.DisplayLocation

class LocationAdapter(
    private val onToggleExpand: (Long) -> Unit,
    private val onEdit: (Long) -> Unit,
    private val onItemCountClick: (Long) -> Unit
) : ListAdapter<DisplayLocation, LocationAdapter.LocationViewHolder>(DiffCallback) {

    private var itemCounts: Map<Long, Int> = emptyMap()

    @Suppress("NotifyDataSetChanged")
    fun setItemCounts(counts: Map<Long, Int>) {
        itemCounts = counts
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount)
        } else {
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LocationViewHolder {
        val binding = ItemLocationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return LocationViewHolder(binding)
    }

    override fun onBindViewHolder(holder: LocationViewHolder, position: Int) {
        val current = getItem(position)
        
        holder.binding.expandIcon.setOnClickListener {
            onToggleExpand(current.location.id)
        }

        val navigationClickListener = View.OnClickListener {
            onItemCountClick(current.location.id)
        }
        holder.binding.locationName.setOnClickListener(navigationClickListener)
        holder.binding.locationItemCount.setOnClickListener(navigationClickListener)

        holder.binding.editIcon.setOnClickListener { 
            onEdit(current.location.id)
        }

        holder.itemView.setOnClickListener(null)
        
        holder.bind(current, itemCounts[current.location.id])
    }

    class LocationViewHolder(val binding: ItemLocationBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: DisplayLocation, count: Int? = null) {
            binding.locationName.text = item.location.name

            binding.indentation.updateLayoutParams<ViewGroup.LayoutParams> { 
                width = item.depth * 50
            }

            binding.childIndicator.visibility = if (item.depth > 0) View.VISIBLE else View.GONE

            // For now, we don't have hasChildren in DisplayLocation. We can improve this later.
            binding.expandIcon.visibility = View.INVISIBLE

            if (count != null) {
                binding.locationItemCount.text = "($count)"
                binding.locationItemCount.visibility = View.VISIBLE
            } else {
                binding.locationItemCount.visibility = View.GONE
            }
        }
    }

    companion object {
        val DiffCallback = object : DiffUtil.ItemCallback<DisplayLocation>() {
            override fun areItemsTheSame(oldItem: DisplayLocation, newItem: DisplayLocation):
                    Boolean = oldItem.location.id == newItem.location.id

            override fun areContentsTheSame(oldItem: DisplayLocation, newItem: DisplayLocation):
                    Boolean = oldItem == newItem
        }
    }
}
