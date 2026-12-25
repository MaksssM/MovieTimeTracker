package com.example.movietime.util

import com.example.movietime.data.db.TvShowProgress
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.data.db.WatchingItem

/**
 * The single canonical "total watch time" computation, shared by the home
 * strip, the Watched list header and the statistics screens so all three
 * always show the same number.
 *
 * Per watched item:
 * - movie: runtime × watchCount
 * - TV: the stored runtime (sum of watched-episode runtimes when the series
 *   was completed) × watchCount; legacy rows without runtime fall back to
 *   episodeRuntime (default 45 min) × totalEpisodes × watchCount.
 *
 * In-progress TV shows live in the "watching" table, not in "watched", so
 * their watched episodes are added from the per-episode progress rows.
 * [WatchingItem.runtime] is deliberately not used: manual "add to watching"
 * stores the full series runtime there, not the time actually watched.
 */
object WatchTimeCalculator {

    fun itemMinutes(item: WatchedItem): Long {
        val perWatch: Long = when {
            item.runtime != null && item.runtime > 0 -> item.runtime.toLong()
            item.mediaType == "tv" ->
                (item.episodeRuntime ?: 45).toLong() * (item.totalEpisodes ?: 0)
            else -> 0L
        }
        return perWatch * item.watchCount.coerceAtLeast(1)
    }

    fun totalMinutes(items: List<WatchedItem>): Long = items.sumOf { itemMinutes(it) }

    /**
     * Minutes actually watched in TV shows still in progress.
     *
     * Only shows present in [watchingItems] (as TV) and absent from
     * [watchedItems] (as TV) contribute, so completed shows whose progress
     * rows are retained and stale rows of removed shows are never counted
     * twice or counted after removal.
     */
    fun inProgressMinutes(
        watchedItems: List<WatchedItem>,
        watchingItems: List<WatchingItem>,
        watchedProgress: List<TvShowProgress>
    ): Long {
        val watchedTvIds = watchedItems.asSequence()
            .filter { it.mediaType == "tv" }
            .map { it.id }
            .toHashSet()
        val inProgressTvIds = watchingItems.asSequence()
            .filter { it.mediaType == "tv" && it.id !in watchedTvIds }
            .map { it.id }
            .toHashSet()
        if (inProgressTvIds.isEmpty()) return 0L
        return watchedProgress.asSequence()
            .filter { it.watched && it.tvShowId in inProgressTvIds }
            .sumOf { (it.episodeRuntime ?: 0).toLong() }
    }

    fun totalMinutes(
        watchedItems: List<WatchedItem>,
        watchingItems: List<WatchingItem>,
        watchedProgress: List<TvShowProgress>
    ): Long = totalMinutes(watchedItems) +
        inProgressMinutes(watchedItems, watchingItems, watchedProgress)
}
