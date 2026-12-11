package com.example.movietime.ui.main

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.movietime.R
import com.example.movietime.databinding.ItemRecentActivityBinding
import com.example.movietime.data.model.RecentActivityItem
import java.util.concurrent.TimeUnit

class RecentActivityAdapter(
    private val onItemClick: (RecentActivityItem) -> Unit
) : ListAdapter<RecentActivityItem, RecentActivityAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRecentActivityBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemRecentActivityBinding) :
        RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.setOnClickListener {
                if (bindingAdapterPosition != RecyclerView.NO_POSITION) {
                    onItemClick(getItem(bindingAdapterPosition))
                }
            }
        }

        fun bind(item: RecentActivityItem) {
            binding.tvTitle.text = item.title
            binding.tvTimeAgo.text = getTimeAgo(item.timestamp)

            val context = binding.root.context

            // Status badge backgrounds are fixed dark tones (white text), except
            // SEARCHED which uses the adaptive accent badge (on_primary text).
            binding.tvActionBadge.setTextColor(
                ContextCompat.getColor(context, android.R.color.white)
            )

            when (item.type) {
                RecentActivityItem.ActivityType.WATCHED -> {
                    binding.tvActionBadge.text = context.getString(R.string.activity_watched_movie)
                    binding.tvActionBadge.setBackgroundResource(R.drawable.bg_status_badge_watched)
                    binding.ivActivityIcon.setBackgroundResource(R.drawable.bg_icon_3d_primary)
                    binding.ivActivityIcon.setImageResource(R.drawable.ic_check_24)
                }
                RecentActivityItem.ActivityType.PLANNED -> {
                    binding.tvActionBadge.text = context.getString(R.string.activity_added_planned)
                    binding.tvActionBadge.setBackgroundResource(R.drawable.bg_status_badge_planned)
                    binding.ivActivityIcon.setBackgroundResource(R.drawable.bg_icon_3d_accent)
                    binding.ivActivityIcon.setImageResource(R.drawable.ic_bookmark_filled_24)
                }
                RecentActivityItem.ActivityType.WATCHING -> {
                    binding.tvActionBadge.text = context.getString(R.string.activity_started_series)
                    binding.tvActionBadge.setBackgroundResource(R.drawable.bg_status_badge_watching)
                    binding.ivActivityIcon.setBackgroundResource(R.drawable.bg_icon_3d_success)
                    binding.ivActivityIcon.setImageResource(R.drawable.ic_play_circle_24)
                }
                RecentActivityItem.ActivityType.SEARCHED -> {
                    // Show appropriate action text based on media type
                    val actionText = if (item.mediaType == "movie") {
                        context.getString(R.string.activity_searched_movie)
                    } else {
                        context.getString(R.string.activity_searched_tv)
                    }
                    binding.tvActionBadge.text = actionText
                    binding.tvActionBadge.setTextColor(
                        ContextCompat.getColor(context, R.color.on_primary)
                    )
                    binding.tvActionBadge.setBackgroundResource(R.drawable.bg_badge_accent)
                    binding.ivActivityIcon.setBackgroundResource(R.drawable.bg_icon_3d_warning)
                    binding.ivActivityIcon.setImageResource(R.drawable.ic_search_24)
                }
                RecentActivityItem.ActivityType.PROGRESS -> {
                    // Episode progress ticked on a series: same family as watching
                    binding.tvActionBadge.text = context.getString(R.string.activity_progress)
                    binding.tvActionBadge.setBackgroundResource(R.drawable.bg_status_badge_watching)
                    binding.ivActivityIcon.setBackgroundResource(R.drawable.bg_icon_3d_success)
                    binding.ivActivityIcon.setImageResource(R.drawable.ic_play_circle_24)
                }
            }
        }

        private fun getTimeAgo(timestamp: Long): String {
            val context = binding.root.context
            // Because Watched items might use fake timestamps (ID proxy), handle logic
            // For now, assume timestamps are reasonably close to System.currentTimeMillis
            // If timestamp is surprisingly small (e.g. ID proxy), just show "Recently"

            // Heuristic: if timestamp < 2000000000 (year 1970/early IDs), it's likely an ID proxy or old
            /* Actually, let's treat it as:
               - If it's a real timestamp (Planned/Watching), calc diff.
               - If it's 0 or small, show "Recently".
            */
             if (timestamp < 1000000000000L) { // Less than milliseconds epoch for year 2001
                 return context.getString(R.string.time_recently)
             }

            val diff = System.currentTimeMillis() - timestamp
            val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
            val hours = TimeUnit.MILLISECONDS.toHours(diff)
            val days = TimeUnit.MILLISECONDS.toDays(diff)

            return when {
                minutes < 1 -> context.getString(R.string.time_just_now)
                minutes < 60 -> context.getString(R.string.time_min_ago, minutes)
                hours < 24 -> context.getString(R.string.time_hours_ago, hours)
                days == 0L -> context.getString(R.string.today)
                days == 1L -> context.getString(R.string.yesterday)
                else -> context.getString(R.string.time_days_ago, days)
            }
        }
    }

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<RecentActivityItem>() {
            override fun areItemsTheSame(oldItem: RecentActivityItem, newItem: RecentActivityItem): Boolean {
                return oldItem.id == newItem.id && oldItem.type == newItem.type
            }

            override fun areContentsTheSame(oldItem: RecentActivityItem, newItem: RecentActivityItem): Boolean {
                return oldItem == newItem
            }
        }
    }
}
