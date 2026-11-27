package com.ericampire.demo.garage.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GarageRepositoryTest {
    @Before
    fun setUp() {
        GarageRepository.reset()
    }

    @Test
    fun `GIVEN an unlocked jet ski WHEN setLocked is called with true THEN the vehicle is locked`() {
        val updated = GarageRepository.setLocked("jet-ski", locked = true)

        assertTrue(updated!!.isLocked)
        assertTrue(GarageRepository.vehicle("jet-ski")!!.isLocked)
    }

    @Test
    fun `GIVEN an unknown vehicle id WHEN setLocked is called THEN null is returned`() {
        val updated = GarageRepository.setLocked("submarine", locked = true)

        assertNull(updated)
    }

    @Test
    fun `GIVEN two vehicles WHEN a reminder is added to one THEN filtering by vehicle returns only its reminder`() {
        GarageRepository.addReminder("jet-ski", "Refuel", dueInDays = 2)
        GarageRepository.addReminder("snowmobile", "Wax skis", dueInDays = null)

        val jetSkiReminders = GarageRepository.reminders("jet-ski")

        assertEquals(1, jetSkiReminders.size)
        assertEquals("Refuel", jetSkiReminders.first().title)
        assertEquals(2, GarageRepository.reminders(null).size)
    }

    @Test
    fun `GIVEN a full activity log WHEN a new call is logged THEN the newest entry comes first and the log stays capped`() {
        repeat(25) { GarageRepository.log("call $it") }

        val activity = GarageRepository.state.value.activity

        assertEquals(20, activity.size)
        assertEquals("call 24", activity.first().description)
    }
}
