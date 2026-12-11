package com.example.movietime.ui.collections

import com.example.movietime.R
import com.example.movietime.data.db.PlannedItem
import com.example.movietime.data.db.WatchedItem
import com.example.movietime.data.db.WatchingItem

/** One entry inside a smart (auto-computed) collection. */
data class SmartItemRef(
    val id: Int,
    val title: String,
    val posterPath: String?,
    val year: String?,
    val rating: Float,
    val mediaType: String,
    val watched: Boolean = false
)

/** A virtual collection computed on the fly from local library data. */
data class SmartCollection(
    val id: String,
    val titleRes: Int,
    val descRes: Int,
    val items: List<SmartItemRef>
)

/**
 * Rules (local data only, no network):
 * - short: planned movies under 100 minutes, newest first;
 * - top: watched titles with TMDB rating >= 8.5, best first (for a rewatch);
 * - marathon: series currently in progress, then planned TV (newest first).
 * Empty collections are omitted by [build].
 */
object SmartCollections {

    const val ID_SHORT = "short"
    const val ID_TOP = "top"
    const val ID_MARATHON = "marathon"

    fun build(
        planned: List<PlannedItem>,
        watching: List<WatchingItem>,
        watched: List<WatchedItem>
    ): List<SmartCollection> {
        val result = mutableListOf<SmartCollection>()

        val shortItems = planned
            .filter { it.mediaType == "movie" && (it.runtime ?: Int.MAX_VALUE) < 100 }
            .sortedByDescending { it.dateAdded }
            .map {
                SmartItemRef(it.id, it.title, it.posterPath, it.releaseDate?.take(4), 0f, it.mediaType)
            }
        if (shortItems.isNotEmpty()) {
            result += SmartCollection(ID_SHORT, R.string.smart_short_title, R.string.smart_short_desc, shortItems)
        }

        val topItems = watched
            .filter { (it.voteAverage ?: 0.0) >= 8.5 }
            .sortedByDescending { it.voteAverage }
            .map {
                SmartItemRef(
                    it.id, it.title, it.posterPath, it.releaseDate?.take(4),
                    (it.voteAverage ?: 0.0).toFloat(), it.mediaType, watched = true
                )
            }
        if (topItems.isNotEmpty()) {
            result += SmartCollection(ID_TOP, R.string.smart_top_title, R.string.smart_top_desc, topItems)
        }

        val marathonItems = mutableListOf<SmartItemRef>()
        watching.filter { it.mediaType == "tv" }.forEach {
            marathonItems += SmartItemRef(it.id, it.title, it.posterPath, it.releaseDate?.take(4), 0f, it.mediaType)
        }
        planned.filter { it.mediaType == "tv" }
            .sortedByDescending { it.dateAdded }
            .forEach {
                marathonItems += SmartItemRef(it.id, it.title, it.posterPath, it.releaseDate?.take(4), 0f, it.mediaType)
            }
        val marathonDistinct = marathonItems.distinctBy { it.id to it.mediaType }
        if (marathonDistinct.isNotEmpty()) {
            result += SmartCollection(
                ID_MARATHON, R.string.smart_marathon_title, R.string.smart_marathon_desc, marathonDistinct
            )
        }

        return result
    }
}
