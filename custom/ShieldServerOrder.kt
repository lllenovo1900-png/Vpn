package com.v2ray.ang.ui.mobile.main

internal enum class ShieldServerFilter(val title: String) {
    ALL("Все"), WORKING("Рабочие"), FAILED("Не прошли"), UNTESTED("Без теста")
}
internal object ShieldServerOrder {
    // The internal import bucket is not a real subscription when empty.
    fun showGroup(isDefault: Boolean, profileCount: Int, hasUrl: Boolean): Boolean =
        !isDefault || profileCount > 0 || hasUrl

    // Return the first lowest successful measurement; null and failure never win.
    fun bestIndex(delays: List<Long?>): Int? {
        var index: Int? = null
        var best = Long.MAX_VALUE
        delays.forEachIndexed { i, delay ->
            if (delay != null && delay >= 0L && (index == null || delay < best)) {
                index = i
                best = delay
            }
        }
        return index
    }

    fun matches(filter: ShieldServerFilter, delay: Long?): Boolean = when (filter) {
        ShieldServerFilter.ALL -> true
        ShieldServerFilter.WORKING -> delay != null && delay >= 0
        ShieldServerFilter.FAILED -> delay != null && delay < 0
        ShieldServerFilter.UNTESTED -> delay == null
    }
    fun rank(delay: Long?): Int = when {
        delay == null -> 1
        delay < 0 -> 2
        else -> 0
    }
    fun delayOrder(delay: Long?): Long = delay?.takeIf { it >= 0 } ?: Long.MAX_VALUE
    fun label(delay: Long?): String = when {
        delay == null -> "Без проверки"
        delay < 0 -> "Тест не пройден"
        else -> "${delay} мс"
    }
}
