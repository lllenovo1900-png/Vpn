package com.v2ray.ang.ui.mobile.main

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldEngineTest {
    @Test fun identifiesSupportedAndClosedFormats() {
        assertEquals(ShieldInput.SUBSCRIPTION, ShieldEngine.classify(" https://example.invalid/sub "))
        assertEquals(ShieldInput.HTTP, ShieldEngine.classify("http://example.invalid/sub"))
        assertEquals(ShieldInput.ENCRYPTED, ShieldEngine.classify("happ://crypt5/example"))
        assertEquals(ShieldInput.NODE, ShieldEngine.classify("vless://example"))
        assertEquals(ShieldInput.CLASH, ShieldEngine.classify("proxies:\n - name: test"))
        assertEquals(ShieldInput.XRAY, ShieldEngine.classify("""{"outbounds":[{"protocol":"vless"}]}"""))
        assertEquals(ShieldInput.SING, ShieldEngine.classify("""{"outbounds":[{"type":"vless"}]}"""))
    }
    @Test fun neverClaimsConnectedWithoutEvidence() {
        assertEquals(ShieldHealth.OFF, ShieldEngine.health(false, true, true, 10))
        assertEquals(ShieldHealth.STARTING, ShieldEngine.health(true, false, true, 10))
        assertEquals(ShieldHealth.NO_NETWORK, ShieldEngine.health(true, true, false, 10))
        assertEquals(ShieldHealth.UNTESTED, ShieldEngine.health(true, true, true, null))
        assertEquals(ShieldHealth.FAILED, ShieldEngine.health(true, true, true, -1))
        assertEquals(ShieldHealth.OK, ShieldEngine.health(true, true, true, 100))
    }
    @Test fun recoveryRequiresReliableMeasurements() {
        assertNull(ShieldEngine.recoveryRank(2, 2, 10))
        assertNull(ShieldEngine.recoveryRank(4, 2, 10))
        assertNotNull(ShieldEngine.recoveryRank(4, 3, 100))
    }
}
