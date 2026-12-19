package com.privagpt.mobile.ui.theme

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

val PrivaObsidian = Color(0xFF0A0F1A)
val PrivaSlateSurface = Color(0xFF111827)
val PrivaSlateVariant = Color(0xFF1B2436)
val PrivaEmerald: Color @Composable get() = LocalThemeSpec.current.accentEmerald
val PrivaCyan: Color @Composable get() = LocalThemeSpec.current.accentCyan
val PrivaIndigo: Color @Composable get() = LocalThemeSpec.current.accentIndigo
val PrivaAmber: Color @Composable get() = LocalThemeSpec.current.accentAmber
val PrivaCrimson: Color @Composable get() = LocalThemeSpec.current.accentCrimson

internal const val THEME_MODE_AUTO = "auto"
internal const val THEME_MODE_DARK = "dark"
internal const val THEME_MODE_LIGHT = "light"

/**
 * Picks the WCAG-optimal ink color (pure white or deep slate) for any solid accent background.
 */
fun onAccentColor(background: Color): Color {
    val lum = background.luminance()
    val contrastWhite = 1.05f / (lum + 0.05f)
    val darkInk = Color(0xFF08101C)
    val contrastDark = (lum + 0.05f) / (darkInk.luminance() + 0.05f)
    return if (contrastWhite >= contrastDark) Color.White else darkInk
}

data class PrivaThemeSpec(
    val id: String,
    val isLight: Boolean,
    val colorScheme: ColorScheme,
    val shapes: Shapes,
    val cardBorderColors: List<Color>,
    val userBubbleShape: Shape,
    val assistantBubbleShape: Shape,
    val hasAmbientMotion: Boolean,
    val accentEmerald: Color,
    val accentCyan: Color,
    val accentIndigo: Color,
    val accentAmber: Color,
    val accentCrimson: Color
)

private val PrivaDarkScheme = darkColorScheme(
    primary = Color(0xFF2DD4A0),
    onPrimary = Color(0xFF032318),
    primaryContainer = Color(0xFF0D3D2E),
    onPrimaryContainer = Color(0xFFA7F9DD),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF042230),
    secondaryContainer = Color(0xFF103247),
    onSecondaryContainer = Color(0xFFC2EEFF),
    tertiary = Color(0xFFA8B0FF),
    onTertiary = Color(0xFF10184B),
    tertiaryContainer = Color(0xFF2B3767),
    onTertiaryContainer = Color(0xFFE3E7FF),
    background = PrivaObsidian,
    onBackground = Color(0xFFECF2FA),
    surface = PrivaSlateSurface,
    onSurface = Color(0xFFECF2FA),
    surfaceVariant = PrivaSlateVariant,
    onSurfaceVariant = Color(0xFFC2CFE0),
    surfaceTint = Color(0xFF2DD4A0),
    surfaceDim = Color(0xFF0A0F1A),
    surfaceBright = Color(0xFF27334B),
    surfaceContainerLowest = Color(0xFF080D17),
    surfaceContainerLow = Color(0xFF0F1624),
    surfaceContainer = Color(0xFF151E2E),
    surfaceContainerHigh = Color(0xFF1B263B),
    surfaceContainerHighest = Color(0xFF26334A),
    inverseSurface = Color(0xFFE5EDF7),
    inverseOnSurface = Color(0xFF111827),
    inversePrimary = Color(0xFF047857),
    error = Color(0xFFFFB4AE),
    onError = Color(0xFF5A0C11),
    errorContainer = Color(0xFF79282D),
    onErrorContainer = Color(0xFFFFDAD7),
    outline = Color(0xFF7F91AC),
    outlineVariant = Color(0xFF43546E)
)

private val DaylightLightScheme = lightColorScheme(
    primary = Color(0xFF047857),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFF0369A1),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFF4F46E5),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE8E6FF),
    onTertiaryContainer = Color(0xFF251F6E),
    background = Color(0xFFF6F8FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE6EDF5),
    onSurfaceVariant = Color(0xFF334155),
    surfaceTint = Color(0xFF047857),
    surfaceDim = Color(0xFFDCE5E9),
    surfaceBright = Color(0xFFFDFEFF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5F8),
    surfaceContainer = Color(0xFFE9EFF4),
    surfaceContainerHigh = Color(0xFFE1E9F0),
    surfaceContainerHighest = Color(0xFFD7E2EC),
    inverseSurface = Color(0xFF1E293B),
    inverseOnSurface = Color(0xFFF1F5F9),
    inversePrimary = Color(0xFF6EE7B7),
    error = Color(0xFFB91C1C),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    outline = Color(0xFF5B6E7D),
    outlineVariant = Color(0xFFB6C4D0)
)

private val AuroraLightScheme = DaylightLightScheme.copy(
    primary = Color(0xFF0D7366),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF042F2E),
    secondary = Color(0xFF5B46C8),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF2E1065),
    tertiary = Color(0xFF8B2FC9),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3E8FF),
    onTertiaryContainer = Color(0xFF3B0764),
    surfaceTint = Color(0xFF0D7366),
    background = Color(0xFFF4F8FA),
    onBackground = Color(0xFF0E1726),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0E1726),
    surfaceVariant = Color(0xFFE7EFF5),
    onSurfaceVariant = Color(0xFF334155),
    surfaceContainerLow = Color(0xFFF0F5F8),
    surfaceContainer = Color(0xFFE8F0F5),
    surfaceContainerHigh = Color(0xFFDFEAF1),
    surfaceContainerHighest = Color(0xFFD5E3EC),
    outline = Color(0xFF5C6F82),
    outlineVariant = Color(0xFFB8C7D6)
)

private val OceanLightScheme = DaylightLightScheme.copy(
    primary = Color(0xFF0369A1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF082F49),
    secondary = Color(0xFF0F766E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF042F2E),
    tertiary = Color(0xFF1D4ED8),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDBEAFE),
    onTertiaryContainer = Color(0xFF1E3A8A),
    surfaceTint = Color(0xFF0369A1),
    background = Color(0xFFF3F8FC),
    onBackground = Color(0xFF0C1B2A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0C1B2A),
    surfaceVariant = Color(0xFFE3EFF8),
    onSurfaceVariant = Color(0xFF31485D),
    surfaceContainerLow = Color(0xFFEDF5FB),
    surfaceContainer = Color(0xFFE4EFF8),
    surfaceContainerHigh = Color(0xFFDCE9F4),
    surfaceContainerHighest = Color(0xFFD1E2F0),
    outline = Color(0xFF556E84),
    outlineVariant = Color(0xFFB3C7D8)
)

private val CyberLightScheme = DaylightLightScheme.copy(
    primary = Color(0xFF6D28D9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = Color(0xFF0B637A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF083344),
    tertiary = Color(0xFFBE185D),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCE7F3),
    onTertiaryContainer = Color(0xFF500724),
    surfaceTint = Color(0xFF6D28D9),
    background = Color(0xFFF7F5FC),
    onBackground = Color(0xFF141124),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141124),
    surfaceVariant = Color(0xFFECE8F7),
    onSurfaceVariant = Color(0xFF3E3958),
    surfaceContainerLow = Color(0xFFF2EFFA),
    surfaceContainer = Color(0xFFEBE7F6),
    surfaceContainerHigh = Color(0xFFE3DDF2),
    surfaceContainerHighest = Color(0xFFD9D1EC),
    outline = Color(0xFF635B7D),
    outlineVariant = Color(0xFFC0B8D4)
)

private val PrivaTypography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, textDirection = TextDirection.Content),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textDirection = TextDirection.Content),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textDirection = TextDirection.Content),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, textDirection = TextDirection.Content),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, textDirection = TextDirection.Content),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, textDirection = TextDirection.Content),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, textDirection = TextDirection.Content)
)

internal fun normalizeThemeId(raw: String?): String = when (raw?.trim()?.lowercase()) {
    SYSTEM_AUTO -> SYSTEM_AUTO
    AURORA -> AURORA
    DAYLIGHT -> DAYLIGHT
    CYBER, "violet" -> CYBER
    OCEAN -> OCEAN
    else -> EMERALD
}

internal fun normalizeThemeMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
    THEME_MODE_DARK -> THEME_MODE_DARK
    THEME_MODE_LIGHT -> THEME_MODE_LIGHT
    else -> THEME_MODE_AUTO
}

internal fun resolveThemeSpec(rawId: String?, isLightOverride: Boolean? = null): PrivaThemeSpec {
    val normalized = normalizeThemeId(rawId)
    val useLight = isLightOverride ?: (normalized == DAYLIGHT)
    return when (normalized) {
        AURORA -> if (useLight) PrivaThemeSpec(
            id = AURORA,
            isLight = true,
            colorScheme = AuroraLightScheme,
            shapes = Shapes(
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(26.dp)
            ),
            cardBorderColors = listOf(Color(0x885EEAD4), Color(0x88A5B4FC), Color(0x88D8B4FE)),
            userBubbleShape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
            assistantBubbleShape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp),
            hasAmbientMotion = true,
            accentEmerald = Color(0xFF047857),
            accentCyan = Color(0xFF0369A1),
            accentIndigo = Color(0xFF5B46C8),
            accentAmber = Color(0xFF9A3E06),
            accentCrimson = Color(0xFFB91C1C)
        ) else PrivaThemeSpec(
            id = AURORA,
            isLight = false,
            colorScheme = PrivaDarkScheme.copy(
                primary = Color(0xFF78F4D2),
                onPrimary = Color(0xFF032820),
                primaryContainer = Color(0xFF12473F),
                onPrimaryContainer = Color(0xFFB3FFE8),
                secondary = Color(0xFFC5B9FF),
                onSecondary = Color(0xFF1D1344),
                secondaryContainer = Color(0xFF2B254A),
                onSecondaryContainer = Color(0xFFE9DEFF),
                tertiary = Color(0xFFE7A8F3),
                onTertiary = Color(0xFF38163F),
                surfaceTint = Color(0xFF78F4D2),
                background = Color(0xFF07101E),
                onBackground = Color(0xFFECF3FC),
                surface = Color(0xFF101D33),
                onSurface = Color(0xFFECF3FC),
                surfaceVariant = Color(0xFF1C2D49),
                onSurfaceVariant = Color(0xFFC3D2E5),
                surfaceContainer = Color(0xFF14233C),
                outline = Color(0xFF7F96BB),
                surfaceDim = Color(0xFF07101E),
                surfaceBright = Color(0xFF233751),
                surfaceContainerLowest = Color(0xFF050C16),
                surfaceContainerLow = Color(0xFF0C1729),
                surfaceContainerHigh = Color(0xFF1C2C44),
                surfaceContainerHighest = Color(0xFF293B57),
                outlineVariant = Color(0xFF435573),
                tertiaryContainer = Color(0xFF52437B),
                onTertiaryContainer = Color(0xFFF0E9FF)
            ),
            shapes = Shapes(
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(26.dp)
            ),
            cardBorderColors = listOf(Color(0x6678F4D2), Color(0x5591A5FF), Color(0x55E7A8F3)),
            userBubbleShape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
            assistantBubbleShape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp),
            hasAmbientMotion = true,
            accentEmerald = Color(0xFF78F4D2),
            accentCyan = Color(0xFF93C5FD),
            accentIndigo = Color(0xFFC5B9FF),
            accentAmber = Color(0xFFFBBF24),
            accentCrimson = Color(0xFFF87171)
        )
        DAYLIGHT -> PrivaThemeSpec(
            id = DAYLIGHT,
            isLight = true,
            colorScheme = DaylightLightScheme,
            shapes = Shapes(
                small = RoundedCornerShape(10.dp),
                medium = RoundedCornerShape(18.dp),
                large = RoundedCornerShape(24.dp)
            ),
            cardBorderColors = listOf(Color(0xFFD0DCEB), Color(0xFFC2DED4)),
            userBubbleShape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            assistantBubbleShape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
            hasAmbientMotion = false,
            accentEmerald = Color(0xFF047857),
            accentCyan = Color(0xFF0369A1),
            accentIndigo = Color(0xFF4338CA),
            accentAmber = Color(0xFF9A3E06),
            accentCrimson = Color(0xFFB91C1C)
        )
        CYBER -> if (useLight) PrivaThemeSpec(
            id = CYBER,
            isLight = true,
            colorScheme = CyberLightScheme,
            shapes = Shapes(
                small = RoundedCornerShape(6.dp),
                medium = RoundedCornerShape(10.dp),
                large = RoundedCornerShape(14.dp)
            ),
            cardBorderColors = listOf(Color(0x99A78BFA), Color(0x9922D3EE)),
            userBubbleShape = RoundedCornerShape(10.dp, 10.dp, 2.dp, 10.dp),
            assistantBubbleShape = RoundedCornerShape(10.dp, 10.dp, 10.dp, 2.dp),
            hasAmbientMotion = true,
            accentEmerald = Color(0xFF047857),
            accentCyan = Color(0xFF0B637A),
            accentIndigo = Color(0xFF6D28D9),
            accentAmber = Color(0xFF9A3E06),
            accentCrimson = Color(0xFFBE123C)
        ) else PrivaThemeSpec(
            id = CYBER,
            isLight = false,
            colorScheme = PrivaDarkScheme.copy(
                primary = Color(0xFFC084FC),
                onPrimary = Color(0xFF1C0436),
                primaryContainer = Color(0xFF311457),
                onPrimaryContainer = Color(0xFFF3E8FF),
                secondary = Color(0xFF22D3EE),
                onSecondary = Color(0xFF032730),
                secondaryContainer = Color(0xFF0D3240),
                onSecondaryContainer = Color(0xFFCFFAFE),
                tertiary = Color(0xFFF472B6),
                onTertiary = Color(0xFF380727),
                surfaceTint = Color(0xFFC084FC),
                background = Color(0xFF05050C),
                onBackground = Color(0xFFF0EEFA),
                surface = Color(0xFF0D1020),
                onSurface = Color(0xFFF0EEFA),
                surfaceVariant = Color(0xFF171A2E),
                onSurfaceVariant = Color(0xFFC6C2DC),
                surfaceContainer = Color(0xFF111322),
                outline = Color(0xFF8C79B6),
                surfaceDim = Color(0xFF05050C),
                surfaceBright = Color(0xFF222337),
                surfaceContainerLowest = Color(0xFF020205),
                surfaceContainerLow = Color(0xFF080914),
                surfaceContainerHigh = Color(0xFF191B31),
                surfaceContainerHighest = Color(0xFF262842),
                outlineVariant = Color(0xFF50486A),
                tertiaryContainer = Color(0xFF432255),
                onTertiaryContainer = Color(0xFFF8DEFF)
            ),
            shapes = Shapes(
                small = RoundedCornerShape(6.dp),
                medium = RoundedCornerShape(10.dp),
                large = RoundedCornerShape(14.dp)
            ),
            cardBorderColors = listOf(Color(0x88C084FC), Color(0x8822D3EE)),
            userBubbleShape = RoundedCornerShape(10.dp, 10.dp, 2.dp, 10.dp),
            assistantBubbleShape = RoundedCornerShape(10.dp, 10.dp, 10.dp, 2.dp),
            hasAmbientMotion = true,
            accentEmerald = Color(0xFF34D399),
            accentCyan = Color(0xFF22D3EE),
            accentIndigo = Color(0xFFC084FC),
            accentAmber = Color(0xFFFBBF24),
            accentCrimson = Color(0xFFFB7185)
        )
        OCEAN -> if (useLight) PrivaThemeSpec(
            id = OCEAN,
            isLight = true,
            colorScheme = OceanLightScheme,
            shapes = Shapes(
                small = RoundedCornerShape(14.dp),
                medium = RoundedCornerShape(22.dp),
                large = RoundedCornerShape(28.dp)
            ),
            cardBorderColors = listOf(Color(0x8860A5FA), Color(0x882DD4BF)),
            userBubbleShape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp),
            assistantBubbleShape = RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp),
            hasAmbientMotion = true,
            accentEmerald = Color(0xFF0F766E),
            accentCyan = Color(0xFF0369A1),
            accentIndigo = Color(0xFF1D4ED8),
            accentAmber = Color(0xFF9A3E06),
            accentCrimson = Color(0xFFB91C1C)
        ) else PrivaThemeSpec(
            id = OCEAN,
            isLight = false,
            colorScheme = PrivaDarkScheme.copy(
                primary = Color(0xFF38BDF8),
                onPrimary = Color(0xFF022335),
                primaryContainer = Color(0xFF113F5E),
                onPrimaryContainer = Color(0xFFCEEBFF),
                secondary = Color(0xFF5EEAD4),
                onSecondary = Color(0xFF032924),
                secondaryContainer = Color(0xFF124045),
                onSecondaryContainer = Color(0xFFCCFBF1),
                tertiary = Color(0xFF93C5FD),
                onTertiary = Color(0xFF082B52),
                surfaceTint = Color(0xFF38BDF8),
                background = Color(0xFF061320),
                onBackground = Color(0xFFEAF3FC),
                surface = Color(0xFF0E2235),
                onSurface = Color(0xFFEAF3FC),
                surfaceVariant = Color(0xFF17324A),
                onSurfaceVariant = Color(0xFFBFD3E6),
                surfaceContainer = Color(0xFF12283D),
                outline = Color(0xFF759BBA),
                surfaceDim = Color(0xFF061320),
                surfaceBright = Color(0xFF23445D),
                surfaceContainerLowest = Color(0xFF040F19),
                surfaceContainerLow = Color(0xFF091C2B),
                surfaceContainerHigh = Color(0xFF182F45),
                surfaceContainerHighest = Color(0xFF234259),
                outlineVariant = Color(0xFF3D5970),
                tertiaryContainer = Color(0xFF214769),
                onTertiaryContainer = Color(0xFFD8EAFF)
            ),
            shapes = Shapes(
                small = RoundedCornerShape(14.dp),
                medium = RoundedCornerShape(22.dp),
                large = RoundedCornerShape(28.dp)
            ),
            cardBorderColors = listOf(Color(0x5538BDF8), Color(0x445EEAD4)),
            userBubbleShape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp),
            assistantBubbleShape = RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp),
            hasAmbientMotion = true,
            accentEmerald = Color(0xFF5EEAD4),
            accentCyan = Color(0xFF38BDF8),
            accentIndigo = Color(0xFF93C5FD),
            accentAmber = Color(0xFFFBBF24),
            accentCrimson = Color(0xFFF87171)
        )
        else -> if (useLight) PrivaThemeSpec(
            id = EMERALD,
            isLight = true,
            colorScheme = DaylightLightScheme,
            shapes = Shapes(
                small = RoundedCornerShape(10.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(20.dp)
            ),
            cardBorderColors = listOf(Color(0xFFD0DCEB), Color(0xFFC2DED4)),
            userBubbleShape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            assistantBubbleShape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
            hasAmbientMotion = false,
            accentEmerald = Color(0xFF047857),
            accentCyan = Color(0xFF0369A1),
            accentIndigo = Color(0xFF4338CA),
            accentAmber = Color(0xFF9A3E06),
            accentCrimson = Color(0xFFB91C1C)
        ) else PrivaThemeSpec(
            id = EMERALD,
            isLight = false,
            colorScheme = PrivaDarkScheme,
            shapes = Shapes(
                small = RoundedCornerShape(10.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(20.dp)
            ),
            cardBorderColors = emptyList(),
            userBubbleShape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            assistantBubbleShape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
            hasAmbientMotion = false,
            accentEmerald = Color(0xFF34D399),
            accentCyan = Color(0xFF38BDF8),
            accentIndigo = Color(0xFFA5B4FC),
            accentAmber = Color(0xFFFBBF24),
            accentCrimson = Color(0xFFF87171)
        )
    }
}

internal val LocalReducedMotion = staticCompositionLocalOf { false }
internal val LocalAppearance = staticCompositionLocalOf { EMERALD }
internal val LocalThemeMode = staticCompositionLocalOf { THEME_MODE_DARK }
internal val LocalThemeSpec = staticCompositionLocalOf { resolveThemeSpec(EMERALD, isLightOverride = false) }

@Composable
internal fun themeEmerald(): Color = LocalThemeSpec.current.accentEmerald

@Composable
internal fun themeCyan(): Color = LocalThemeSpec.current.accentCyan

@Composable
internal fun themeIndigo(): Color = LocalThemeSpec.current.accentIndigo

@Composable
internal fun themeAmber(): Color = LocalThemeSpec.current.accentAmber

@Composable
internal fun themeCrimson(): Color = LocalThemeSpec.current.accentCrimson

@Composable
fun PrivaGptTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    var theme by remember(prefs) { mutableStateOf(normalizeThemeId(prefs.getString("theme", EMERALD))) }
    var themeMode by remember(prefs) {
        val savedMode = prefs.getString("theme_mode", null)
        val initial = if (savedMode != null) {
            normalizeThemeMode(savedMode)
        } else {
            when (normalizeThemeId(prefs.getString("theme", EMERALD))) {
                DAYLIGHT -> THEME_MODE_LIGHT
                SYSTEM_AUTO -> THEME_MODE_AUTO
                else -> THEME_MODE_DARK
            }
        }
        mutableStateOf(initial)
    }
    var reducedMotion by remember(prefs) { mutableStateOf(prefs.getBoolean("reduce_motion", false)) }
    val localeState by AppLocale.state.collectAsState()
    val language = localeState.effective

    DisposableEffect(prefs, context) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (key == "theme") theme = normalizeThemeId(store.getString("theme", EMERALD))
            if (key == "theme_mode") themeMode = normalizeThemeMode(store.getString("theme_mode", THEME_MODE_DARK))
            if (key == "reduce_motion") reducedMotion = store.getBoolean("reduce_motion", false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val systemConfig = LocalConfiguration.current
    LaunchedEffect(context, systemConfig) { AppLocale.syncFromContext(context) }
    val targetLocale = remember(language) { Locale.forLanguageTag(language) }
    val config = remember(systemConfig, targetLocale) {
        Configuration(systemConfig).apply {
            setLocale(targetLocale)
            setLayoutDirection(targetLocale)
        }
    }
    val resources = remember(context, config) {
        context.createConfigurationContext(config).resources
    }
    val systemDark = isSystemInDarkTheme()
    val effectiveIsLight = when {
        theme == DAYLIGHT && themeMode != THEME_MODE_DARK -> true
        theme == SYSTEM_AUTO -> !systemDark
        themeMode == THEME_MODE_LIGHT -> true
        themeMode == THEME_MODE_DARK -> false
        else -> !systemDark
    }
    val effectivePaletteId = when {
        theme == SYSTEM_AUTO -> if (effectiveIsLight) DAYLIGHT else EMERALD
        theme == DAYLIGHT && !effectiveIsLight -> EMERALD
        else -> theme
    }
    val spec = remember(effectivePaletteId, effectiveIsLight) {
        resolveThemeSpec(effectivePaletteId, isLightOverride = effectiveIsLight)
    }
    val layoutDir = if (config.layoutDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalAppearance provides theme,
        LocalThemeMode provides themeMode,
        LocalReducedMotion provides reducedMotion,
        LocalThemeSpec provides spec,
        LocalContentColor provides spec.colorScheme.onBackground,
        LocalAppLanguage provides language,
        LocalAppLanguageSelection provides localeState.selection,
        LocalConfiguration provides config,
        LocalResources provides resources,
        LocalLayoutDirection provides layoutDir
    ) {
        MaterialTheme(
            colorScheme = spec.colorScheme,
            shapes = spec.shapes,
            typography = PrivaTypography,
            content = content
        )
    }
}

internal fun setInterfaceLanguage(context: Context, tag: String) {
    AppLocale.setLanguage(context, tag)
    com.privagpt.mobile.features.widgets.WidgetDataHelper.refreshAllWidgets(context.applicationContext)
}

internal fun setInterfaceTheme(context: Context, themeId: String) {
    val normalized = normalizeThemeId(themeId)
    val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    val editor = prefs.edit().putString("theme", normalized)
    when (normalized) {
        DAYLIGHT -> editor.putString("theme_mode", THEME_MODE_LIGHT)
        SYSTEM_AUTO -> editor.putString("theme_mode", THEME_MODE_AUTO)
        else -> {
            if (!prefs.contains("theme_mode")) {
                editor.putString("theme_mode", THEME_MODE_DARK)
            }
        }
    }
    editor.apply()
}

internal fun setInterfaceThemeMode(context: Context, mode: String) {
    val normalizedMode = normalizeThemeMode(mode)
    val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    val currentTheme = normalizeThemeId(prefs.getString("theme", EMERALD))
    val editor = prefs.edit().putString("theme_mode", normalizedMode)
    if (normalizedMode == THEME_MODE_DARK && (currentTheme == DAYLIGHT || currentTheme == SYSTEM_AUTO)) {
        editor.putString("theme", EMERALD)
    } else if (normalizedMode == THEME_MODE_LIGHT && currentTheme == SYSTEM_AUTO) {
        editor.putString("theme", DAYLIGHT)
    } else if (normalizedMode == THEME_MODE_AUTO && currentTheme == DAYLIGHT) {
        editor.putString("theme", EMERALD)
    }
    editor.apply()
}

internal fun setReducedMotion(context: Context, value: Boolean) {
    context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        .edit().putBoolean("reduce_motion", value).apply()
}
