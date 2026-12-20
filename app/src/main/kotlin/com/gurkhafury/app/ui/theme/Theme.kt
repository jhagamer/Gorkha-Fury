package com.gurkhafury.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Theme lock: "Elevated Dark / Editorial" (premium-ui-motion skill). Charcoal steps instead of pure black, off-white type,
// hairline outlines and ONE accent (team red #FF4655) reserved for active states, primary actions and key data.
private val Accent = Color(0xFFFF4655)
private val FallbackDark = darkColorScheme(
  primary = Accent, onPrimary = Color(0xFF0E1116), primaryContainer = Color(0xFF3A1217), onPrimaryContainer = Color(0xFFFFD9DC),
  secondary = Color(0xFFAEB6C4), onSecondary = Color(0xFF0E1116), secondaryContainer = Color(0xFF252B35), onSecondaryContainer = Color(0xFFDDE2EA),
  tertiary = Color(0xFF94A3B8), onTertiary = Color(0xFF0E1116), tertiaryContainer = Color(0xFF1E2633), onTertiaryContainer = Color(0xFFD5DDEA),
  background = Color(0xFF0E1116), onBackground = Color(0xFFECEEF2),
  surface = Color(0xFF0E1116), onSurface = Color(0xFFECEEF2), surfaceVariant = Color(0xFF1B1F27), onSurfaceVariant = Color(0xFF9AA1AD),
  surfaceContainerLowest = Color(0xFF0E1116), surfaceContainerLow = Color(0xFF12151B), surfaceContainer = Color(0xFF16181D),
  surfaceContainerHigh = Color(0xFF1B1F26), surfaceContainerHighest = Color(0xFF21252D),
  outline = Color(0xFF3A404B), outlineVariant = Color(0xFF242932),
  error = Color(0xFFFF8A80), onError = Color(0xFF3B0A07), errorContainer = Color(0xFF4A1612), onErrorContainer = Color(0xFFFFDAD6),
  inverseSurface = Color(0xFFECEEF2), inverseOnSurface = Color(0xFF16181D), inversePrimary = Color(0xFFB3202E), scrim = Color(0xFF07090C),
)
// "Tactile Minimalism" is only used when the phone's light setting is followed (Settings, Appearance).
private val FallbackLight = lightColorScheme(
  primary = Color(0xFFD93A49), onPrimary = Color.White, primaryContainer = Color(0xFFFFDAD9), onPrimaryContainer = Color(0xFF410008),
  secondary = Color(0xFF5B6270), onSecondary = Color.White, secondaryContainer = Color(0xFFE6E8ED), onSecondaryContainer = Color(0xFF181C24),
  tertiary = Color(0xFF5E6B7E), onTertiary = Color.White, tertiaryContainer = Color(0xFFE2E7EF), onTertiaryContainer = Color(0xFF131A25),
  background = Color(0xFFF9F9F7), onBackground = Color(0xFF16181D),
  surface = Color(0xFFF9F9F7), onSurface = Color(0xFF16181D), surfaceVariant = Color(0xFFEDEDE9), onSurfaceVariant = Color(0xFF5A606B),
  surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF4F4F1), surfaceContainer = Color(0xFFEFEFEB),
  surfaceContainerHigh = Color(0xFFE9E9E5), surfaceContainerHighest = Color(0xFFE3E3DF),
  outline = Color(0xFFC9CAC4), outlineVariant = Color(0xFFE0E0DA),
  error = Color(0xFFBA1A1A), onError = Color.White,
)

// Typography discipline: tight tracking on display and headline sizes, 1.5 line height on body copy,
// tabular figures on every label style and on small body text (timers, counts, scores, tables) so digits never jitter.
private val Base = Typography()
private const val TNUM = "tnum"
private val GfTypography = Typography(
  displayLarge = Base.displayLarge.copy(letterSpacing = (-0.03).em), displayMedium = Base.displayMedium.copy(letterSpacing = (-0.03).em), displaySmall = Base.displaySmall.copy(letterSpacing = (-0.025).em),
  headlineLarge = Base.headlineLarge.copy(letterSpacing = (-0.02).em), headlineMedium = Base.headlineMedium.copy(letterSpacing = (-0.02).em), headlineSmall = Base.headlineSmall.copy(letterSpacing = (-0.02).em),
  titleLarge = Base.titleLarge.copy(letterSpacing = (-0.01).em),
  bodyLarge = Base.bodyLarge.copy(lineHeight = 24.sp), bodyMedium = Base.bodyMedium.copy(lineHeight = 21.sp), bodySmall = Base.bodySmall.copy(lineHeight = 18.sp, fontFeatureSettings = TNUM),
  labelLarge = Base.labelLarge.copy(fontFeatureSettings = TNUM), labelMedium = Base.labelMedium.copy(fontFeatureSettings = TNUM), labelSmall = Base.labelSmall.copy(fontFeatureSettings = TNUM),
)

// Material You uses large, soft corners.
private val GfShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun GurkhaTheme(dark: Boolean = isSystemInDarkTheme(), dynamic: Boolean = false, ambient: Boolean = false, content: @Composable () -> Unit) {
  val ctx = LocalContext.current
  val scheme = when {
    dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    dark -> FallbackDark
    else -> FallbackLight
  }
  // with the animated background on, screens are see-through so it shows behind them
  MaterialTheme(colorScheme = if (ambient) scheme.copy(background = Color.Transparent) else scheme, shapes = GfShapes, typography = GfTypography, content = content)
}
