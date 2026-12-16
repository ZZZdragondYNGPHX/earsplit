package com.earsplit.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class EarSplitSemanticColors(
    val leftEarContainer: Color,
    val onLeftEarContainer: Color,
    val leftEarAccent: Color,
    val rightEarContainer: Color,
    val onRightEarContainer: Color,
    val rightEarAccent: Color,
    val muteContainer: Color,
    val onMuteContainer: Color,
    val muteAccent: Color,
    val liveContainer: Color,
    val onLiveContainer: Color,
    val liveDot: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningAccent: Color,
    val terminalBackground: Color,
    val terminalSurface: Color,
    val terminalText: Color,
    val terminalMuted: Color,
    val logDebug: Color,
    val logInfo: Color,
    val logWarn: Color,
    val logError: Color,
)

private val AcousticLightColorScheme = lightColorScheme(
    primary = Color(0xFF2F45B5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDE2FF),
    onPrimaryContainer = Color(0xFF0A1B6E),
    secondary = Color(0xFF006876),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB3ECF7),
    onSecondaryContainer = Color(0xFF001F25),
    tertiary = Color(0xFF9C5400),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDDBA),
    onTertiaryContainer = Color(0xFF331800),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6F7FC),
    onBackground = Color(0xFF171B26),
    surface = Color(0xFFF6F7FC),
    onSurface = Color(0xFF171B26),
    surfaceVariant = Color(0xFFE1E4F0),
    onSurfaceVariant = Color(0xFF454A5C),
    outline = Color(0xFF757B8E),
    outlineVariant = Color(0xFFC5CAD9),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F2FA),
    surfaceContainer = Color(0xFFE9ECF6),
    surfaceContainerHigh = Color(0xFFE2E6F2),
    surfaceContainerHighest = Color(0xFFDBDFF0),
)

private val AcousticDarkColorScheme = darkColorScheme(
    primary = Color(0xFFB7C4FF),
    onPrimary = Color(0xFF0B2182),
    primaryContainer = Color(0xFF223699),
    onPrimaryContainer = Color(0xFFDDE2FF),
    secondary = Color(0xFF6CD5E8),
    onSecondary = Color(0xFF00363E),
    secondaryContainer = Color(0xFF004E59),
    onSecondaryContainer = Color(0xFFB3ECF7),
    tertiary = Color(0xFFFFB96C),
    onTertiary = Color(0xFF532A00),
    tertiaryContainer = Color(0xFF763E00),
    onTertiaryContainer = Color(0xFFFFDDBA),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1119),
    onBackground = Color(0xFFE4E7F2),
    surface = Color(0xFF0E1119),
    onSurface = Color(0xFFE4E7F2),
    surfaceVariant = Color(0xFF282D3D),
    onSurfaceVariant = Color(0xFFBFC4D6),
    outline = Color(0xFF8A90A4),
    outlineVariant = Color(0xFF3E4458),
    surfaceContainerLowest = Color(0xFF090B11),
    surfaceContainerLow = Color(0xFF151925),
    surfaceContainer = Color(0xFF1B202E),
    surfaceContainerHigh = Color(0xFF23293A),
    surfaceContainerHighest = Color(0xFF2C3347),
)

private val LightSemanticColors = EarSplitSemanticColors(
    leftEarContainer = Color(0xFFD2F0F7),
    onLeftEarContainer = Color(0xFF003640),
    leftEarAccent = Color(0xFF00778B),
    rightEarContainer = Color(0xFFFFE5C7),
    onRightEarContainer = Color(0xFF472500),
    rightEarAccent = Color(0xFFC46B00),
    muteContainer = Color(0xFFE7E2F0),
    onMuteContainer = Color(0xFF382F4B),
    muteAccent = Color(0xFF655780),
    liveContainer = Color(0xFFD0F4DF),
    onLiveContainer = Color(0xFF073A1E),
    liveDot = Color(0xFF128947),
    warningContainer = Color(0xFFFFE9C2),
    onWarningContainer = Color(0xFF422C00),
    warningAccent = Color(0xFFB26A00),
    terminalBackground = Color(0xFF11141D),
    terminalSurface = Color(0xFF1A1F2C),
    terminalText = Color(0xFFE2E6F3),
    terminalMuted = Color(0xFF8B93AB),
    logDebug = Color(0xFF94A0B8),
    logInfo = Color(0xFF5AD2E6),
    logWarn = Color(0xFFFFBF5A),
    logError = Color(0xFFFF7A85),
)

private val DarkSemanticColors = EarSplitSemanticColors(
    leftEarContainer = Color(0xFF0F3E4A),
    onLeftEarContainer = Color(0xFFB4EFFB),
    leftEarAccent = Color(0xFF5FD4E8),
    rightEarContainer = Color(0xFF4F300D),
    onRightEarContainer = Color(0xFFFFE0BA),
    rightEarAccent = Color(0xFFFFB764),
    muteContainer = Color(0xFF322C42),
    onMuteContainer = Color(0xFFDCD3EE),
    muteAccent = Color(0xFFB3A3D1),
    liveContainer = Color(0xFF123C25),
    onLiveContainer = Color(0xFFA7F0C5),
    liveDot = Color(0xFF4BE08B),
    warningContainer = Color(0xFF47320A),
    onWarningContainer = Color(0xFFFFDFA6),
    warningAccent = Color(0xFFFFBD4A),
    terminalBackground = Color(0xFF0A0C12),
    terminalSurface = Color(0xFF131722),
    terminalText = Color(0xFFE2E6F3),
    terminalMuted = Color(0xFF8B93AB),
    logDebug = Color(0xFF8D98B0),
    logInfo = Color(0xFF5AD2E6),
    logWarn = Color(0xFFFFBF5A),
    logError = Color(0xFFFF7A85),
)

val LocalEarSplitColors = staticCompositionLocalOf { LightSemanticColors }

object EarSplitTheme {
    val semantic: EarSplitSemanticColors
        @Composable get() = LocalEarSplitColors.current
}

object EarSplitShapes {
    val HeroCard = RoundedCornerShape(28.dp)
    val AppCard = RoundedCornerShape(24.dp)
    val BannerCard = RoundedCornerShape(22.dp)
    val InnerCard = RoundedCornerShape(20.dp)
    val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val AppIcon = RoundedCornerShape(14.dp)
}

private val EarSplitM3Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val EarSplitTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    ),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EarSplitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> AcousticDarkColorScheme
        else -> AcousticLightColorScheme
    }
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalEarSplitColors provides semanticColors) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = EarSplitM3Shapes,
            typography = EarSplitTypography,
            content = content,
        )
    }
}
