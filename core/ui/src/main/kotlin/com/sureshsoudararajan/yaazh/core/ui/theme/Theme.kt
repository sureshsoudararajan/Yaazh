package com.sureshsoudararajan.yaazh.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.ThemeMode
import com.sureshsoudararajan.yaazh.core.model.ThemePreset

val LocalAppearancePreferences = staticCompositionLocalOf { AppearancePreferences() }

val YaazhTypography = Typography(
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

val YaazhShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

fun isDynamicColorSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.S

fun isDynamicColorActive(
    preferences: AppearancePreferences,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Boolean =
    preferences.dynamicColorEnabled &&
        preferences.themePreset == ThemePreset.MATERIAL_YOU &&
        preferences.customAccentArgb == null &&
        isDynamicColorSupported(sdkInt)

@Composable
fun YaazhTheme(
    preferences: AppearancePreferences = AppearancePreferences(),
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (preferences.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED_BLACK -> true
        ThemeMode.SYSTEM -> systemDark
    }
    val amoled = preferences.themeMode == ThemeMode.AMOLED_BLACK

    val context = LocalContext.current
    var colorScheme = if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        isDynamicColorActive(preferences)
    ) {
        if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        presetColorScheme(
            preset = preferences.themePreset,
            dark = useDark,
            customAccentArgb = preferences.customAccentArgb,
        )
    }

    if (amoled) {
        colorScheme = colorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            onBackground = Color(0xFFF5F5F7),
            onSurface = Color(0xFFF5F5F7),
            onSurfaceVariant = Color(0xFFD0D3DC),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF111111),
            surfaceContainerHigh = Color(0xFF181818),
            surfaceContainerHighest = Color(0xFF202020),
        )
    } else {
        preferences.customBackgroundArgb?.let { customBgArgb ->
            colorScheme = applyCustomBackground(colorScheme, customBgArgb)
        }
    }

    CompositionLocalProvider(
        LocalAppearancePreferences provides preferences,
        LocalContentColor provides colorScheme.onBackground,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = YaazhTypography,
            shapes = YaazhShapes,
            content = content,
        )
    }
}

fun presetColorScheme(
    preset: ThemePreset,
    dark: Boolean,
    customAccentArgb: Long? = null,
): ColorScheme {
    val seedPrimary = Color(customAccentArgb ?: preset.primaryArgb)
    val seedSecondary = Color(preset.secondaryArgb)
    val seedTertiary = Color(preset.tertiaryArgb)

    return if (dark) {
        val primary = lighten(seedPrimary, 0.35f)
        val onPrimary = if (primary.luminance() > 0.45f) Color(0xFF111111) else Color.White
        val primaryContainer = darken(seedPrimary, 0.45f)
        val onPrimaryContainer = lighten(seedPrimary, 0.72f)
        val secondary = lighten(seedSecondary, 0.35f)
        val tertiary = lighten(seedTertiary, 0.35f)
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = Color(0xFF141414),
            secondaryContainer = darken(seedSecondary, 0.45f),
            onSecondaryContainer = lighten(seedSecondary, 0.72f),
            tertiary = tertiary,
            onTertiary = Color(0xFF141414),
            tertiaryContainer = darken(seedTertiary, 0.45f),
            onTertiaryContainer = lighten(seedTertiary, 0.72f),
            background = Color(0xFF111318),
            onBackground = Color(0xFFE4E6EB),
            surface = Color(0xFF111318),
            onSurface = Color(0xFFE4E6EB),
            surfaceVariant = Color(0xFF242832),
            onSurfaceVariant = Color(0xFFC3C6D0),
            surfaceContainerLowest = Color(0xFF0C0E12),
            surfaceContainerLow = Color(0xFF171A21),
            surfaceContainer = Color(0xFF1C1F27),
            surfaceContainerHigh = Color(0xFF252933),
            surfaceContainerHighest = Color(0xFF2F3440),
            outline = Color(0xFF8E919B),
            outlineVariant = Color(0xFF424752),
        )
    } else {
        val onPrimary = if (seedPrimary.luminance() > 0.5f) Color(0xFF111111) else Color.White
        lightColorScheme(
            primary = seedPrimary,
            onPrimary = onPrimary,
            primaryContainer = lighten(seedPrimary, 0.78f),
            onPrimaryContainer = darken(seedPrimary, 0.65f),
            secondary = seedSecondary,
            onSecondary = Color.White,
            secondaryContainer = lighten(seedSecondary, 0.78f),
            onSecondaryContainer = darken(seedSecondary, 0.65f),
            tertiary = seedTertiary,
            onTertiary = Color.White,
            tertiaryContainer = lighten(seedTertiary, 0.78f),
            onTertiaryContainer = darken(seedTertiary, 0.65f),
            background = Color(0xFFFBFBFD),
            onBackground = Color(0xFF181A20),
            surface = Color(0xFFFBFBFD),
            onSurface = Color(0xFF181A20),
            surfaceVariant = Color(0xFFE5E7EF),
            onSurfaceVariant = Color(0xFF444752),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF4F5F9),
            surfaceContainer = Color(0xFFEEF0F5),
            surfaceContainerHigh = Color(0xFFE7E9F0),
            surfaceContainerHighest = Color(0xFFE0E2EA),
            outline = Color(0xFF747782),
            outlineVariant = Color(0xFFC5C7D2),
        )
    }
}

private fun lighten(color: Color, factor: Float): Color {
    val f = factor.coerceIn(0f, 1f)
    return Color(
        red = color.red + (1f - color.red) * f,
        green = color.green + (1f - color.green) * f,
        blue = color.blue + (1f - color.blue) * f,
        alpha = 1f,
    )
}

private fun darken(color: Color, factor: Float): Color {
    val f = 1f - factor.coerceIn(0f, 1f)
    return Color(
        red = color.red * f,
        green = color.green * f,
        blue = color.blue * f,
        alpha = 1f,
    )
}

internal fun applyCustomBackground(
    colorScheme: ColorScheme,
    customBackgroundArgb: Long,
): ColorScheme {
    val customBg = Color(customBackgroundArgb)
    val isLight = customBg.luminance() > 0.45f
    val onBg = if (isLight) Color(0xFF14151A) else Color(0xFFF5F5F7)
    val onVariant = if (isLight) Color(0xFF444752) else Color(0xFFC3C6D0)
    return if (isLight) {
        colorScheme.copy(
            background = customBg,
            surface = customBg,
            onBackground = onBg,
            onSurface = onBg,
            onSurfaceVariant = onVariant,
            surfaceVariant = darken(customBg, 0.08f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = darken(customBg, 0.03f),
            surfaceContainer = darken(customBg, 0.06f),
            surfaceContainerHigh = darken(customBg, 0.09f),
            surfaceContainerHighest = darken(customBg, 0.12f),
        )
    } else {
        colorScheme.copy(
            background = customBg,
            surface = customBg,
            onBackground = onBg,
            onSurface = onBg,
            onSurfaceVariant = onVariant,
            surfaceVariant = lighten(customBg, 0.10f),
            surfaceContainerLowest = darken(customBg, 0.2f),
            surfaceContainerLow = lighten(customBg, 0.04f),
            surfaceContainer = lighten(customBg, 0.07f),
            surfaceContainerHigh = lighten(customBg, 0.11f),
            surfaceContainerHighest = lighten(customBg, 0.15f),
        )
    }
}
