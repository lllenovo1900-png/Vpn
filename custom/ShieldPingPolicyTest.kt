package com.v2ray.ang.service

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldPingPolicyTest {
    @Test fun limitsNativeConcurrency() {
        assertEquals(4, ShieldPingPolicy.parallelism(128, 8, true))
        assertEquals(8, ShieldPingPolicy.parallelism(16, 4, false))
        assertEquals(16, ShieldPingPolicy.parallelism(128, 16, false))
        assertEquals(2, ShieldPingPolicy.parallelism(2, 8, false))
        assertEquals(1, ShieldPingPolicy.parallelism(0, 0, true))
    }
    @Test fun retriesFailuresOnlyOnce() {
        assertTrue(ShieldPingPolicy.shouldRetry(-1, 1))
        assertFalse(ShieldPingPolicy.shouldRetry(-1, 2))
        assertFalse(ShieldPingPolicy.shouldRetry(0, 1))
        assertFalse(ShieldPingPolicy.shouldRetry(42, 1))
    }
}
