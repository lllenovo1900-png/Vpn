package com.v2ray.ang.handler

import java.net.URLDecoder
import java.util.Locale

internal object ShieldSubscriptionPolicy {
    fun headers(id: String?, os: String, model: String): Map<String, String> {
        if (id == null || !Regex("^[a-zA-Z0-9=-]{10,64}$").matches(id)) return emptyMap()
        fun safe(s: String) = s.filter { it in ' '..'~' }.take(100)
        return mapOf("X-HWID" to id, "X-Device-OS" to "Android",
            "X-Ver-OS" to safe(os), "X-Device-Model" to safe(model))
    }

    fun maySend(https: Boolean, sameOrigin: Boolean, allowRedirect: Boolean): Boolean =
        https && (sameOrigin || allowRedirect)

    fun reason(notSupported: String?, maxReached: String?, sent: Boolean = false,
               redirected: Boolean = false, enabled: Boolean = false): String? = when {
        maxReached.equals("true", true) || maxReached == "1" -> "Лимит устройств у провайдера исчерпан."
        notSupported.equals("true", true) || notSupported == "1" -> when {
            sent -> "HWID отправлен, но провайдер его не принял. Уточните совместимость клиента у провайдера."
            enabled && redirected -> "HWID не передан на другой адрес HTTPS. При повторном импорте разрешите передачу при перенаправлении, если доверяете провайдеру."
            enabled -> "HWID включён, но не отправлен. Проверьте настройки подписки."
            else -> "Провайдер требует HWID. Включите передачу ID при повторном импорте."
        }
        else -> null
    }

    fun placeholder(name: String): String? = when (name.trim().lowercase(Locale.ROOT)) {
        "app not supported", "hwid not supported" -> "Провайдер не принял приложение или HWID. Проверьте настройки подписки."
        "limit of devices reached", "device limit reached", "max devices reached" -> "Лимит устройств у провайдера исчерпан."
        else -> null
    }

    fun bodyReason(body: String): String? = body.lineSequence().firstNotNullOfOrNull { line ->
        val value = line.trim()
        placeholder(value) ?: if (!value.startsWith("vless://", true) || '#' !in value) null
        else runCatching { URLDecoder.decode(value.substringAfterLast('#').trim(), "UTF-8") }
            .getOrNull()?.let(::placeholder)
    }

    // Only fixed messages, status codes and booleans. Never copy a response body or URL.
    fun failure(code: Int?, sent: Boolean, format: String, hasBody: Boolean): String {
        val detail = when {
            code == 401 || code == 403 -> "Провайдер отказал в доступе. Проверьте подписку, разрешённый клиент и HWID."
            code == 404 || code == 410 -> "Ссылка не найдена или больше не действует."
            code == 429 -> "Провайдер ограничил частоту запросов. Повторите позднее."
            code != null && code in 500..599 -> "Сервис провайдера временно недоступен."
            code == null -> "HTTP-ответ не получен. Проверьте сеть и доступность адреса."
            else -> if (hasBody) "Ответ получен, но совместимые профили не найдены ($format)." else "Пустой или недоступный ответ."
        }
        return "HTTP: " + (code?.toString() ?: "нет ответа") + " · HWID: " +
            (if (sent) "отправлен" else "не отправлен") + ". " + detail
    }

    fun shouldRetryDirect(code: Int?, denial: String?): Boolean =
        denial == null && (code == null || code in 500..599)

}
