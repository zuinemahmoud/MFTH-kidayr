package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.AppThemePalette
import com.example.data.ThemeMode

private val PaperLightColors = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = CreamSurface,
    primaryContainer = TerracottaContainer,
    onPrimaryContainer = OnTerracottaContainer,
    secondary = SageSecondary,
    onSecondary = CreamSurface,
    secondaryContainer = SageContainer,
    onSecondaryContainer = OnSageContainer,
    tertiary = AmberTertiary,
    onTertiary = CreamSurface,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = OnAmberContainer,
    background = CreamBackground,
    onBackground = InkPrimary,
    surface = CreamSurface,
    onSurface = InkPrimary,
    surfaceVariant = CreamSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = WarmOutline,
    outlineVariant = WarmOutlineVariant,
    error = ErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
)

private val PaperDarkColors = darkColorScheme(
    primary = TerracottaDark,
    onPrimary = CharcoalBackground,
    primaryContainer = TerracottaDarkContainer,
    onPrimaryContainer = OnTerracottaDarkContainer,
    secondary = SageDark,
    onSecondary = CharcoalBackground,
    secondaryContainer = SageDarkContainer,
    onSecondaryContainer = OnSageDarkContainer,
    tertiary = AmberDark,
    onTertiary = CharcoalBackground,
    tertiaryContainer = AmberDarkContainer,
    onTertiaryContainer = OnAmberDarkContainer,
    background = CharcoalBackground,
    onBackground = ParchmentPrimary,
    surface = CharcoalSurface,
    onSurface = ParchmentPrimary,
    surfaceVariant = CharcoalSurfaceVariant,
    onSurfaceVariant = ParchmentSecondary,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = ErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
)

private val ChatGptLightColors = lightColorScheme(
    primary = Color(0xFF10A37F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9F5EC),
    onPrimaryContainer = Color(0xFF043B2C),
    secondary = Color(0xFF202123),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEAECEF),
    onSecondaryContainer = Color(0xFF1B1C1E),
    tertiary = Color(0xFF0EA5E9),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE0F2FE),
    onTertiaryContainer = Color(0xFF0C4A6E),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0D0D0D),
    surface = Color(0xFFF7F7F8),
    onSurface = Color(0xFF0D0D0D),
    surfaceVariant = Color(0xFFECECF1),
    onSurfaceVariant = Color(0xFF565869),
    outline = Color(0xFFD9D9E3),
    outlineVariant = Color(0xFFE5E5EA),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
)

private val ChatGptDarkColors = darkColorScheme(
    primary = Color(0xFF19C37D),
    onPrimary = Color(0xFF06291D),
    primaryContainer = Color(0xFF103F31),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFF9CA3AF),
    onSecondary = Color(0xFF111827),
    secondaryContainer = Color(0xFF2F2F2F),
    onSecondaryContainer = Color(0xFFECECF1),
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF082F49),
    tertiaryContainer = Color(0xFF0C4A6E),
    onTertiaryContainer = Color(0xFFBAE6FD),
    background = Color(0xFF212121),
    onBackground = Color(0xFFECECEC),
    surface = Color(0xFF2A2A2A),
    onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF343541),
    onSurfaceVariant = Color(0xFFB4B4BD),
    outline = Color(0xFF4E4F60),
    outlineVariant = Color(0xFF3A3A3A),
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
)

private val OceanLightColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0891B2),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF164E63),
    tertiary = Color(0xFF4F46E5),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0E7FF),
    onTertiaryContainer = Color(0xFF312E81),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
)

private val OceanDarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF0A1D42),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF22D3EE),
    onSecondary = Color(0xFF083344),
    secondaryContainer = Color(0xFF164E63),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = Color(0xFF818CF8),
    onTertiary = Color(0xFF1E1B4B),
    tertiaryContainer = Color(0xFF312E81),
    onTertiaryContainer = Color(0xFFE0E7FF),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF1E293B),
)

private val ForestLightColors = lightColorScheme(
    primary = Color(0xFF2E7D5B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4EFE2),
    onPrimaryContainer = Color(0xFF0E3826),
    secondary = Color(0xFF65A30D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECFCCB),
    onSecondaryContainer = Color(0xFF365314),
    tertiary = Color(0xFF854D0E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF451A03),
    background = Color(0xFFF4F8F5),
    onBackground = Color(0xFF132219),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF132219),
    surfaceVariant = Color(0xFFE2ECE6),
    onSurfaceVariant = Color(0xFF43594D),
    outline = Color(0xFFC2D4C9),
    outlineVariant = Color(0xFFDDE8E1),
)

private val ForestDarkColors = darkColorScheme(
    primary = Color(0xFF6EE7B7),
    onPrimary = Color(0xFF052E1E),
    primaryContainer = Color(0xFF144D36),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFFA3E635),
    onSecondary = Color(0xFF1A2E05),
    secondaryContainer = Color(0xFF2E4911),
    onSecondaryContainer = Color(0xFFECFCCB),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF5C2B09),
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = Color(0xFF0E1712),
    onBackground = Color(0xFFE8F3EC),
    surface = Color(0xFF15221B),
    onSurface = Color(0xFFE8F3EC),
    surfaceVariant = Color(0xFF1F3127),
    onSurfaceVariant = Color(0xFFA3BDB0),
    outline = Color(0xFF344E40),
    outlineVariant = Color(0xFF24382D),
)

private val SunsetLightColors = lightColorScheme(
    primary = Color(0xFFD97706),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFEF3C7),
    onPrimaryContainer = Color(0xFF78350F),
    secondary = Color(0xFFE11D48),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE4E6),
    onSecondaryContainer = Color(0xFF881337),
    tertiary = Color(0xFF9333EA),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3E8FF),
    onTertiaryContainer = Color(0xFF581C87),
    background = Color(0xFFFFFBF5),
    onBackground = Color(0xFF27180B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF27180B),
    surfaceVariant = Color(0xFFF7EBDD),
    onSurfaceVariant = Color(0xFF6B4F35),
    outline = Color(0xFFE6D2BC),
    outlineVariant = Color(0xFFF2E4D5),
)

private val SunsetDarkColors = darkColorScheme(
    primary = Color(0xFFFBBF24),
    onPrimary = Color(0xFF3E1C00),
    primaryContainer = Color(0xFF6B3A00),
    onPrimaryContainer = Color(0xFFFEF3C7),
    secondary = Color(0xFFFB7185),
    onSecondary = Color(0xFF4C0519),
    secondaryContainer = Color(0xFF7B1531),
    onSecondaryContainer = Color(0xFFFFE4E6),
    tertiary = Color(0xFFC084FC),
    onTertiary = Color(0xFF3B0764),
    tertiaryContainer = Color(0xFF581C87),
    onTertiaryContainer = Color(0xFFF3E8FF),
    background = Color(0xFF1A110B),
    onBackground = Color(0xFFFAF0E6),
    surface = Color(0xFF241911),
    onSurface = Color(0xFFFAF0E6),
    surfaceVariant = Color(0xFF332419),
    onSurfaceVariant = Color(0xFFD2B9A3),
    outline = Color(0xFF523C2B),
    outlineVariant = Color(0xFF38281D),
)

private val LavenderLightColors = lightColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF4C1D95),
    secondary = Color(0xFFEC4899),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFCE7F3),
    onSecondaryContainer = Color(0xFF831843),
    tertiary = Color(0xFF06B6D4),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCFFAFE),
    onTertiaryContainer = Color(0xFF164E63),
    background = Color(0xFFFAF8FF),
    onBackground = Color(0xFF1B1528),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1528),
    surfaceVariant = Color(0xFFEDE9F7),
    onSurfaceVariant = Color(0xFF544C69),
    outline = Color(0xFFD4CCE8),
    outlineVariant = Color(0xFFE7E2F3),
)

private val LavenderDarkColors = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF260D59),
    primaryContainer = Color(0xFF4C1D95),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = Color(0xFFF472B6),
    onSecondary = Color(0xFF500724),
    secondaryContainer = Color(0xFF7D133E),
    onSecondaryContainer = Color(0xFFFCE7F3),
    tertiary = Color(0xFF22D3EE),
    onTertiary = Color(0xFF083344),
    tertiaryContainer = Color(0xFF164E63),
    onTertiaryContainer = Color(0xFFCFFAFE),
    background = Color(0xFF120F1D),
    onBackground = Color(0xFFF1EDFA),
    surface = Color(0xFF1A1628),
    onSurface = Color(0xFFF1EDFA),
    surfaceVariant = Color(0xFF27213B),
    onSurfaceVariant = Color(0xFFB8B0CE),
    outline = Color(0xFF40385E),
    outlineVariant = Color(0xFF2D2744),
)

val MemoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

val LocalIsDarkTheme = staticCompositionLocalOf { false }

private fun paletteColorScheme(palette: AppThemePalette, dark: Boolean): ColorScheme =
    when (palette) {
        AppThemePalette.PAPER -> if (dark) PaperDarkColors else PaperLightColors
        AppThemePalette.CHATGPT_SLATE -> if (dark) ChatGptDarkColors else ChatGptLightColors
        AppThemePalette.MIDNIGHT_OCEAN -> if (dark) OceanDarkColors else OceanLightColors
        AppThemePalette.FOREST_SAGE -> if (dark) ForestDarkColors else ForestLightColors
        AppThemePalette.SUNSET_AMBER -> if (dark) SunsetDarkColors else SunsetLightColors
        AppThemePalette.LAVENDER_DUSK -> if (dark) LavenderDarkColors else LavenderLightColors
    }

@Composable
fun MemoTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    themePalette: AppThemePalette = AppThemePalette.CHATGPT_SLATE,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = paletteColorScheme(themePalette, darkTheme)

    CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MemoTypography,
            shapes = MemoShapes,
            content = content,
        )
    }
}
