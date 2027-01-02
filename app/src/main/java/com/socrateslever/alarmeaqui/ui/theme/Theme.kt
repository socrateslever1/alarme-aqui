package com.socrateslever.alarmeaqui.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.socrateslever.alarmeaqui.data.AppTheme
import java.util.Calendar
import kotlinx.coroutines.delay

val LocalAppTheme = staticCompositionLocalOf { AppTheme.NOITE }

/** True when the rendered theme is dark right now (automatic by hour, or Mapa total at night). */
val LocalAppDark = staticCompositionLocalOf { true }

// A · Noite na estrada — deep night blue, headlight amber, translucent cards.
private val NoiteColorScheme = darkColorScheme(
    primary = Color(0xFFFFB340),
    onPrimary = Color(0xFF231600),
    primaryContainer = Color(0xFF3A2A08),
    onPrimaryContainer = Color(0xFFFFD28A),
    secondary = Color(0xFF9DB8E8),
    onSecondary = Color(0xFF0B1B38),
    secondaryContainer = Color(0xFF1C2E52),
    onSecondaryContainer = Color(0xFFD6E2FA),
    tertiary = Color(0xFF7FD1C0),
    onTertiary = Color(0xFF06332B),
    background = Color(0xFF0B1226),
    onBackground = Color(0xFFF4F6FF),
    surface = Color(0xFF101C3A),
    onSurface = Color(0xFFF4F6FF),
    surfaceVariant = Color(0xFF1A2A4F),
    onSurfaceVariant = Color(0xFFC3CFEA),
    surfaceContainer = Color(0xFF14234A),
    surfaceContainerHigh = Color(0xFF1A2C5A),
    surfaceContainerHighest = Color(0xFF21366B),
    surfaceContainerLow = Color(0xFF0E1834),
    surfaceContainerLowest = Color(0xFF0B1226),
    outline = Color(0xFF5A6E9E),
    outlineVariant = Color(0xFF2C3E66),
    error = Color(0xFFFFB4A8),
    onError = Color(0xFF4A0E06),
)

// B · Amanhecer — warm off-white, deep teal.
private val AmanhecerColorScheme = lightColorScheme(
    primary = Color(0xFF0E7C72),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC9EDE6),
    onPrimaryContainer = Color(0xFF063B36),
    secondary = Color(0xFFB97A1E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF6E3C2),
    onSecondaryContainer = Color(0xFF4A2E04),
    tertiary = Color(0xFF3E6B8E),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFAF6EF),
    onBackground = Color(0xFF17302E),
    surface = Color(0xFFFFFCF6),
    onSurface = Color(0xFF17302E),
    surfaceVariant = Color(0xFFEDE4D3),
    onSurfaceVariant = Color(0xFF4E5A55),
    surfaceContainer = Color(0xFFF3ECDD),
    surfaceContainerHigh = Color(0xFFEDE3CF),
    surfaceContainerHighest = Color(0xFFE5D8BE),
    surfaceContainerLow = Color(0xFFFBF7EE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    outline = Color(0xFF8A948C),
    outlineVariant = Color(0xFFD8CFBB),
    error = Color(0xFFBA2B1E),
    onError = Color(0xFFFFFFFF),
)

// C · Mapa total — light, map-first, deep green ink over the map.
private val MapaTotalColorScheme = lightColorScheme(
    primary = Color(0xFF17302E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCBE3D4),
    onPrimaryContainer = Color(0xFF0C2422),
    secondary = Color(0xFF0E7C72),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC9EDE6),
    onSecondaryContainer = Color(0xFF063B36),
    tertiary = Color(0xFFB97A1E),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFDCEAD9),
    onBackground = Color(0xFF17302E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17302E),
    surfaceVariant = Color(0xFFE2EDE0),
    onSurfaceVariant = Color(0xFF43534C),
    surfaceContainer = Color(0xFFF2F7F0),
    surfaceContainerHigh = Color(0xFFE6F0E4),
    surfaceContainerHighest = Color(0xFFD8E8D5),
    surfaceContainerLow = Color(0xFFFAFDF9),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    outline = Color(0xFF7E8F84),
    outlineVariant = Color(0xFFCBDACB),
    error = Color(0xFFBA2B1E),
    onError = Color(0xFFFFFFFF),
)

// C at night — same map-first identity, dark so nothing glares white.
private val MapaTotalNoiteColorScheme = darkColorScheme(
    primary = Color(0xFF9FD8B4),
    onPrimary = Color(0xFF0C2422),
    primaryContainer = Color(0xFF1E4636),
    onPrimaryContainer = Color(0xFFCBE3D4),
    secondary = Color(0xFF7FD1C0),
    onSecondary = Color(0xFF06332B),
    secondaryContainer = Color(0xFF17453C),
    onSecondaryContainer = Color(0xFFC9EDE6),
    tertiary = Color(0xFFFFB340),
    onTertiary = Color(0xFF231600),
    background = Color(0xFF0D1B16),
    onBackground = Color(0xFFE6F2E9),
    surface = Color(0xFF13241C),
    onSurface = Color(0xFFE6F2E9),
    surfaceVariant = Color(0xFF1C3328),
    onSurfaceVariant = Color(0xFFB9CFC0),
    surfaceContainer = Color(0xFF162A20),
    surfaceContainerHigh = Color(0xFF1C3529),
    surfaceContainerHighest = Color(0xFF244233),
    surfaceContainerLow = Color(0xFF10201A),
    surfaceContainerLowest = Color(0xFF0D1B16),
    outline = Color(0xFF5F7A68),
    outlineVariant = Color(0xFF2A4436),
    error = Color(0xFFFFB4A8),
    onError = Color(0xFF4A0E06),
)

private val AlarmeAquiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun GeoAlarmTheme(
    appTheme: AppTheme = AppTheme.AUTOMATICO,
    // Kept for existing call sites/previews; the chosen AppTheme decides
    // light/dark and the palette is fixed per theme (no dynamic color).
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    // Automatic follows the local hour and flips live at 06:00/18:00
    // without restarting or losing state.
    var hour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    LaunchedEffect(appTheme) {
        while (true) {
            val now = Calendar.getInstance()
            hour = now.get(Calendar.HOUR_OF_DAY)
            val minutesNow = hour * 60 + now.get(Calendar.MINUTE)
            val nextBoundary = when {
                minutesNow < 6 * 60 -> 6 * 60
                minutesNow < 18 * 60 -> 18 * 60
                else -> 24 * 60 + 6 * 60
            }
            delay(((nextBoundary - minutesNow) * 60_000L).coerceAtLeast(1_000L))
        }
    }
    val resolved = appTheme.resolvedAt(hour)
    val isDark = appTheme.isDarkAt(hour)
    val colorScheme = when (resolved) {
        AppTheme.NOITE -> NoiteColorScheme
        AppTheme.AMANHECER -> AmanhecerColorScheme
        AppTheme.MAPA_TOTAL -> if (isDark) MapaTotalNoiteColorScheme else MapaTotalColorScheme
        AppTheme.AUTOMATICO -> NoiteColorScheme // unreachable: resolved above
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(LocalAppTheme provides resolved, LocalAppDark provides isDark) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AlarmeAquiShapes,
            content = content
        )
    }
}
