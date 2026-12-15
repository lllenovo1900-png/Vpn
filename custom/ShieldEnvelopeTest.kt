package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Base64

class ShieldEnvelopeTest {
    private val node = "vless://11111111-1111-4111-8111-111111111111@example.invalid:443?security=reality&encryption=mlkem768x25519plus.native.0rtt&pbk=abc#Demo"
    @Test fun preservesAllProtocolParameters() {
        assertEquals(node, ShieldEnvelope.prepare("  \uFEFF" + node + "  "))
        assertEquals(node, ShieldEnvelope.prepare(node.replaceFirst("vless", "VLESS")))
    }
    @Test fun unwrapsBase64AndStringArrays() {
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(("\uFEFF " + node + "\n").toByteArray())
        assertEquals(node, ShieldEnvelope.prepare(encoded))
        assertEquals(node, ShieldEnvelope.prepare("[\"$node\"]"))
    }
    @Test fun handlesBase64NativeJsonWithoutChangingIt() {
        val json = """{"outbounds":[{"protocol":"vless","settings":{}}]}"""
        assertEquals(json, ShieldEnvelope.prepare(Base64.getEncoder().encodeToString(json.toByteArray())))
        assertEquals(json, ShieldEnvelope.prepare(json))
    }
    @Test fun closedLinksAndHtmlAreNotTransformed() {
        val closed = "happ://crypt5/opaque"
        assertEquals(closed, ShieldEnvelope.prepare(closed))
        assertEquals("закрытая ссылка Happ", ShieldEnvelope.format(closed))
        assertEquals("HTML или веб-страница", ShieldEnvelope.format("<html>error</html>"))
    }
}
