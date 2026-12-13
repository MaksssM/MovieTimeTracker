package com.example.movietime.ui.main

/**
 * Pure parsing helpers for incoming VIEW (TMDB link) and SEND (shared text)
 * intents handled by [MainActivity]. Kept Android-free so it is unit-testable.
 */
object DeepLinkUtils {

    data class TmdbRef(val kind: String, val id: Int)

    sealed interface SharedAction {
        data class Open(val ref: TmdbRef) : SharedAction
        data class Search(val query: String) : SharedAction
        data object None : SharedAction
    }

    private val KNOWN_KINDS = setOf("movie", "tv", "person")
    private val TMDB_URL = Regex("https?://(?:www\\.)?themoviedb\\.org/(movie|tv|person)/(\\d+)")

    /**
     * TMDB slugs look like "5920-the-mentalist" — the id is the numeric
     * prefix of the second path segment. Returns null for anything else.
     */
    fun parseViewPath(segments: List<String>): TmdbRef? {
        if (segments.size < 2) return null
        val kind = segments[0]
        if (kind !in KNOWN_KINDS) return null
        val id = segments[1].takeWhile { it.isDigit() }.toIntOrNull() ?: return null
        return TmdbRef(kind, id)
    }

    /**
     * Shared text: a TMDB link anywhere in the text opens that title/person;
     * any other text becomes a search query with a trailing "(year)" stripped.
     */
    fun parseSharedText(raw: String): SharedAction {
        val text = raw.trim()
        if (text.isBlank()) return SharedAction.None
        val match = TMDB_URL.find(text)
        if (match != null) {
            val id = match.groupValues[2].toIntOrNull()
            if (id != null) return SharedAction.Open(TmdbRef(match.groupValues[1], id))
        }
        val query = text.substringBefore("(").trim()
        return if (query.isNotBlank()) SharedAction.Search(query) else SharedAction.None
    }
}
