package com.example.movietime.ui.collections

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.movietime.R
import com.example.movietime.databinding.ItemCollectionMovieBinding
import com.example.movietime.ui.views.applyPressScale
import java.util.Locale

/** Rows inside a smart-collection details screen (reuses item_collection_movie). */
class SmartItemsAdapter(
    private val onItemClick: (SmartItemRef) -> Unit
) : ListAdapter<SmartItemRef, SmartItemsAdapter.ViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCollectionMovieBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemCollectionMovieBinding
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

        fun bind(item: SmartItemRef) {
            binding.tvTitle.text = item.title
            binding.tvYear.text = item.year ?: ""
            if (item.rating > 0f) {
                binding.tvRating.visibility = View.VISIBLE
                binding.tvRating.text = String.format(Locale.US, "%.1f", item.rating)
            } else {
                binding.tvRating.visibility = View.GONE
            }
            binding.ivWatchedStatus.visibility = if (item.watched) View.VISIBLE else View.GONE
            binding.ivPoster.load(
                item.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" }
            ) {
                crossfade(true)
                placeholder(R.drawable.placeholder_poster)
                error(R.drawable.placeholder_poster)
            }
        }
    }

    private class DiffCallback : DiffUtil.ItemCallback<SmartItemRef>() {
        override fun areItemsTheSame(oldItem: SmartItemRef, newItem: SmartItemRef): Boolean {
            return oldItem.id == newItem.id && oldItem.mediaType == newItem.mediaType
        }

        override fun areContentsTheSame(oldItem: SmartItemRef, newItem: SmartItemRef): Boolean {
            return oldItem == newItem
        }
    }
}
