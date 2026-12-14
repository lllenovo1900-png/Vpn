package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldSubscriptionPolicyTest {
    @Test fun optInHeaders() {
        assertTrue(ShieldSubscriptionPolicy.headers(null, "16", "Pixel").isEmpty())
        val result = ShieldSubscriptionPolicy.headers("0123456789abcdef", "16", "Pixel")
        assertEquals("0123456789abcdef", result["X-HWID"])
        assertEquals("Android", result["X-Device-OS"])
        assertEquals("Pixel", result["X-Device-Model"])
    }
    @Test fun refusalIsNotAValidServer() {
        assertNotNull(ShieldSubscriptionPolicy.reason("true", null))
        assertNotNull(ShieldSubscriptionPolicy.reason(null, "1"))
        assertNull(ShieldSubscriptionPolicy.reason("false", null))
        assertNotNull(ShieldSubscriptionPolicy.bodyReason("vless://dummy@example.invalid:443#App%20not%20supported"))
        assertNull(ShieldSubscriptionPolicy.bodyReason("vless://dummy@example.invalid:443#My%20server"))
    }
}
