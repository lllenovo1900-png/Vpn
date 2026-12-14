package com.v2ray.ang.ui.mobile.main

internal enum class ShieldMode(val label: String) {
    ECO("Eco"), INTELLIGENCE("Intelligence"), TURBO("Turbo")
}

internal object ShieldPolicy {
    fun sampleMs(mode: ShieldMode, saving: Boolean, running: Boolean): Long =
        if (!running) 30_000L else if (saving || mode == ShieldMode.ECO) 30_000L
        else if (mode == ShieldMode.TURBO) 5_000L else 15_000L

    fun probeMs(mode: ShieldMode, saving: Boolean, failures: Int, stable: Int): Long {
        if (saving || mode == ShieldMode.ECO) return 300_000L
        if (failures > 0) return 60_000L
        if (mode == ShieldMode.TURBO) return 60_000L
        return if (stable >= 3) 240_000L else 120_000L
    }

    // Smoothed success fraction; latency only breaks close reliability scores.
    // Unknown or sparse measurements never become recommendations.
    fun rank(n: Int, good: Int, latency: Long): Double? {
        if (n < 3 || good !in 0..n || good == 0) return null
        return (good + 2.0) / (n + 4.0) -
            (latency.coerceIn(0L, 2000L) / 2000.0) * .06
    }

    fun latency(previous: Long, measured: Long): Long =
        if (measured < 0L) previous
        else if (previous <= 0L) measured.coerceAtMost(60_000L)
        else (previous.coerceAtMost(60_000L) * 3 + measured.coerceAtMost(60_000L)) / 4

    fun shouldOfferRecovery(failures: Int, sameNetwork: Boolean, alreadyOffered: Boolean): Boolean =
        failures >= 2 && sameNetwork && !alreadyOffered
}
