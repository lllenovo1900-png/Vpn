package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldSubscriptionPolicyTest {
    @Test fun denialAndRateLimitsDoNotTriggerSecondRequest() {
        assertFalse(ShieldSubscriptionPolicy.shouldRetryDirect(403, null))
        assertFalse(ShieldSubscriptionPolicy.shouldRetryDirect(429, null))
        assertFalse(ShieldSubscriptionPolicy.shouldRetryDirect(null, "denied"))
        assertTrue(ShieldSubscriptionPolicy.shouldRetryDirect(null, null))
        assertTrue(ShieldSubscriptionPolicy.shouldRetryDirect(502, null))
        assertTrue(ShieldSubscriptionPolicy.failure(403, true, "", false).contains("403"))
        assertNotNull(ShieldSubscriptionPolicy.bodyReason("App not supported"))
    }

    @Test fun optInHeaders() {
        assertTrue(ShieldSubscriptionPolicy.headers(null, "16", "Pixel").isEmpty())
        val result = ShieldSubscriptionPolicy.headers("0123456789abcdef", "16", "Pixel")
        assertEquals("0123456789abcdef", result["X-HWID"])
        assertEquals("Android", result["X-Device-OS"])
        assertEquals("Pixel", result["X-Device-Model"])
    }
    @Test fun redirectPolicyAndActualTransmission() {
        assertFalse(ShieldSubscriptionPolicy.maySend(false, true, true))
        assertTrue(ShieldSubscriptionPolicy.maySend(true, true, false))
        assertFalse(ShieldSubscriptionPolicy.maySend(true, false, false))
        assertTrue(ShieldSubscriptionPolicy.maySend(true, false, true))
        assertTrue(ShieldSubscriptionPolicy.headers("short", "16", "Pixel").isEmpty())
        assertTrue(ShieldSubscriptionPolicy.reason("true", null, sent = true)!!.contains("отправлен"))
        assertTrue(ShieldSubscriptionPolicy.reason("true", null, redirected = true, enabled = true)!!.contains("перенаправлении"))
    }

    @Test fun refusalIsNotAValidServer() {
        assertNotNull(ShieldSubscriptionPolicy.reason("true", null))
        assertNotNull(ShieldSubscriptionPolicy.reason(null, "1"))
        assertNull(ShieldSubscriptionPolicy.reason("false", null))
        assertNotNull(ShieldSubscriptionPolicy.bodyReason("vless://dummy@example.invalid:443#App%20not%20supported"))
        assertNull(ShieldSubscriptionPolicy.bodyReason("vless://dummy@example.invalid:443#My%20server"))
    }
}
