package com.example.movietime.data.repository

import com.example.movietime.data.model.PersonRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoverPersonParamsTest {

    @Test
    fun anyRole_usesWithPeopleOnly_neverCastAndCrewTogether() {
        val params = DiscoverPersonParams.forRole(287, PersonRole.ANY)
        assertEquals("287", params.withPeople)
        assertNull(params.withCast)
        assertNull(params.withCrew)
    }

    @Test
    fun actorRole_usesWithCastOnly() {
        val params = DiscoverPersonParams.forRole(287, PersonRole.ACTOR)
        assertEquals("287", params.withCast)
        assertNull(params.withCrew)
        assertNull(params.withPeople)
    }

    @Test
    fun crewRoles_useWithCrewOnly() {
        for (role in listOf(PersonRole.DIRECTOR, PersonRole.WRITER, PersonRole.PRODUCER)) {
            val params = DiscoverPersonParams.forRole(42, role)
            assertEquals("$role crew", "42", params.withCrew)
            assertNull(params.withCast)
            assertNull(params.withPeople)
        }
    }

    @Test
    fun noPersonSelected_allParamsNull() {
        for (role in PersonRole.values()) {
            val params = DiscoverPersonParams.forRole(null, role)
            assertNull(params.withCast)
            assertNull(params.withCrew)
            assertNull(params.withPeople)
        }
    }
}
