package com.pathpulse.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SchoolRouterTest {

    private val map = SchoolMap.fromJson(
        checkNotNull(javaClass.getResourceAsStream("/demo_school_map.json")).bufferedReader().readText()
    )
    private val router = SchoolRouter(map)

    @Test fun `demo map has no problems`() = assertEquals(emptyList(), map.problems())

    @Test fun `finds locations by spoken name`() {
        assertEquals("library", router.findLocation("the library")?.id)
        assertEquals("class_204", router.findLocation("classroom two oh four")?.id)
        assertEquals("class_204", router.findLocation("room 204")?.id)
        assertEquals("cafeteria", router.findLocation("canteen")?.id)
        assertEquals("reception", router.findLocation("Reception")?.id)
        assertNull(router.findLocation("swimming pool"))
    }

    @Test fun `route to the library follows the saved connections`() {
        val route = assertNotNull(router.route("entrance_main", "library"))
        assertEquals(listOf("hall_main", "library_door", "library"), route.steps.map { it.to.id })
        assertEquals(Turn.RIGHT, route.steps[1].turn)
        assertEquals(60, route.totalSteps)
    }

    @Test fun `reverse route uses the back instructions`() {
        val route = assertNotNull(router.route("library", "entrance_main"))
        assertEquals(listOf("library_door", "hall_main", "entrance_main"), route.steps.map { it.to.id })
        assertEquals(Turn.LEFT, route.steps[1].turn)
        assertEquals("Turn left into the main hallway.", route.steps[1].instruction)
    }

    @Test fun `step free route takes the lift`() {
        val normal = assertNotNull(router.route("entrance_main", "class_204"))
        assertTrue(normal.steps.any { it.to.id == "stairs_a" })
        val stepFree = assertNotNull(router.route("entrance_main", "class_204", stepFree = true))
        assertFalse(stepFree.steps.any { it.to.id == "stairs_a" })
        assertTrue(stepFree.steps.any { it.to.id == "lift" })
    }

    @Test fun `unknown places give no route`() {
        assertNull(router.route("entrance_main", "nowhere"))
        assertNull(router.route("nowhere", "library"))
    }

    @Test fun `session moves one confirmed checkpoint at a time`() {
        val session = SchoolSession(assertNotNull(router.route("entrance_main", "library")))
        assertEquals("entrance_main", session.lastConfirmed.id)
        assertEquals("hall_main", session.currentStep?.to?.id)
        session.confirmCheckpoint()
        assertEquals("hall_main", session.lastConfirmed.id)
        session.confirmCheckpoint()
        assertFalse(session.arrived)
        assertNull(session.confirmCheckpoint())
        assertTrue(session.arrived)
        assertEquals("library", session.lastConfirmed.id)
    }

    @Test fun `map survives a save and load`() {
        assertEquals(map, SchoolMap.fromJson(map.toJson()))
    }

    @Test fun `wristband commands match the spec`() {
        assertEquals('L', VibrationCommand.forTurn(Turn.LEFT)?.code)
        assertEquals('R', VibrationCommand.forTurn(Turn.RIGHT)?.code)
        assertNull(VibrationCommand.forTurn(Turn.STRAIGHT))
        assertEquals("6E400001-B5A3-F393-E0A9-E50E24DCCA9E", WristbandBle.SERVICE_UUID)
        assertEquals("6E400002-B5A3-F393-E0A9-E50E24DCCA9E", WristbandBle.WRITE_CHARACTERISTIC_UUID)
    }
}
