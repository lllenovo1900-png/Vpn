package com.v2ray.ang.ui.mobile.main

internal data class ShieldBypassConfig(
    val enabled: Boolean,
    val bypass: Boolean,
    val packages: Set<String>
) {
    val selectiveProxy: Boolean get() = enabled && !bypass && packages.isNotEmpty()
    val directPackages: Set<String> get() = if (bypass) packages else emptySet()
}

internal object ShieldBypassPolicy {
    fun requested(packages: Set<String>, ownPackage: String): ShieldBypassConfig {
        val clean = packages.filter { it.isNotBlank() && it != ownPackage }.toSet()
        return ShieldBypassConfig(clean.isNotEmpty(), true, clean)
    }
}
