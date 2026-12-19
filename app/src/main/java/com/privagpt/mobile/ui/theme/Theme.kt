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
val PrivaEmerald = Color(0xFF10B981)
val PrivaCyan = Color(0xFF38BDF8)
val PrivaIndigo = Color(0xFF818CF8)
val PrivaAmber = Color(0xFFF59E0B)
val PrivaCrimson = Color(0xFFEF4444)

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
    val accentAmber: Color,
    val accentCrimson: Color
)

private val PrivaDarkScheme = darkColorScheme(
    primary = PrivaEmerald,
    onPrimary = Color(0xFF032318),
    primaryContainer = Color(0xFF0D3D2E),
    onPrimaryContainer = Color(0xFF9BF6D3),
    secondary = PrivaCyan,
    onSecondary = Color(0xFF042230),
    secondaryContainer = Color(0xFF103247),
    onSecondaryContainer = Color(0xFFB7EAFF),
    tertiary = Color(0xFFA8B0FF),
    onTertiary = Color(0xFF10184B),
    tertiaryContainer = Color(0xFF2B3767),
    onTertiaryContainer = Color(0xFFDEE3FF),
    background = PrivaObsidian,
    onBackground = Color(0xFFE5EDF7),
    surface = PrivaSlateSurface,
    onSurface = Color(0xFFE5EDF7),
    surfaceVariant = PrivaSlateVariant,
    onSurfaceVariant = Color(0xFFBBC9DB),
    surfaceTint = PrivaEmerald,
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
    outline = Color(0xFF7788A3),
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
    tertiary = Color(0xFF5146AA),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEAE5FF),
    onTertiaryContainer = Color(0xFF292456),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE8EEF6),
    onSurfaceVariant = Color(0xFF475569),
    surfaceTint = Color(0xFF047857),
    surfaceDim = Color(0xFFDCE5E9),
    surfaceBright = Color(0xFFFDFEFF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5F6),
    surfaceContainer = Color(0xFFEAF0F2),
    surfaceContainerHigh = Color(0xFFE4EBEF),
    surfaceContainerHighest = Color(0xFFDBE5EA),
    inverseSurface = Color(0xFF27333B),
    inverseOnSurface = Color(0xFFF0F5F7),
    inversePrimary = Color(0xFF79E0BC),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    outline = Color(0xFF687B89),
    outlineVariant = Color(0xFFA6B5BF)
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

internal fun resolveThemeSpec(rawId: String?): PrivaThemeSpec {
    return when (normalizeThemeId(rawId)) {
        AURORA -> PrivaThemeSpec(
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
                surface = Color(0xFF101D33),
                surfaceVariant = Color(0xFF1C2D49),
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
            accentCyan = Color(0xFF91A5FF),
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
            cardBorderColors = listOf(Color(0xFFD8E2EE), Color(0xFFCFE4DD)),
            userBubbleShape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            assistantBubbleShape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
            hasAmbientMotion = false,
            accentEmerald = Color(0xFF047857),
            accentCyan = Color(0xFF0369A1),
            accentAmber = Color(0xFFB45309),
            accentCrimson = Color(0xFFDC2626)
        )
        CYBER -> PrivaThemeSpec(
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
                background = Color(0xFF04040A),
                surface = Color(0xFF0C0E19),
                surfaceVariant = Color(0xFF171A2E),
                surfaceContainer = Color(0xFF111322),
                outline = Color(0xFF8C79B6),
                surfaceDim = Color(0xFF04040A),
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
            accentAmber = Color(0xFFFBBF24),
            accentCrimson = Color(0xFFFB7185)
        )
        OCEAN -> PrivaThemeSpec(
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
                surface = Color(0xFF0E2235),
                surfaceVariant = Color(0xFF17324A),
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
            accentAmber = Color(0xFFFBBF24),
            accentCrimson = Color(0xFFF87171)
        )
        else -> PrivaThemeSpec(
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
            accentEmerald = PrivaEmerald,
            accentCyan = PrivaCyan,
            accentAmber = PrivaAmber,
            accentCrimson = PrivaCrimson
        )
    }
}

internal val LocalReducedMotion = staticCompositionLocalOf { false }
internal val LocalAppearance = staticCompositionLocalOf { EMERALD }
internal val LocalThemeSpec = staticCompositionLocalOf { resolveThemeSpec(EMERALD) }

@Composable
internal fun themeEmerald(): Color = LocalThemeSpec.current.accentEmerald

@Composable
internal fun themeCyan(): Color = LocalThemeSpec.current.accentCyan

@Composable
internal fun themeAmber(): Color = LocalThemeSpec.current.accentAmber

@Composable
internal fun themeCrimson(): Color = LocalThemeSpec.current.accentCrimson

@Composable
fun PrivaGptTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    var theme by remember(prefs) { mutableStateOf(normalizeThemeId(prefs.getString("theme", EMERALD))) }
    var reducedMotion by remember(prefs) { mutableStateOf(prefs.getBoolean("reduce_motion", false)) }
    val localeState by AppLocale.state.collectAsState()
    val language = localeState.effective

    DisposableEffect(prefs, context) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (key == "theme") theme = normalizeThemeId(store.getString("theme", EMERALD))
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
    val effectiveThemeId = if (theme == SYSTEM_AUTO) {
        if (systemDark) EMERALD else DAYLIGHT
    } else {
        theme
    }
    val spec = remember(effectiveThemeId) { resolveThemeSpec(effectiveThemeId) }
    val layoutDir = if (config.layoutDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalAppearance provides theme,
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
    context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        .edit()
        .putString("theme", normalized)
        .apply()
}

internal fun setReducedMotion(context: Context, value: Boolean) {
    context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        .edit().putBoolean("reduce_motion", value).apply()
}
