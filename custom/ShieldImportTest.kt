package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldImportTest {
    @Test fun wrappedUrl() {
        assertEquals("https://example.invalid/sub?a=b&c=d",
            ShieldImport.normalize("sing-box://import-remote-profile?url=https%3A%2F%2Fexample.invalid%2Fsub%3Fa%3Db%26c%3Dd"))
        assertTrue(ShieldImport.normalize("clash://install-config?url=http%3A%2F%2Fexample.invalid").startsWith("clash:"))
    }

    @Test fun clashRealityAndWebsocket() {
        val result = ShieldImport.convert("""
            proxies:
              - {name: Reality, type: vless, server: example.invalid, port: 443, uuid: "00000000-0000-4000-8000-000000000001", tls: true, servername: example.invalid, client-fingerprint: chrome, reality-opts: {public-key: testkey, short-id: "abcd"}, flow: xtls-rprx-vision}
              - {name: WS, type: trojan, server: example.invalid, port: 443, password: "example-only", network: ws, ws-opts: {path: /path, headers: {Host: example.invalid}}}
        """.trimIndent())!!
        assertEquals(0, result.rejected)
        assertEquals(2, result.profiles.size)
        assertEquals("reality", result.profiles[0].security)
        assertEquals("testkey", result.profiles[0].publicKey)
        assertEquals("abcd", result.profiles[0].shortId)
        assertEquals("/path", result.profiles[1].path)
        assertEquals(false, result.profiles[1].insecure)
    }

    @Test fun singBoxRejectsUnsupportedFields() {
        val result = ShieldImport.convert("""
          {"outbounds":[
            {"type":"selector","tag":"select"},
            {"type":"vless","tag":"ok","server":"example.invalid","server_port":443,"uuid":"00000000-0000-4000-8000-000000000001","tls":{"enabled":true,"server_name":"example.invalid"}},
            {"type":"vless","tag":"unsupported","server":"example.invalid","server_port":443,"uuid":"test","tls":{"enabled":true,"certificate":"custom"}},
            {"type":"tuic","tag":"unsupported"}
          ]}
        """.trimIndent())!!
        assertEquals(2, result.rejected)
        assertEquals(1, result.profiles.size)
        assertEquals("tls", result.profiles[0].security)
        assertNull(ShieldImport.convert("""{"outbounds":[{"protocol":"vless"}]}"""))
    }
}
