package com.v2ray.ang.ui.mobile.compose

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.v2ray.ang.handler.MmkvManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ShieldPalette(val id: String, val title: String, val preview: Color, val deep: Color, val pale: Color, val night: Color)

val shieldPalettes = listOf(
    ShieldPalette("wallpaper", "Цвета обоев", Color(0xFFA8C7FA), Color(0xFF315DA8), Color(0xFFD8E5FF), Color(0xFF101722)),
    ShieldPalette("ocean", "Океан", Color(0xFF83CFFF), Color(0xFF075784), Color(0xFFD0EAFF), Color(0xFF0D1923)),
    ShieldPalette("lavender", "Лаванда", Color(0xFFD0BCFF), Color(0xFF65449A), Color(0xFFEEE1FF), Color(0xFF1C1426)),
    ShieldPalette("mint", "Мята", Color(0xFF85E5B2), Color(0xFF125D40), Color(0xFFC9F5DC), Color(0xFF101E18)),
    ShieldPalette("peach", "Персик", Color(0xFFFFB68E), Color(0xFF8C4220), Color(0xFFFFE1D2), Color(0xFF241711)),
    ShieldPalette("rose", "Розовый кварц", Color(0xFFFFB3D1), Color(0xFF8A365C), Color(0xFFFFDCEB), Color(0xFF25151D)),
    ShieldPalette("lemon", "Лимон", Color(0xFFE9D875), Color(0xFF645500), Color(0xFFF9EFB0), Color(0xFF201C0D)),
    ShieldPalette("amoled", "AMOLED", Color(0xFF9EF7B2), Color(0xFF17633D), Color(0xFFBDF5CF), Color.Black)
)

object ShieldThemeManager {
    private const val KEY = "shield_palette_v4"
    private val _palette = MutableStateFlow(MmkvManager.decodeSettingsString(KEY, "wallpaper") ?: "wallpaper")
    val palette = _palette.asStateFlow()
    fun select(id: String) {
        if (shieldPalettes.none { it.id == id }) return
        MmkvManager.encodeSettings(KEY, id)
        _palette.value = id
        if (id == "wallpaper") ThemeManager.setDynamicColorEnabled(true)
        if (id == "amoled") ThemeManager.setThemeMode("2")
    }
}

private fun mix(a: Color, b: Color, t: Float): Color = Color(
    a.red + (b.red - a.red) * t,
    a.green + (b.green - a.green) * t,
    a.blue + (b.blue - a.blue) * t
)

fun shieldColorScheme(base: ColorScheme, id: String, dark: Boolean): ColorScheme {
    val p = shieldPalettes.firstOrNull { it.id == id && it.id != "wallpaper" } ?: return base
    val isBlack = id == "amoled"
    val ink = Color(0xFF17201D)
    val white = Color.White
    val text = if (dark) Color(0xFFF2F2F5) else Color(0xFF1D2025)
    val muted = if (dark) Color(0xFFC2C7CE) else Color(0xFF474B53)
    val bg = if (dark) p.night else mix(white, p.pale, .24f)
    val low = if (dark) mix(bg, p.preview, .035f) else mix(white, p.pale, .38f)
    val panel = if (dark) mix(bg, p.preview, .075f) else mix(white, p.pale, .56f)
    val high = if (dark) mix(bg, p.preview, .13f) else mix(white, p.pale, .76f)
    val highest = if (dark) mix(bg, p.preview, .19f) else p.pale
    val main = if (dark) p.preview else p.deep
    val container = if (dark) mix(p.deep, p.night, .30f) else p.pale
    val onContainer = if (dark) p.pale else ink
    return base.copy(
        primary = main, onPrimary = if (dark) ink else white,
        primaryContainer = container, onPrimaryContainer = onContainer,
        secondary = main, onSecondary = if (dark) ink else white,
        secondaryContainer = container, onSecondaryContainer = onContainer,
        tertiary = main, onTertiary = if (dark) ink else white,
        tertiaryContainer = container, onTertiaryContainer = onContainer,
        background = bg, onBackground = text, surface = bg, onSurface = text,
        surfaceVariant = highest, onSurfaceVariant = muted,
        outline = if (dark) Color(0xFF9399A2) else Color(0xFF747982),
        outlineVariant = if (dark) mix(bg, p.preview, .30f) else mix(white, p.deep, .25f),
        surfaceTint = main, surfaceContainerLowest = if (isBlack && dark) Color.Black else bg,
        surfaceContainerLow = low, surfaceContainer = panel, surfaceContainerHigh = high,
        surfaceContainerHighest = highest, surfaceBright = if (dark) highest else white,
        surfaceDim = if (dark) bg else highest,
        inverseSurface = if (dark) Color(0xFFF2F2F5) else Color(0xFF303238),
        inverseOnSurface = if (dark) ink else white, inversePrimary = if (dark) p.deep else p.preview
    )
}
