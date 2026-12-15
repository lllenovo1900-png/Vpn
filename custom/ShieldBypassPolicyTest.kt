package com.v2ray.ang.ui.mobile.main

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldBypassPolicyTest {
    @Test fun neverInterpretsProxyAllowlistAsDirectExceptions() {
        val previous = ShieldBypassConfig(true, false, setOf("app.one"))
        assertTrue(previous.selectiveProxy)
        assertTrue(previous.directPackages.isEmpty())
    }

    @Test fun onlyExplicitlySelectedPackagesBypass() {
        val result = ShieldBypassPolicy.requested(setOf("app.one", "shield", ""), "shield")
        assertEquals(ShieldBypassConfig(true, true, setOf("app.one")), result)
    }

    @Test fun removingLastExceptionRestoresNormalVpnRouting() {
        assertEquals(ShieldBypassConfig(false, true, emptySet()),
            ShieldBypassPolicy.requested(setOf("shield"), "shield"))
    }
}
