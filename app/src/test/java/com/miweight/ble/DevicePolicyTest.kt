package com.miweight.ble

import org.junit.Assert.*
import org.junit.Test

class DevicePolicyTest {
    private val a = ScaleDevice("AA:00:00:00:01:02", "同名", -89, 100)
    private val b = ScaleDevice("BB:00:00:00:01:03", "同名", -31, 200)
    private val both = listOf(b, a)

    @Test fun preferredWinsEvenWhenWeakAndNeverFallsBack() {
        assertEquals(a, selectDevice(a.address.lowercase(), both, 300))
        assertNull(selectDevice(a.address, listOf(b), 300))
        assertNull(selectDevice(a.address, both, 30_101))
    }

    @Test fun ambiguityRequiresChoiceAndExpiryIsStrict() {
        assertNull(selectDevice(null, both, 300))
        assertEquals(a, selectDevice(null, listOf(a), 30_100))
        assertNull(selectDevice(null, listOf(a), 30_101))
        assertEquals(b, selectDevice(null, both, 30_101))
        assertNull(selectDevice(null, emptyList(), 300))
    }

    @Test fun normalizeDeduplicateAndOrder() {
        val latest = a.copy(address = "aa0000000102", lastSeenElapsedMs = 400)
        assertEquals(listOf(latest.copy(address = a.address), b), nearbyDevices(null, both + latest, 401))
        assertEquals(listOf(a, b), nearbyDevices(a.address, both, 300))
        assertEquals(b, nearbyDevices(null, listOf(a.copy(lastSeenElapsedMs = 200), b), 300).first())
        assertNull(normalAddress("bad"))
    }

    @Test fun cannotSwitchDuringSyncOrReuseOldCallbacks() {
        val gate = DeviceSession()
        val first = gate.begin(a.address)!!
        assertNull(gate.begin(b.address))
        assertFalse(gate.accepts(first, b.address))
        gate.end()
        val next = gate.begin(a.address)!!
        assertFalse(gate.accepts(first, a.address))
        assertTrue(gate.accepts(next, a.address))
    }

    @Test fun onlyAnExistingSessionMayContinueAfterAnotherScaleAppears() {
        assertFalse(acceptsBroadcast(null, null, both, a.address, 300))
        assertTrue(acceptsBroadcast(null, a.address, both, a.address, 300))
        assertFalse(acceptsBroadcast(null, a.address, both, b.address, 300))
        assertFalse(acceptsBroadcast(null, a.address, listOf(b), b.address, 300))
        assertFalse(acceptsBroadcast(a.address, null, both, b.address, 300))
    }

    @Test fun lateAndFutureAdvertisementsCannotRefreshDevices() {
        assertFalse(freshAdvertisement(100, 201, 202))
        assertFalse(freshAdvertisement(100, 100, 30_101))
        assertTrue(freshAdvertisement(201, 201, 30_201))
        assertFalse(freshAdvertisement(202, null, 201))
    }
}
