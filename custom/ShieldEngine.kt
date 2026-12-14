package com.v2ray.ang.ui.mobile.main

internal enum class ShieldInput(val label: String) {
    EMPTY("Нет данных"), SUBSCRIPTION("HTTPS-подписка"), HTTP("HTTP-подписка (без TLS)"),
    NODE("Ссылка или список серверов"), CLASH("Clash / Mihomo: совместимые узлы"),
    SING("sing-box: совместимые узлы"), XRAY("Xray JSON"), ENCRYPTED("Закрытая подписка Happ"),
    UNKNOWN("Текст / Base64 / другой формат")
}
internal enum class ShieldHealth(val label: String) {
    OFF("VPN отключён"), STARTING("Туннель ещё не подтверждён"),
    NO_NETWORK("Нет доступного сетевого маршрута"), FAILED("Последний тест ядра неудачен"),
    OK("Последний тест Xray успешен"), UNTESTED("VPN запущен, доступность не проверена")
}
internal object ShieldEngine {
    fun classify(input: String): ShieldInput {
        val text = input.trim().trimStart('\uFEFF').trim()
        return when {
            text.isEmpty() -> ShieldInput.EMPTY
            text.startsWith("happ://crypt", true) -> ShieldInput.ENCRYPTED
            text.startsWith("https://", true) -> ShieldInput.SUBSCRIPTION
            text.startsWith("http://", true) -> ShieldInput.HTTP
            listOf("vless://", "vmess://", "trojan://", "ss://", "socks://", "socks5://", "hysteria2://", "hy2://", "wireguard://", "masque://").any { text.startsWith(it, true) } -> ShieldInput.NODE
            Regex("(?m)^\\s*proxies\\s*:").containsMatchIn(text) || Regex("\"proxies\"\\s*:").containsMatchIn(text) -> ShieldInput.CLASH
            text.startsWith("{") && Regex("\"outbounds\"\\s*:").containsMatchIn(text) ->
                if (Regex("\"protocol\"\\s*:").containsMatchIn(text)) ShieldInput.XRAY else ShieldInput.SING
            else -> ShieldInput.UNKNOWN
        }
    }

    fun health(running: Boolean, hasSession: Boolean, internet: Boolean?, test: Long?): ShieldHealth = when {
        !running -> ShieldHealth.OFF
        !hasSession -> ShieldHealth.STARTING
        internet == false -> ShieldHealth.NO_NETWORK
        test != null && test < 0 -> ShieldHealth.FAILED
        test != null -> ShieldHealth.OK
        else -> ShieldHealth.UNTESTED
    }

    // Only recommend measured alternatives, never automatically switch or weaken security.
    fun recoveryRank(samples: Int, good: Int, latency: Long): Double? {
        if (samples < 3 || good !in 0..samples || good.toDouble() / samples < .75) return null
        return ShieldPolicy.rank(samples, good, latency)
    }
}
