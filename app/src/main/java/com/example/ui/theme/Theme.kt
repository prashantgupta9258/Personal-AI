package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.domain.model.ThemeMode

private val LightColorScheme = lightColorScheme(
  primary = SlateInk,
  onPrimary = PureWhite,
  primaryContainer = NavyContainerLight,
  onPrimaryContainer = SlateInk,
  secondary = TealAccent,
  onSecondary = PureWhite,
  secondaryContainer = TealContainerLight,
  onSecondaryContainer = OnTealContainerLight,
  tertiary = TealAccent,
  onTertiary = PureWhite,
  background = SoftIceBackground,
  onBackground = SlateInk,
  surface = PureWhite,
  onSurface = SlateInk,
  surfaceVariant = SoftSlateSurfaceVariant,
  onSurfaceVariant = SlateMuted,
  surfaceContainerLowest = PureWhite,
  surfaceContainerLow = SoftIceBackground,
  surfaceContainer = SoftSlateSurfaceVariant,
  surfaceContainerHigh = NavyContainerLight,
  surfaceContainerHighest = SlateOutlineVariant,
  outline = SlateOutline,
  outlineVariant = SlateOutline,
  error = ErrorRedLight,
  onError = PureWhite,
  errorContainer = ErrorContainerLight,
  onErrorContainer = OnErrorContainerLight,
)

private val DarkColorScheme = darkColorScheme(
  primary = LightInk,
  onPrimary = SlateInk,
  primaryContainer = DeepSlateElevated,
  onPrimaryContainer = LightInk,
  secondary = MintAccent,
  onSecondary = SlateInk,
  secondaryContainer = TealContainerDark,
  onSecondaryContainer = OnTealContainerDark,
  tertiary = MintAccent,
  onTertiary = SlateInk,
  background = MidnightBackground,
  onBackground = LightInk,
  surface = DeepSlateSurface,
  onSurface = LightInk,
  surfaceVariant = DeepSlateVariant,
  onSurfaceVariant = MutedGreyText,
  surfaceContainerLowest = MidnightBackground,
  surfaceContainerLow = DeepSlateSurface,
  surfaceContainer = DeepSlateVariant,
  surfaceContainerHigh = DeepSlateElevated,
  surfaceContainerHighest = DeepSlateOutline,
  outline = DeepSlateOutline,
  outlineVariant = DeepSlateOutlineVariant,
  error = ErrorRedDark,
  onError = SlateInk,
  errorContainer = ErrorContainerDark,
  onErrorContainer = OnErrorContainerDark,
)

val PersonalAiShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PersonalAiTheme(
  themeMode: ThemeMode = ThemeMode.LIGHT,
  content: @Composable () -> Unit,
) {
  val darkTheme = when (themeMode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
  }

  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window ?: return@SideEffect
      val controller = WindowCompat.getInsetsController(window, view)
      controller.isAppearanceLightStatusBars = !darkTheme
      controller.isAppearanceLightNavigationBars = !darkTheme
    }
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = PersonalAiShapes,
    content = content,
  )
}
