package io.github.hafefrock.mcpbase.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

val LocalAppTheme = staticCompositionLocalOf { AppTheme.DEFAULT }

private val McpDefaultDarkColorScheme =
  darkColorScheme(
    primary = McpAccent,
    onPrimary = McpOnAccent,
    primaryContainer = McpAccentTint,
    onPrimaryContainer = McpAccent,
    secondary = McpTextMuted,
    onSecondary = McpBackground,
    secondaryContainer = McpSurfaceElevated,
    onSecondaryContainer = McpTextPrimary,
    background = McpBackground,
    onBackground = McpTextPrimary,
    surface = McpSurface,
    onSurface = McpTextPrimary,
    surfaceVariant = McpSurfaceElevated,
    onSurfaceVariant = McpTextMuted,
    surfaceContainer = McpSurface,
    surfaceContainerLow = McpSurface,
    surfaceContainerHigh = McpSurfaceElevated,
    surfaceContainerHighest = McpSwitchUncheckedTrack,
    outline = McpDivider,
    outlineVariant = McpDivider,
    error = McpDanger,
    onError = McpOnDanger,
    errorContainer = McpDangerContainer,
    onErrorContainer = McpOnDangerContainer,
  )

private val McpDefaultLightColorScheme =
  lightColorScheme(
    primary = McpLightAccent,
    onPrimary = McpLightOnAccent,
    primaryContainer = McpLightAccentTint,
    onPrimaryContainer = McpLightOnAccentTint,
    secondary = McpLightTextMuted,
    onSecondary = McpLightOnAccent,
    secondaryContainer = McpLightSurfaceElevated,
    onSecondaryContainer = McpLightTextPrimary,
    background = McpLightBackground,
    onBackground = McpLightTextPrimary,
    surface = McpLightSurface,
    onSurface = McpLightTextPrimary,
    surfaceVariant = McpLightSurfaceElevated,
    onSurfaceVariant = McpLightTextMuted,
    surfaceContainer = McpLightSurface,
    surfaceContainerLow = McpLightSurface,
    surfaceContainerHigh = McpLightSurfaceElevated,
    surfaceContainerHighest = McpLightSwitchUncheckedTrack,
    outline = McpLightDivider,
    outlineVariant = McpLightDivider,
    error = McpLightDanger,
    onError = McpLightOnDanger,
    errorContainer = McpLightDangerContainer,
    onErrorContainer = McpLightOnDangerContainer,
  )

private val McpCyberpunkDarkColorScheme =
  darkColorScheme(
    primary = CyberAccent,
    onPrimary = CyberOnAccent,
    primaryContainer = CyberAccentTint,
    onPrimaryContainer = CyberAccent,
    secondary = CyberSecondaryAccent,
    onSecondary = CyberBackground,
    secondaryContainer = CyberSurfaceElevated,
    onSecondaryContainer = CyberTextPrimary,
    background = CyberBackground,
    onBackground = CyberTextPrimary,
    surface = CyberSurface,
    onSurface = CyberTextPrimary,
    surfaceVariant = CyberSurfaceElevated,
    onSurfaceVariant = CyberTextMuted,
    surfaceContainer = CyberSurface,
    surfaceContainerLow = CyberSurface,
    surfaceContainerHigh = CyberSurfaceElevated,
    surfaceContainerHighest = CyberSwitchUncheckedTrack,
    outline = CyberDivider,
    outlineVariant = CyberDivider,
    error = CyberDanger,
    onError = CyberOnDanger,
    errorContainer = CyberDangerContainer,
    onErrorContainer = CyberOnDangerContainer,
  )

private val McpCyberpunkLightColorScheme =
  lightColorScheme(
    primary = CyberLightAccent,
    onPrimary = CyberLightOnAccent,
    primaryContainer = CyberLightAccentTint,
    onPrimaryContainer = CyberLightOnAccentTint,
    secondary = CyberLightSecondaryAccent,
    onSecondary = CyberLightOnAccent,
    secondaryContainer = CyberLightSurfaceElevated,
    onSecondaryContainer = CyberLightTextPrimary,
    background = CyberLightBackground,
    onBackground = CyberLightTextPrimary,
    surface = CyberLightSurface,
    onSurface = CyberLightTextPrimary,
    surfaceVariant = CyberLightSurfaceElevated,
    onSurfaceVariant = CyberLightTextMuted,
    surfaceContainer = CyberLightSurface,
    surfaceContainerLow = CyberLightSurface,
    surfaceContainerHigh = CyberLightSurfaceElevated,
    surfaceContainerHighest = CyberLightSwitchUncheckedTrack,
    outline = CyberLightDivider,
    outlineVariant = CyberLightDivider,
    error = CyberLightDanger,
    onError = CyberLightOnDanger,
    errorContainer = CyberLightDangerContainer,
    onErrorContainer = CyberLightOnDangerContainer,
  )

private val McpHackerDarkColorScheme =
  darkColorScheme(
    primary = HackerAccent,
    onPrimary = HackerOnAccent,
    primaryContainer = HackerAccentTint,
    onPrimaryContainer = HackerAccent,
    secondary = HackerSecondaryAccent,
    onSecondary = HackerBackground,
    secondaryContainer = HackerSurfaceElevated,
    onSecondaryContainer = HackerTextPrimary,
    background = HackerBackground,
    onBackground = HackerTextPrimary,
    surface = HackerSurface,
    onSurface = HackerTextPrimary,
    surfaceVariant = HackerSurfaceElevated,
    onSurfaceVariant = HackerTextMuted,
    surfaceContainer = HackerSurface,
    surfaceContainerLow = HackerSurface,
    surfaceContainerHigh = HackerSurfaceElevated,
    surfaceContainerHighest = HackerSwitchUncheckedTrack,
    outline = HackerDivider,
    outlineVariant = HackerDivider,
    error = HackerDanger,
    onError = HackerOnDanger,
    errorContainer = HackerDangerContainer,
    onErrorContainer = HackerOnDangerContainer,
  )

private val McpHackerLightColorScheme =
  lightColorScheme(
    primary = HackerLightAccent,
    onPrimary = HackerLightOnAccent,
    primaryContainer = HackerLightAccentTint,
    onPrimaryContainer = HackerLightOnAccentTint,
    secondary = HackerLightSecondaryAccent,
    onSecondary = HackerLightOnAccent,
    secondaryContainer = HackerLightSurfaceElevated,
    onSecondaryContainer = HackerLightTextPrimary,
    background = HackerLightBackground,
    onBackground = HackerLightTextPrimary,
    surface = HackerLightSurface,
    onSurface = HackerLightTextPrimary,
    surfaceVariant = HackerLightSurfaceElevated,
    onSurfaceVariant = HackerLightTextMuted,
    surfaceContainer = HackerLightSurface,
    surfaceContainerLow = HackerLightSurface,
    surfaceContainerHigh = HackerLightSurfaceElevated,
    surfaceContainerHighest = HackerLightSwitchUncheckedTrack,
    outline = HackerLightDivider,
    outlineVariant = HackerLightDivider,
    error = HackerLightDanger,
    onError = HackerLightOnDanger,
    errorContainer = HackerLightDangerContainer,
    onErrorContainer = HackerLightOnDangerContainer,
  )

@Composable
fun McpBaseTheme(
  appTheme: AppTheme = AppTheme.DEFAULT,
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when (appTheme) {
      AppTheme.DEFAULT ->
        if (darkTheme) McpDefaultDarkColorScheme else McpDefaultLightColorScheme
      AppTheme.CYBERPUNK ->
        if (darkTheme) McpCyberpunkDarkColorScheme else McpCyberpunkLightColorScheme
      AppTheme.HACKER ->
        if (darkTheme) McpHackerDarkColorScheme else McpHackerLightColorScheme
    }
  val shapes =
    when (appTheme) {
      AppTheme.DEFAULT -> DefaultAppShapes
      AppTheme.CYBERPUNK -> CyberpunkAppShapes
      AppTheme.HACKER -> HackerAppShapes
    }
  CompositionLocalProvider(LocalAppTheme provides appTheme) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = McpTypography,
      shapes = shapes,
      content = content,
    )
  }
}
