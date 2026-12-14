package com.v2ray.ang.service

internal object ShieldPingPolicy {
    // Limit simultaneous native cores so local CPU/memory saturation does not
    // turn a reachable server into a false timeout. Respect lower user limits.
    fun parallelism(configured: Int, cores: Int, lowRam: Boolean): Int {
        val ceiling = if (lowRam) 4 else (cores.coerceIn(1, 8) * 2).coerceIn(4, 16)
        return configured.coerceIn(1, ceiling)
    }
    fun shouldRetry(delay: Long, attempt: Int): Boolean = delay < 0 && attempt == 1
}
