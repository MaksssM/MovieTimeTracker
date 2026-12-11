package com.example.movietime.ui.collections

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.movietime.R
import com.example.movietime.databinding.ItemSmartCollectionBinding
import com.example.movietime.ui.views.applyPressScale

/** Horizontal rail of smart-collection cards on the Collections screen. */
class SmartCollectionAdapter(
    private val onItemClick: (SmartCollection) -> Unit
) : ListAdapter<SmartCollection, SmartCollectionAdapter.ViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSmartCollectionBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemSmartCollectionBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.applyPressScale()
            binding.root.setOnClickListener {
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    onItemClick(getItem(position))
                }
            }
        }

        fun bind(collection: SmartCollection) {
            val context = binding.root.context
            binding.tvSmartTitle.setText(collection.titleRes)
            val countText = context.resources.getQuantityString(
                R.plurals.items_count, collection.items.size, collection.items.size
            )
            binding.tvSmartSubtitle.text =
                context.getString(collection.descRes) + " · " + countText
            binding.ivCover.load(
                collection.items.firstOrNull()?.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
            ) {
                crossfade(true)
                placeholder(R.drawable.placeholder_poster)
                error(R.drawable.placeholder_poster)
            }
        }
    }

    private class DiffCallback : DiffUtil.ItemCallback<SmartCollection>() {
        override fun areItemsTheSame(oldItem: SmartCollection, newItem: SmartCollection): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: SmartCollection, newItem: SmartCollection): Boolean {
            return oldItem == newItem
        }
    }
}
