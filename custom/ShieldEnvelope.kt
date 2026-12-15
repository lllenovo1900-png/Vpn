package com.v2ray.ang.handler

import com.google.gson.JsonParser
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64
import java.util.Locale

/** Recognize open subscription envelopes without changing protocol or security parameters. */
internal object ShieldEnvelope {
    const val MAX_CHARS = 4_000_000
    private val schemes = setOf("vless", "vmess", "trojan", "ss", "socks", "socks4", "socks5",
        "hysteria2", "hy2", "wireguard", "masque")
    private fun clean(text: String) = text.trim().trimStart('\uFEFF').trim()
    private fun isNode(text: String) = text.substringBefore("://").lowercase(Locale.ROOT) in schemes && "://" in text
    private fun recognized(text: String): Boolean {
        val value = clean(text)
        return value.startsWith("{") || value.startsWith("[") ||
            value.lineSequence().any { line ->
                val t = clean(line)
                isNode(t) || t.startsWith("https://", true) || t.startsWith("http://", true) ||
                    t.startsWith("happ://crypt", true) || t.startsWith("proxies:")
            }
    }

    private fun decodeBase64(text: String): String? {
        if (text.isEmpty() || text.length > MAX_CHARS) return null
        if (!text.all { it.isWhitespace() || it in 'A'..'Z' || it in 'a'..'z' ||
                    it in '0'..'9' || it in "+/=_-" }) return null
        val compact = text.filterNot(Char::isWhitespace)
        val bytes = runCatching { Base64.getDecoder().decode(compact) }.getOrNull()
            ?: runCatching { Base64.getUrlDecoder().decode(compact) }.getOrNull() ?: return null
        return runCatching {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrNull()?.let(::clean)?.takeIf(::recognized)
    }

    fun prepare(input: String?): String {
        val initial = clean(input.orEmpty())
        if (initial.length > MAX_CHARS) return initial
        val text = decodeBase64(initial) ?: initial
        val list = if (text.startsWith("[") && text.endsWith("]")) runCatching {
            val parsed = JsonParser.parseString(text)
            if (!parsed.isJsonArray || parsed.asJsonArray.size() > 2000) null
            else parsed.asJsonArray.map { element ->
                if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) error("Not a link")
                clean(element.asString).also { require(isNode(it) && '\n' !in it && '\r' !in it) }
            }.takeIf { it.isNotEmpty() }?.joinToString("\n")
        }.getOrNull() else null
        val candidate = list ?: text
        // Never modify native JSON/YAML, TLS settings, encryption or authentication.
        if (candidate.startsWith("{") || candidate.startsWith("[") ||
            candidate.lineSequence().any { clean(it).startsWith("proxies:") }) return candidate
        if (!candidate.lineSequence().any { isNode(clean(it)) }) return candidate
        return candidate.lineSequence().joinToString("\n") { line ->
            val t = clean(line)
            if (isNode(t)) t.substringBefore("://").lowercase(Locale.ROOT) + "://" + t.substringAfter("://") else t
        }
    }

    fun format(text: String): String {
        val t = clean(text)
        return when {
            t.isEmpty() -> "пустой ответ"
            t.startsWith("happ://crypt", true) -> "закрытая ссылка Happ"
            t.startsWith("<") -> "HTML или веб-страница"
            t.startsWith("{") || t.startsWith("[") -> "JSON"
            t.lineSequence().any { clean(it).startsWith("proxies:") } -> "Clash / Mihomo YAML"
            t.lineSequence().any { isNode(clean(it)) } -> "список серверов"
            else -> "неизвестный формат"
        }
    }
}
