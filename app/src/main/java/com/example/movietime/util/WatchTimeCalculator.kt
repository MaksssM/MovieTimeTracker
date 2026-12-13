package com.example.movietime.util

import com.example.movietime.data.db.WatchedItem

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
}
