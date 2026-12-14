package com.v2ray.ang.ui.mobile.main

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldServerOrderTest {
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
