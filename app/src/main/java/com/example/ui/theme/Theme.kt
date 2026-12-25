package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.repository.AppThemeMode

private val LightColorScheme = lightColorScheme(
    primary = BrandTeal,
    onPrimary = Color.White,
    primaryContainer = MintSoft,
    onPrimaryContainer = BrandTealDark,
    secondary = BrandTealBright,
    onSecondary = Color.White,
    secondaryContainer = MintSoft,
    onSecondaryContainer = InkPrimary,
    tertiary = EmeraldSuccess,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldSoft,
    onTertiaryContainer = BrandTealDark,
    background = PureBackground,
    onBackground = InkPrimary,
    surface = SurfaceWhite,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceSubtle,
    onSurfaceVariant = SlateSecondary,
    outline = DividerSubtle,
    outlineVariant = MintBorder,
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonSoft,
    onErrorContainer = CrimsonError,
)

private val DarkColorScheme = darkColorScheme(
    primary = BrandTealBright,
    onPrimary = Color(0xFF00382D),
    primaryContainer = BrandTealDark,
    onPrimaryContainer = MintSoft,
    secondary = BrandTeal,
    onSecondary = Color.White,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = MintSoft,
    tertiary = EmeraldSuccess,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF0D3D31),
    onTertiaryContainer = Color(0xFF9EF2DA),
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    outline = Color(0xFF222E35),
    outlineVariant = Color(0xFF2A3942),
    error = CrimsonError,
    onError = Color.White,
    errorContainer = Color(0xFF471A1D),
    onErrorContainer = Color(0xFFFFB4AB),
)

val NearTalkShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun NearTalkTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = NearTalkTypography,
        shapes = NearTalkShapes,
        content = content,
    )
}
