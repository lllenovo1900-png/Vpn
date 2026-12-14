package com.v2ray.ang.handler

import java.net.URLDecoder
import java.util.Locale

internal object ShieldSubscriptionPolicy {
    fun headers(id: String?, os: String, model: String): Map<String, String> {
        if (id.isNullOrBlank()) return emptyMap()
        fun safe(s: String) = s.filter { it in ' '..'~' }.take(100)
        return mapOf("X-HWID" to id, "X-Device-OS" to "Android",
            "X-Ver-OS" to safe(os), "X-Device-Model" to safe(model))
    }

    fun reason(notSupported: String?, maxReached: String?): String? = when {
        maxReached.equals("true", true) || maxReached == "1" -> "Лимит устройств у провайдера исчерпан."
        notSupported.equals("true", true) || notSupported == "1" -> "Провайдер требует HWID. Включите передачу ID при повторном импорте."
        else -> null
    }

    fun placeholder(name: String): String? = when (name.trim().lowercase(Locale.ROOT)) {
        "app not supported", "hwid not supported" -> "Провайдер не принял приложение или HWID. Проверьте настройки подписки."
        "limit of devices reached", "device limit reached", "max devices reached" -> "Лимит устройств у провайдера исчерпан."
        else -> null
    }

    fun bodyReason(body: String): String? = body.lineSequence().firstNotNullOfOrNull { line ->
        if (!line.trimStart().startsWith("vless://", true) || '#' !in line) null
        else runCatching { URLDecoder.decode(line.substringAfterLast('#').trim(), "UTF-8") }
            .getOrNull()?.let(::placeholder)
    }
}
