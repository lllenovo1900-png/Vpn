package com.v2ray.ang.ui.mobile.main

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldServerOrderTest {
    @Test fun hidesOnlyEmptyInternalPlaceholder() {
        assertFalse(ShieldServerOrder.showGroup(true, 0, false))
        assertTrue(ShieldServerOrder.showGroup(true, 1, false))
        assertTrue(ShieldServerOrder.showGroup(true, 0, true))
        assertTrue(ShieldServerOrder.showGroup(false, 0, false))
    }

    @Test fun bestPingIgnoresFailuresAndUntestedProfiles() {
        assertEquals(3, ShieldServerOrder.bestIndex(listOf(null, -1L, 200L, 35L, 82L)))
        assertNull(ShieldServerOrder.bestIndex(listOf(null, -1L, -5L)))
        assertNull(ShieldServerOrder.bestIndex(emptyList()))
        assertEquals(1, ShieldServerOrder.bestIndex(listOf(120L, 0L, 0L)))
        assertEquals(0, ShieldServerOrder.bestIndex(listOf(Long.MAX_VALUE)))
    }

    @Test fun sortsSuccessfulBeforeUnknownAndFailed() {
        val values = listOf<Long?>(-1, 200, null, 0, 40)
        assertEquals(listOf<Long?>(0, 40, 200, null, -1), values.sortedWith(
            compareBy<Long?> { ShieldServerOrder.rank(it) }.thenBy { ShieldServerOrder.delayOrder(it) }))
    }
    @Test fun neverCallsUnknownOrFailureWorking() {
        assertFalse(ShieldServerOrder.matches(ShieldServerFilter.WORKING, null))
        assertFalse(ShieldServerOrder.matches(ShieldServerFilter.WORKING, -1))
        assertTrue(ShieldServerOrder.matches(ShieldServerFilter.WORKING, 0))
        assertTrue(ShieldServerOrder.matches(ShieldServerFilter.FAILED, -1))
        assertTrue(ShieldServerOrder.matches(ShieldServerFilter.UNTESTED, null))
    }
}
