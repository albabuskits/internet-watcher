package com.netscope.watcher.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.netscope.watcher.domain.model.ThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = CyanDownload,
    onPrimary = NetBgDark,
    secondary = EmeraldUpload,
    onSecondary = NetBgDark,
    tertiary = IndigoWifi,
    background = NetBgDark,
    onBackground = NetTextPrimaryDark,
    surface = NetSurfaceDark,
    onSurface = NetTextPrimaryDark,
    surfaceVariant = NetSurfaceElevatedDark,
    onSurfaceVariant = NetTextSecondaryDark,
    outline = NetOutlineDark,
    error = CrimsonAlert
)

private val LightColorScheme = lightColorScheme(
    primary = CyanDownloadDark,
    onPrimary = NetSurfaceLight,
    secondary = EmeraldUpload,
    onSecondary = NetSurfaceLight,
    tertiary = IndigoWifi,
    background = NetBgLight,
    onBackground = NetTextPrimaryLight,
    surface = NetSurfaceLight,
    onSurface = NetTextPrimaryLight,
    surfaceVariant = NetSurfaceElevatedLight,
    onSurfaceVariant = NetTextSecondaryLight,
    outline = NetOutlineLight,
    error = CrimsonAlert
)

@Composable
fun NetScopeTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkColorScheme else LightColorScheme,
        typography = NetScopeTypography,
        content = content
    )
}
