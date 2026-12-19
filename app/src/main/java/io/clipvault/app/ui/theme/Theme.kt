package io.clipvault.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.clipvault.app.data.prefs.AccentPreset
import io.clipvault.app.data.prefs.ThemeMode

private fun curatedLightScheme(preset: AccentPreset): ColorScheme {
    val primary = Color(preset.seedArgb)
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = primary.copy(alpha = 0.14f),
        onPrimaryContainer = primary,
        secondary = Color(0xFF00796B),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFD6F5F0),
        onSecondaryContainer = Color(0xFF004D40),
        background = Color(0xFFF6F7FB),
        onBackground = Color(0xFF151822),
        surface = Color(0xFFF6F7FB),
        onSurface = Color(0xFF151822),
        surfaceVariant = Color(0xFFE8ECF5),
        onSurfaceVariant = Color(0xFF4B5568),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFDFDFF),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFEEF1F8),
        surfaceContainerHighest = Color(0xFFE3E8F3),
        outline = Color(0xFFC7CFDF),
        outlineVariant = Color(0xFFE1E6F0)
    )
}

private fun curatedDarkScheme(preset: AccentPreset, amoled: Boolean): ColorScheme {
    val primary = when (preset) {
        AccentPreset.INDIGO -> Color(0xFF9FA8DA)
        AccentPreset.TEAL -> Color(0xFF80CBC4)
        AccentPreset.AMBER -> Color(0xFFFFB74D)
        AccentPreset.ROSE -> Color(0xFFF48FB1)
        AccentPreset.SLATE -> Color(0xFFB0BEC5)
    }
    val baseBg = if (amoled) Color(0xFF000000) else Color(0xFF0F1218)
    val cardSurface = if (amoled) Color(0xFF0F1116) else Color(0xFF171B24)
    val highSurface = if (amoled) Color(0xFF181C24) else Color(0xFF1F2430)

    return darkColorScheme(
        primary = primary,
        onPrimary = Color(0xFF0D1326),
        primaryContainer = primary.copy(alpha = 0.22f),
        onPrimaryContainer = Color(0xFFE8ECFF),
        secondary = Color(0xFF4DB6AC),
        onSecondary = Color(0xFF00251F),
        secondaryContainer = Color(0xFF0B3B35),
        onSecondaryContainer = Color(0xFFB2DFDB),
        background = baseBg,
        onBackground = Color(0xFFECEFF6),
        surface = baseBg,
        onSurface = Color(0xFFECEFF6),
        surfaceVariant = highSurface,
        onSurfaceVariant = Color(0xFFA7B1C4),
        surfaceContainerLowest = baseBg,
        surfaceContainerLow = cardSurface,
        surfaceContainer = cardSurface,
        surfaceContainerHigh = highSurface,
        surfaceContainerHighest = Color(0xFF282E3D),
        outline = Color(0xFF3E4659),
        outlineVariant = Color(0xFF232938)
    )
}

private val ClipVaultTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.5.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun ClipVaultTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    accentPreset: AccentPreset = AccentPreset.INDIGO,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val useAmoled = themeMode == ThemeMode.AMOLED

    val context = LocalContext.current
    val baseScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (useDark) curatedDarkScheme(accentPreset, useAmoled) else curatedLightScheme(accentPreset)
    }

    val colorScheme = if (useAmoled && useDark) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0C0E13),
            surfaceContainer = Color(0xFF11141B),
            surfaceContainerHigh = Color(0xFF1A1E28)
        )
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ClipVaultTypography,
        content = content
    )
}
