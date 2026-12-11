package com.example.movietime.ui.details

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.movietime.R
import com.example.movietime.databinding.ItemSimilarTitleBinding
import com.example.movietime.ui.views.applyPressScale
import java.util.Locale

/** One "similar titles" entry shown under movie/TV details. */
data class SimilarTitle(
    val id: Int,
    val title: String,
    val posterPath: String?,
    val rating: Float,
    val isTv: Boolean
)

class SimilarTitlesAdapter(
    private val onItemClick: (SimilarTitle) -> Unit
) : ListAdapter<SimilarTitle, SimilarTitlesAdapter.ViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSimilarTitleBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemSimilarTitleBinding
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

        fun bind(item: SimilarTitle) {
            binding.tvTitle.text = item.title
            binding.ivPoster.load(
                item.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" }
            ) {
                crossfade(true)
                placeholder(R.drawable.placeholder_poster)
                error(R.drawable.placeholder_poster)
            }
            if (item.rating > 0f) {
                binding.tvRating.visibility = View.VISIBLE
                binding.tvRating.text = String.format(Locale.US, "★ %.1f", item.rating)
            } else {
                binding.tvRating.visibility = View.GONE
            }
        }
    }

    private class DiffCallback : DiffUtil.ItemCallback<SimilarTitle>() {
        override fun areItemsTheSame(oldItem: SimilarTitle, newItem: SimilarTitle): Boolean {
            return oldItem.id == newItem.id && oldItem.isTv == newItem.isTv
        }

        override fun areContentsTheSame(oldItem: SimilarTitle, newItem: SimilarTitle): Boolean {
            return oldItem == newItem
        }
    }
}
