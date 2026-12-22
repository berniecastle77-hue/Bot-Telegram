package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val DarkColorScheme =
  darkColorScheme(
    primary = SkyPrimaryDark,
    onPrimary = SkyOnPrimaryDark,
    primaryContainer = SkyContainerDark,
    onPrimaryContainer = SkyOnContainerDark,
    secondary = EmeraldDark,
    onSecondary = EmeraldOnDark,
    secondaryContainer = EmeraldContainerDark,
    onSecondaryContainer = EmeraldOnContainerDark,
    tertiary = AmberDark,
    onTertiary = AmberOnDark,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberOnContainerDark,
    error = RoseErrorDark,
    onError = RoseOnErrorDark,
    errorContainer = RoseErrorContainerDark,
    onErrorContainer = RoseOnErrorContainerDark,
    background = SlateBgDark,
    onBackground = SlateTextDark,
    surface = SlateSurfaceDark,
    onSurface = SlateTextDark,
    surfaceVariant = SlateCardHighDark,
    onSurfaceVariant = SlateMutedDark,
    surfaceContainerLowest = SlateBgDark,
    surfaceContainerLow = SlateSurfaceDark,
    surfaceContainer = SlateCardDark,
    surfaceContainerHigh = SlateCardHighDark,
    surfaceContainerHighest = SlateCardHighestDark,
    outline = SlateOutlineDark,
    outlineVariant = SlateOutlineVariantDark,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = SkyPrimaryLight,
    onPrimary = SkyOnPrimaryLight,
    primaryContainer = SkyContainerLight,
    onPrimaryContainer = SkyOnContainerLight,
    secondary = EmeraldLight,
    onSecondary = EmeraldOnLight,
    secondaryContainer = EmeraldContainerLight,
    onSecondaryContainer = EmeraldOnContainerLight,
    tertiary = AmberLight,
    onTertiary = AmberOnLight,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = AmberOnContainerLight,
    error = RoseErrorLight,
    onError = Color.White,
    errorContainer = RoseErrorContainerLight,
    onErrorContainer = RoseOnErrorContainerLight,
    background = IceBgLight,
    onBackground = IceTextLight,
    surface = IceSurfaceLight,
    onSurface = IceTextLight,
    surfaceVariant = IceCardHighLight,
    onSurfaceVariant = IceMutedLight,
    surfaceContainerLowest = IceBgLight,
    surfaceContainerLow = IceSurfaceLight,
    surfaceContainer = IceCardLight,
    surfaceContainerHigh = IceCardHighLight,
    surfaceContainerHighest = IceCardHighestLight,
    outline = IceOutlineLight,
    outlineVariant = IceOutlineVariantLight,
  )

data class TeleForgeExtendedColors(
  val incomingBubble: Color,
  val outgoingBubble: Color,
  val isDark: Boolean,
)

val LocalTeleForgeColors =
  staticCompositionLocalOf {
    TeleForgeExtendedColors(
      incomingBubble = BubbleIncomingDark,
      outgoingBubble = BubbleOutgoingDark,
      isDark = true,
    )
  }

val TeleForgeShapes =
  Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

@Composable
fun TeleForgeTheme(
  darkTheme: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val extendedColors =
    if (darkTheme) {
      TeleForgeExtendedColors(
        incomingBubble = BubbleIncomingDark,
        outgoingBubble = BubbleOutgoingDark,
        isDark = true,
      )
    } else {
      TeleForgeExtendedColors(
        incomingBubble = BubbleIncomingLight,
        outgoingBubble = BubbleOutgoingLight,
        isDark = false,
      )
    }

  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !darkTheme
        controller.isAppearanceLightNavigationBars = !darkTheme
      }
    }
  }

  CompositionLocalProvider(LocalTeleForgeColors provides extendedColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = TeleForgeTypography,
      shapes = TeleForgeShapes,
      content = content,
    )
  }
}
