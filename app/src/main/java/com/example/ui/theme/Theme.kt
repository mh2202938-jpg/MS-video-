package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

data class ThemeColorSwatch(
    val name: String,
    val argb: Long
) {
    val color: Color get() = Color(argb)
}

/**
 * Full-spectrum color palette for MS Player single-color and multi-color mixing.
 */
val FULL_THEME_COLOR_PALETTE: List<ThemeColorSwatch> = listOf(
    ThemeColorSwatch("Neon Violet", 0xFF7C3AEDL),
    ThemeColorSwatch("Electric Purple", 0xFFA855F7L),
    ThemeColorSwatch("Cyber Cyan", 0xFF22D3EEL),
    ThemeColorSwatch("Electric Blue", 0xFF3B82F6L),
    ThemeColorSwatch("Ocean Sky", 0xFF0EA5E9L),
    ThemeColorSwatch("Emerald", 0xFF22C55EL),
    ThemeColorSwatch("Mint Teal", 0xFF14B8A6L),
    ThemeColorSwatch("Lime Neon", 0xFF84CC16L),
    ThemeColorSwatch("Amber Gold", 0xFFF59E0BL),
    ThemeColorSwatch("Solar Yellow", 0xFFEAB308L),
    ThemeColorSwatch("Sunset Orange", 0xFFF97316L),
    ThemeColorSwatch("Coral Flame", 0xFFFF6B6BL),
    ThemeColorSwatch("Crimson Red", 0xFFEF4444L),
    ThemeColorSwatch("Rose Pink", 0xFFF43F5EL),
    ThemeColorSwatch("Hot Magenta", 0xFFEC4899L),
    ThemeColorSwatch("Fuchsia", 0xFFD946EFL),
    ThemeColorSwatch("Royal Indigo", 0xFF6366F1L),
    ThemeColorSwatch("Warm Bronze", 0xFFD97706L),
    ThemeColorSwatch("Arctic Silver", 0xFF94A3B8L),
    ThemeColorSwatch("Pure Ice", 0xFFE2E8F0L)
)

object ThemeColorMixer {
    fun blendColors(argbs: List<Long>): Color {
        if (argbs.isEmpty()) return NeonViolet
        val colors = argbs.map { Color(it) }
        var r = 0f
        var g = 0f
        var b = 0f
        colors.forEach { c ->
            r += c.red
            g += c.green
            b += c.blue
        }
        val n = colors.size.toFloat()
        return Color(
            red = (r / n).coerceIn(0f, 1f),
            green = (g / n).coerceIn(0f, 1f),
            blue = (b / n).coerceIn(0f, 1f),
            alpha = 1f
        )
    }

    fun buildAccentBrush(argbs: List<Long>, fallbackPrimary: Color, fallbackSecondary: Color): Brush {
        val stops = when {
            argbs.size >= 2 -> argbs.map { Color(it) }
            argbs.size == 1 -> {
                val c = Color(argbs.first())
                listOf(c, lerp(c, Color.White, 0.25f))
            }
            else -> listOf(fallbackPrimary, fallbackSecondary)
        }
        return Brush.linearGradient(stops)
    }

    fun buildMixedColorScheme(argbs: List<Long>, isDark: Boolean): ColorScheme {
        val primary = if (argbs.size == 1) Color(argbs[0]) else blendColors(argbs)
        val secondary = when {
            argbs.size >= 2 -> Color(argbs[1])
            else -> lerp(primary, CyberCyan, 0.45f)
        }
        val tertiary = when {
            argbs.size >= 3 -> Color(argbs[2])
            argbs.size == 2 -> Color(argbs[0])
            else -> lerp(primary, ElectricPurple, 0.4f)
        }
        val onPrimary = if (primary.luminance() > 0.55f) Color(0xFF0A0A14) else Color.White
        val onSecondary = if (secondary.luminance() > 0.55f) Color(0xFF0A0A14) else Color.White

        return if (isDark) {
            val bg = lerp(Color(0xFF06060D), primary, 0.08f)
            val surf = lerp(Color(0xFF0D0D1A), primary, 0.11f)
            val surfHigh = lerp(Color(0xFF16162A), primary, 0.14f)
            darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = lerp(Color(0xFF101022), primary, 0.38f),
                onPrimaryContainer = Color.White,
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = lerp(Color(0xFF101828), secondary, 0.32f),
                onSecondaryContainer = Color.White,
                tertiary = tertiary,
                onTertiary = Color.White,
                background = bg,
                onBackground = InkPrimary,
                surface = surf,
                onSurface = InkPrimary,
                surfaceVariant = surfHigh,
                onSurfaceVariant = InkSecondary,
                surfaceContainerLowest = bg,
                surfaceContainerLow = lerp(bg, surf, 0.5f),
                surfaceContainer = surf,
                surfaceContainerHigh = surfHigh,
                surfaceContainerHighest = lerp(surfHigh, primary, 0.16f),
                outline = lerp(Color(0xFF2E2E4A), primary, 0.35f),
                outlineVariant = lerp(Color(0xFF1E1E36), primary, 0.22f),
                error = AlertCrimson,
                onError = Color.White
            )
        } else {
            val bg = lerp(LightCanvas, primary, 0.05f)
            val surf = lerp(Color.White, primary, 0.03f)
            val surfHigh = lerp(Color(0xFFECEBF8), primary, 0.12f)
            lightColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = lerp(Color.White, primary, 0.22f),
                onPrimaryContainer = Color(0xFF121222),
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = lerp(Color.White, secondary, 0.22f),
                onSecondaryContainer = Color(0xFF121222),
                tertiary = tertiary,
                onTertiary = Color.White,
                background = bg,
                onBackground = LightInkPrimary,
                surface = surf,
                onSurface = LightInkPrimary,
                surfaceVariant = surfHigh,
                onSurfaceVariant = LightInkSecondary,
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = bg,
                surfaceContainer = lerp(bg, surfHigh, 0.5f),
                surfaceContainerHigh = surfHigh,
                surfaceContainerHighest = lerp(surfHigh, primary, 0.12f),
                outline = lerp(Color(0xFFCBD5E1), primary, 0.25f),
                outlineVariant = Color(0xFFE2E8F0),
                error = AlertCrimson,
                onError = Color.White
            )
        }
    }
}

val LocalMsAccentBrush = staticCompositionLocalOf<Brush> {
    Brush.linearGradient(listOf(NeonViolet, ElectricPurple, CyberCyan))
}

enum class AppThemePreset(
    val code: String,
    val displayName: String,
    val subtitle: String,
    val isDark: Boolean,
    val previewPrimary: Color,
    val previewSecondary: Color,
    val previewSurface: Color
) {
    OBSIDIAN_VIOLET(
        code = "obsidian_violet",
        displayName = "Obsidian Violet",
        subtitle = "Signature MS Player dark cinema with neon violet & cyan accents",
        isDark = true,
        previewPrimary = NeonViolet,
        previewSecondary = CyberCyan,
        previewSurface = ObsidianBlack
    ),
    MIDNIGHT_CYAN(
        code = "midnight_cyan",
        displayName = "Midnight Cyan",
        subtitle = "Deep ocean obsidian with luminous electric blue & cyan accents",
        isDark = true,
        previewPrimary = CyberCyan,
        previewSecondary = ElectricBlue,
        previewSurface = Color(0xFF040914)
    ),
    ROYAL_INDIGO(
        code = "royal_indigo",
        displayName = "Royal Indigo",
        subtitle = "Ultra-rich midnight indigo with electric purple highlights",
        isDark = true,
        previewPrimary = ElectricPurple,
        previewSecondary = Color(0xFF60A5FA),
        previewSurface = Color(0xFF070514)
    ),
    EMERALD_DARK(
        code = "emerald_dark",
        displayName = "Aurora Dark",
        subtitle = "Obsidian charcoal paired with emerald & cyber cyan accents",
        isDark = true,
        previewPrimary = SyncEmerald,
        previewSecondary = CyberCyan,
        previewSurface = Color(0xFF050B0A)
    ),
    CRIMSON_CINEMA(
        code = "crimson_cinema",
        displayName = "Crimson Cinema",
        subtitle = "Deep theater obsidian with ruby red & warm amber highlights",
        isDark = true,
        previewPrimary = Color(0xFFF43F5E),
        previewSecondary = Color(0xFFF59E0B),
        previewSurface = Color(0xFF10050A)
    ),
    SUNSET_GOLD(
        code = "sunset_gold",
        displayName = "Sunset Gold",
        subtitle = "Warm midnight bronze with sunset orange & amber gold glow",
        isDark = true,
        previewPrimary = Color(0xFFF59E0B),
        previewSecondary = Color(0xFFF97316),
        previewSurface = Color(0xFF100A04)
    ),
    AMOLED_CYBER(
        code = "amoled_cyber",
        displayName = "AMOLED Cyber",
        subtitle = "True pitch-black OLED battery saver with electric cyan neon",
        isDark = true,
        previewPrimary = Color(0xFF00F5D4),
        previewSecondary = Color(0xFF3A86FF),
        previewSurface = Color(0xFF000000)
    ),
    SAKURA_NEON(
        code = "sakura_neon",
        displayName = "Sakura Neon",
        subtitle = "Velvet night canvas with hot pink sakura & lavender accents",
        isDark = true,
        previewPrimary = Color(0xFFEC4899),
        previewSecondary = Color(0xFFD946EF),
        previewSurface = Color(0xFF120612)
    ),
    MATRIX_GREEN(
        code = "matrix_green",
        displayName = "Matrix Neon",
        subtitle = "Carbon dark theater with lime-mint neon digital contrast",
        isDark = true,
        previewPrimary = Color(0xFF84CC16),
        previewSecondary = Color(0xFF10B981),
        previewSurface = Color(0xFF050C06)
    ),
    VELVET_RUBY(
        code = "velvet_ruby",
        displayName = "Velvet Coral",
        subtitle = "Rich burgundy obsidian with coral flame & violet glow",
        isDark = true,
        previewPrimary = Color(0xFFFF6B6B),
        previewSecondary = Color(0xFFA855F7),
        previewSurface = Color(0xFF12060A)
    ),
    ARCTIC_FROST(
        code = "arctic_frost",
        displayName = "Arctic Frost",
        subtitle = "Clean cool daylight ice with ocean sky & sapphire blue",
        isDark = false,
        previewPrimary = Color(0xFF0284C7),
        previewSecondary = Color(0xFF2563EB),
        previewSurface = Color(0xFFF0F7FF)
    ),
    DAYLIGHT_CLEAN(
        code = "daylight_clean",
        displayName = "Daylight Clean",
        subtitle = "Crisp light surface with deep violet & electric blue accents",
        isDark = false,
        previewPrimary = DeepPurple,
        previewSecondary = ElectricBlue,
        previewSurface = LightCanvas
    );

    companion object {
        fun fromCode(code: String?): AppThemePreset =
            entries.firstOrNull { it.code == code } ?: OBSIDIAN_VIOLET
    }
}

private val ObsidianVioletColorScheme = darkColorScheme(
    primary = NeonViolet,
    onPrimary = Color.White,
    primaryContainer = DeepPurple,
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = CyberCyan,
    onSecondary = ObsidianBlack,
    secondaryContainer = Color(0xFF102A43),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = ElectricPurple,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF3B0764),
    onTertiaryContainer = Color(0xFFF3E8FF),
    background = ObsidianBlack,
    onBackground = InkPrimary,
    surface = MidnightCanvas,
    onSurface = InkPrimary,
    surfaceVariant = CardSurface,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = MidnightCanvas,
    surfaceContainer = ElevatedSurface,
    surfaceContainerHigh = CardSurface,
    surfaceContainerHighest = CardSurfaceHigh,
    outline = GlassBorder,
    outlineVariant = Color(0xFF1E1E36),
    error = AlertCrimson,
    onError = Color.White
)

private val MidnightCyanColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = Color(0xFF03101F),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = ElectricBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1E3A8A),
    onSecondaryContainer = Color(0xFFDBEAFE),
    tertiary = NeonViolet,
    onTertiary = Color.White,
    background = Color(0xFF040812),
    onBackground = InkPrimary,
    surface = Color(0xFF0A1222),
    onSurface = InkPrimary,
    surfaceVariant = Color(0xFF111D35),
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = Color(0xFF040812),
    surfaceContainerLow = Color(0xFF09101E),
    surfaceContainer = Color(0xFF0F192E),
    surfaceContainerHigh = Color(0xFF15223D),
    surfaceContainerHighest = Color(0xFF1D2D4F),
    outline = Color(0xFF263B63),
    outlineVariant = Color(0xFF182642),
    error = AlertCrimson,
    onError = Color.White
)

private val RoyalIndigoColorScheme = darkColorScheme(
    primary = ElectricPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF581C87),
    onPrimaryContainer = Color(0xFFF3E8FF),
    secondary = Color(0xFF60A5FA),
    onSecondary = Color(0xFF081024),
    secondaryContainer = Color(0xFF1E2E5E),
    onSecondaryContainer = Color(0xFFDBEAFE),
    tertiary = CyberCyan,
    onTertiary = ObsidianBlack,
    background = Color(0xFF070512),
    onBackground = InkPrimary,
    surface = Color(0xFF100C24),
    onSurface = InkPrimary,
    surfaceVariant = Color(0xFF1A1438),
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = Color(0xFF070512),
    surfaceContainerLow = Color(0xFF0D0920),
    surfaceContainer = Color(0xFF151030),
    surfaceContainerHigh = Color(0xFF1E1742),
    surfaceContainerHighest = Color(0xFF272054),
    outline = Color(0xFF392E70),
    outlineVariant = Color(0xFF241C4C),
    error = AlertCrimson,
    onError = Color.White
)

private val AuroraDarkColorScheme = darkColorScheme(
    primary = SyncEmerald,
    onPrimary = Color(0xFF03170D),
    primaryContainer = Color(0xFF14532D),
    onPrimaryContainer = Color(0xFFDCFCE7),
    secondary = CyberCyan,
    onSecondary = ObsidianBlack,
    secondaryContainer = Color(0xFF0F354A),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = NeonViolet,
    onTertiary = Color.White,
    background = Color(0xFF040A09),
    onBackground = InkPrimary,
    surface = Color(0xFF0A1413),
    onSurface = InkPrimary,
    surfaceVariant = Color(0xFF12211F),
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = Color(0xFF040A09),
    surfaceContainerLow = Color(0xFF091211),
    surfaceContainer = Color(0xFF0F1C1B),
    surfaceContainerHigh = Color(0xFF162726),
    surfaceContainerHighest = Color(0xFF1F3432),
    outline = Color(0xFF284643),
    outlineVariant = Color(0xFF1B302E),
    error = AlertCrimson,
    onError = Color.White
)

private val CrimsonCinemaColorScheme = ThemeColorMixer.buildMixedColorScheme(
    listOf(0xFFF43F5EL, 0xFFF59E0BL, 0xFFEC4899L),
    isDark = true
)

private val SunsetGoldColorScheme = ThemeColorMixer.buildMixedColorScheme(
    listOf(0xFFF59E0BL, 0xFFF97316L, 0xFFEF4444L),
    isDark = true
)

private val AmoledCyberColorScheme = darkColorScheme(
    primary = Color(0xFF00F5D4),
    onPrimary = Color(0xFF001410),
    primaryContainer = Color(0xFF003D35),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFF3A86FF),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF0F2957),
    onSecondaryContainer = Color(0xFFDBEAFE),
    tertiary = Color(0xFF8338EC),
    onTertiary = Color.White,
    background = Color(0xFF000000),
    onBackground = InkPrimary,
    surface = Color(0xFF05070B),
    onSurface = InkPrimary,
    surfaceVariant = Color(0xFF0D1118),
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF05070B),
    surfaceContainer = Color(0xFF0B0F17),
    surfaceContainerHigh = Color(0xFF121826),
    surfaceContainerHighest = Color(0xFF1A2234),
    outline = Color(0xFF1E293B),
    outlineVariant = Color(0xFF111827),
    error = AlertCrimson,
    onError = Color.White
)

private val SakuraNeonColorScheme = ThemeColorMixer.buildMixedColorScheme(
    listOf(0xFFEC4899L, 0xFFD946EFL, 0xFFA855F7L),
    isDark = true
)

private val MatrixGreenColorScheme = ThemeColorMixer.buildMixedColorScheme(
    listOf(0xFF84CC16L, 0xFF10B981L, 0xFF14B8A6L),
    isDark = true
)

private val VelvetRubyColorScheme = ThemeColorMixer.buildMixedColorScheme(
    listOf(0xFFFF6B6BL, 0xFFA855F7L, 0xFFF43F5EL),
    isDark = true
)

private val ArcticFrostColorScheme = ThemeColorMixer.buildMixedColorScheme(
    listOf(0xFF0284C7L, 0xFF2563EBL, 0xFF0EA5E9L),
    isDark = false
)

private val MsPlayerLightColorScheme = lightColorScheme(
    primary = DeepPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = ElectricBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBEAFE),
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = ElectricPurple,
    onTertiary = Color.White,
    background = LightCanvas,
    onBackground = LightInkPrimary,
    surface = LightSurface,
    onSurface = LightInkPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightInkSecondary,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = Color(0xFFF8F7FF),
    surfaceContainer = Color(0xFFF1EEFF),
    surfaceContainerHigh = Color(0xFFE8E2FF),
    surfaceContainerHighest = Color(0xFFDDD4FF),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = AlertCrimson,
    onError = Color.White
)

val MsPlayerShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MsPlayerTheme(
    darkTheme: Boolean = true,
    themePreset: AppThemePreset = if (darkTheme) AppThemePreset.OBSIDIAN_VIOLET else AppThemePreset.DAYLIGHT_CLEAN,
    customMixedColors: List<Long> = emptyList(),
    isBengali: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (customMixedColors.isNotEmpty()) {
        ThemeColorMixer.buildMixedColorScheme(customMixedColors, isDark = darkTheme)
    } else {
        when (themePreset) {
            AppThemePreset.OBSIDIAN_VIOLET -> ObsidianVioletColorScheme
            AppThemePreset.MIDNIGHT_CYAN -> MidnightCyanColorScheme
            AppThemePreset.ROYAL_INDIGO -> RoyalIndigoColorScheme
            AppThemePreset.EMERALD_DARK -> AuroraDarkColorScheme
            AppThemePreset.CRIMSON_CINEMA -> CrimsonCinemaColorScheme
            AppThemePreset.SUNSET_GOLD -> SunsetGoldColorScheme
            AppThemePreset.AMOLED_CYBER -> AmoledCyberColorScheme
            AppThemePreset.SAKURA_NEON -> SakuraNeonColorScheme
            AppThemePreset.MATRIX_GREEN -> MatrixGreenColorScheme
            AppThemePreset.VELVET_RUBY -> VelvetRubyColorScheme
            AppThemePreset.ARCTIC_FROST -> ArcticFrostColorScheme
            AppThemePreset.DAYLIGHT_CLEAN -> MsPlayerLightColorScheme
        }
    }
    val accentBrush = ThemeColorMixer.buildAccentBrush(
        argbs = customMixedColors,
        fallbackPrimary = colorScheme.primary,
        fallbackSecondary = colorScheme.secondary
    )
    CompositionLocalProvider(LocalMsAccentBrush provides accentBrush) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildAppTypography(isBengali),
            shapes = MsPlayerShapes,
            content = content
        )
    }
}
