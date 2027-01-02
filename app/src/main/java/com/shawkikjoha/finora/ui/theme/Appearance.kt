package com.shawkikjoha.finora.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shawkikjoha.finora.backup.editPortable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import com.shawkikjoha.finora.domain.BaseCurrency
import java.io.IOException

internal enum class DisplayMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

internal enum class Palette(val label: String, val rgb: Int) {
    DYNAMIC("Dynamic", 0x38683E), FOREST("Forest", 0x38683E),
    MOCHA("Mocha", 0x95664F), TEAL("Teal", 0x00796B),
    TURQUOISE("Turquoise", 0x13BBD0), MONOCHROME("Monochrome", 0x777777),
    CUSTOM("Custom RGB", 0x00796B)
}

internal enum class CurrencyStyle {
    SIGN, CODE;

    fun markFor(unit: BaseCurrency) = if (this == CODE) unit.name else unit.symbol
    fun prefixFor(unit: BaseCurrency) = markFor(unit) + if (this == CODE || unit.symbol.last().isLetter()) " " else ""
    val mark get() = markFor(baseCurrency)
    val prefix get() = prefixFor(baseCurrency)
}

internal data class Appearance(
    val mode: DisplayMode = DisplayMode.SYSTEM,
    val palette: Palette = Palette.DYNAMIC,
    val rgb: Int = Palette.CUSTOM.rgb,
    val black: Boolean = false,
    val currency: CurrencyStyle = CurrencyStyle.SIGN,
    val unit: BaseCurrency = BaseCurrency.BDT,
    val dateStyle: DateStyle = DateStyle.SYSTEM,
    val clockStyle: ClockStyle = ClockStyle.SYSTEM,
) {
    init { require(rgb in 0..0xFFFFFF) }
    fun encode() = "${mode.name}:${palette.name}:$rgb" +
        when {
            dateStyle != DateStyle.SYSTEM || clockStyle != ClockStyle.SYSTEM ->
                ":$black:${currency.name}:${unit.name}:${dateStyle.name}:${clockStyle.name}"
            unit != BaseCurrency.BDT -> ":$black:${currency.name}:${unit.name}"
            black || currency != CurrencyStyle.SIGN -> ":$black:${currency.name}"
            else -> ""
        }
    fun dark(system: Boolean) = if (mode == DisplayMode.SYSTEM) system else mode == DisplayMode.DARK
    suspend fun save(store: DataStore<Preferences>) {
        store.editPortable { it[key] = encode() }
    }
    companion object {
        val key = stringPreferencesKey("appearance-v1")
        fun decode(raw: String): Appearance {
            val fields = raw.split(':')
            require(fields.size == 3 || fields.size in 5..6 || fields.size == 8)
            return Appearance(DisplayMode.valueOf(fields[0]), Palette.valueOf(fields[1]), fields[2].toInt(),
                fields.getOrNull(3)?.toBooleanStrict() ?: false,
                fields.getOrNull(4)?.let(CurrencyStyle::valueOf) ?: CurrencyStyle.SIGN,
                fields.getOrNull(5)?.let(BaseCurrency::valueOf) ?: BaseCurrency.BDT,
                fields.getOrNull(6)?.let(DateStyle::valueOf) ?: DateStyle.SYSTEM,
                fields.getOrNull(7)?.let(ClockStyle::valueOf) ?: ClockStyle.SYSTEM)
                .also { require(it.encode() == raw) }
        }
    }
}

@Composable
internal fun savedAppearance(store: DataStore<Preferences>): Appearance? {
    val values = remember(store) {
        store.data.map { prefs -> prefs[Appearance.key]?.let(Appearance::decode) ?: Appearance() }
            .catch { if (it is IOException || it is IllegalArgumentException) emit(Appearance()) else throw it }
    }
    return values.collectAsStateWithLifecycle(null).value
}

// Derive neutral surfaces and accent roles separately so even very bright seeds have readable labels.
internal fun seededScheme(rgb: Int, dark: Boolean): ColorScheme {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(rgb or 0xFF000000.toInt(), hsl)
    fun tone(light: Int, night: Int, strength: Float = 1f, rotation: Float = 0f): Color {
        val saturation = hsl[1].coerceAtMost(.83f) * strength
        return Color(ColorUtils.HSLToColor(floatArrayOf((hsl[0] + rotation) % 360f, saturation,
            (if (dark) night else light) / 100f)))
    }
    val surface = tone(98, 6, .16f)
    val ink = tone(10, 92, .1f)
    val primary = tone(31, 78).onSurfaceOf(surface)
    val secondary = tone(33, 78, .42f).onSurfaceOf(surface)
    val tertiary = tone(34, 80, .62f, 44f).onSurfaceOf(surface)
    val onAccent = if (dark) Color.Black else Color.White
    val container = tone(89, 20, .78f)
    val muted = tone(90, 21, .33f)
    val contrast = tone(90, 20, .5f, 44f)
    val variant = tone(90, 19, .16f)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary, onPrimary = onAccent.onSurfaceOf(primary),
        primaryContainer = container, onPrimaryContainer = ink.onSurfaceOf(container),
        secondary = secondary, onSecondary = onAccent.onSurfaceOf(secondary),
        secondaryContainer = muted, onSecondaryContainer = ink.onSurfaceOf(muted),
        tertiary = tertiary, onTertiary = onAccent.onSurfaceOf(tertiary),
        tertiaryContainer = contrast, onTertiaryContainer = ink.onSurfaceOf(contrast),
        background = surface, onBackground = ink, surface = surface, onSurface = ink,
        surfaceTint = primary, surfaceVariant = variant, onSurfaceVariant = tone(30, 79, .15f),
        surfaceBright = tone(99, 24, .14f), surfaceDim = tone(86, 6, .14f),
        surfaceContainerLowest = tone(100, 4, .14f), surfaceContainerLow = tone(96, 10, .14f),
        surfaceContainer = tone(94, 13, .14f), surfaceContainerHigh = tone(92, 16, .14f),
        surfaceContainerHighest = variant, outline = tone(46, 60, .15f), outlineVariant = tone(79, 29, .15f),
        inverseSurface = ink, inverseOnSurface = surface, inversePrimary = tone(80, 29).onSurfaceOf(ink),
    )
}

@Composable
internal fun AppearanceTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark = appearance.dark(isSystemInDarkTheme())
    val palette = appearance.palette
    val seed = when (palette) {
        Palette.DYNAMIC, Palette.FOREST -> null
        Palette.CUSTOM -> appearance.rgb
        else -> palette.rgb
    }
    // Keep one composition identity so switching palettes preserves dialogs and navigation.
    FinoraTheme(darkTheme = dark, dynamicColor = palette == Palette.DYNAMIC, seed = seed, pureBlack = appearance.black, content = content)
}
