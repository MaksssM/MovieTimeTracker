package com.example.movietime.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class NextEpisodeAirTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 13)

    @Test
    fun classify_today() {
        assertEquals(NextEpisodeAir.Kind.TODAY, NextEpisodeAir.classify("2026-12-13", today))
    }

    @Test
    fun classify_tomorrow() {
        assertEquals(NextEpisodeAir.Kind.TOMORROW, NextEpisodeAir.classify("2026-12-14", today))
    }

    @Test
    fun classify_futureDate() {
        assertEquals(NextEpisodeAir.Kind.FUTURE, NextEpisodeAir.classify("2026-12-20", today))
        assertEquals(NextEpisodeAir.Kind.FUTURE, NextEpisodeAir.classify("2027-01-01", today))
    }

    @Test
    fun classify_pastDate() {
        assertEquals(NextEpisodeAir.Kind.PAST, NextEpisodeAir.classify("2026-12-12", today))
        assertEquals(NextEpisodeAir.Kind.PAST, NextEpisodeAir.classify("2020-01-01", today))
    }

    @Test
    fun classify_invalidInput() {
        assertEquals(NextEpisodeAir.Kind.INVALID, NextEpisodeAir.classify("", today))
        assertEquals(NextEpisodeAir.Kind.INVALID, NextEpisodeAir.classify("not-a-date", today))
        assertEquals(NextEpisodeAir.Kind.INVALID, NextEpisodeAir.classify("2026-13-40", today))
        assertEquals(NextEpisodeAir.Kind.INVALID, NextEpisodeAir.classify("13.12.2026", today))
    }

    @Test
    fun parse_validAndInvalid() {
        assertEquals(LocalDate.of(2026, 12, 20), NextEpisodeAir.parse("2026-12-20"))
        assertNull(NextEpisodeAir.parse("20.12.2026"))
        assertNull(NextEpisodeAir.parse(""))
    }
}
