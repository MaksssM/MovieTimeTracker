package com.example.movietime.ui.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinkUtilsTest {

    // ── VIEW path ────────────────────────────────────────────────────────────

    @Test
    fun parseViewPath_movieSlug_extractsNumericPrefix() {
        assertEquals(
            DeepLinkUtils.TmdbRef("movie", 550),
            DeepLinkUtils.parseViewPath(listOf("movie", "550-fight-club"))
        )
    }

    @Test
    fun parseViewPath_tvAndPerson() {
        assertEquals(
            DeepLinkUtils.TmdbRef("tv", 5920),
            DeepLinkUtils.parseViewPath(listOf("tv", "5920-the-mentalist"))
        )
        assertEquals(
            DeepLinkUtils.TmdbRef("person", 287),
            DeepLinkUtils.parseViewPath(listOf("person", "287-brad-pitt"))
        )
    }

    @Test
    fun parseViewPath_numericOnlySegment() {
        assertEquals(
            DeepLinkUtils.TmdbRef("movie", 123),
            DeepLinkUtils.parseViewPath(listOf("movie", "123"))
        )
    }

    @Test
    fun parseViewPath_rejectsShortPathsUnknownKindsAndNonNumeric() {
        assertNull(DeepLinkUtils.parseViewPath(emptyList()))
        assertNull(DeepLinkUtils.parseViewPath(listOf("movie")))
        assertNull(DeepLinkUtils.parseViewPath(listOf("collection", "123-x")))
        assertNull(DeepLinkUtils.parseViewPath(listOf("movie", "fight-club")))
        assertNull(DeepLinkUtils.parseViewPath(listOf("movie", "-abc")))
    }

    // ── SEND shared text ─────────────────────────────────────────────────────

    @Test
    fun parseSharedText_tmdbUrlInsideText_opensTitle() {
        val action = DeepLinkUtils.parseSharedText("Look at this https://www.themoviedb.org/movie/550-fight-club please")
        assertEquals(DeepLinkUtils.SharedAction.Open(DeepLinkUtils.TmdbRef("movie", 550)), action)
    }

    @Test
    fun parseSharedText_httpAndTvAndPersonUrls() {
        assertEquals(
            DeepLinkUtils.SharedAction.Open(DeepLinkUtils.TmdbRef("tv", 1399)),
            DeepLinkUtils.parseSharedText("http://themoviedb.org/tv/1399-game-of-thrones")
        )
        assertEquals(
            DeepLinkUtils.SharedAction.Open(DeepLinkUtils.TmdbRef("person", 287)),
            DeepLinkUtils.parseSharedText("https://themoviedb.org/person/287")
        )
    }

    @Test
    fun parseSharedText_plainText_becomesSearchQueryWithYearStripped() {
        assertEquals(
            DeepLinkUtils.SharedAction.Search("Fight Club"),
            DeepLinkUtils.parseSharedText("Fight Club (1999)")
        )
        assertEquals(
            DeepLinkUtils.SharedAction.Search("Dune"),
            DeepLinkUtils.parseSharedText("  Dune  ")
        )
    }

    @Test
    fun parseSharedText_blankOrOnlyParens_isNone() {
        assertEquals(DeepLinkUtils.SharedAction.None, DeepLinkUtils.parseSharedText(""))
        assertEquals(DeepLinkUtils.SharedAction.None, DeepLinkUtils.parseSharedText("   "))
        assertEquals(DeepLinkUtils.SharedAction.None, DeepLinkUtils.parseSharedText("(2024)"))
    }

    @Test
    fun parseSharedText_nonTmdbUrl_isSearchNotOpen() {
        assertEquals(
            DeepLinkUtils.SharedAction.Search("https://example.com/movie/550"),
            DeepLinkUtils.parseSharedText("https://example.com/movie/550")
        )
    }
}
