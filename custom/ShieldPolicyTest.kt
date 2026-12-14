package com.v2ray.ang.ui.mobile.main

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldPolicyTest {
    @Test fun batterySaverWinsOverTurbo() {
        assertEquals(30_000L, ShieldPolicy.sampleMs(ShieldMode.TURBO, true, true))
        assertEquals(300_000L, ShieldPolicy.probeMs(ShieldMode.TURBO, true, 2, 0))
    }
    @Test fun stableConnectionBacksOff() {
        assertTrue(ShieldPolicy.probeMs(ShieldMode.INTELLIGENCE, false, 0, 3) >
            ShieldPolicy.probeMs(ShieldMode.INTELLIGENCE, false, 0, 0))
        assertEquals(60_000L, ShieldPolicy.probeMs(ShieldMode.INTELLIGENCE, false, 1, 0))
    }
    @Test fun prefersReliableOverMerelyFast() {
        assertNull(ShieldPolicy.rank(2, 2, 10))
        assertNull(ShieldPolicy.rank(5, 0, 10))
        assertTrue(ShieldPolicy.rank(20, 20, 500)!! > ShieldPolicy.rank(20, 12, 10)!!)
        assertEquals(125L, ShieldPolicy.latency(100, 200))
        assertEquals(100L, ShieldPolicy.latency(100, -1))
    }
    @Test fun recoveryRequiresRepeatedFailuresAndStableNetwork() {
        assertFalse(ShieldPolicy.shouldOfferRecovery(1, true, false))
        assertFalse(ShieldPolicy.shouldOfferRecovery(2, false, false))
        assertFalse(ShieldPolicy.shouldOfferRecovery(2, true, true))
        assertTrue(ShieldPolicy.shouldOfferRecovery(2, true, false))
    }
}
