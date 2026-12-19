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
    primaryContainer = NetSurfaceElevatedDark,
    onPrimaryContainer = CyanDownload,
    secondary = EmeraldUpload,
    onSecondary = NetBgDark,
    secondaryContainer = NetSurfaceElevatedDark,
    onSecondaryContainer = EmeraldUpload,
    tertiary = IndigoWifi,
    background = NetBgDark,
    onBackground = NetTextPrimaryDark,
    surface = NetSurfaceDark,
    onSurface = NetTextPrimaryDark,
    surfaceVariant = NetSurfaceElevatedDark,
    onSurfaceVariant = NetTextSecondaryDark,
    outline = NetOutlineDark,
    outlineVariant = NetOutlineDark.copy(alpha = 0.55f),
    error = CrimsonAlert,
    onError = NetBgDark
)

private val LightColorScheme = lightColorScheme(
    primary = CyanDownloadDark,
    onPrimary = NetSurfaceLight,
    primaryContainer = NetSurfaceElevatedLight,
    onPrimaryContainer = CyanDownloadDark,
    secondary = EmeraldUploadDark,
    onSecondary = NetSurfaceLight,
    secondaryContainer = NetSurfaceElevatedLight,
    onSecondaryContainer = EmeraldUploadDark,
    tertiary = IndigoWifiDark,
    background = NetBgLight,
    onBackground = NetTextPrimaryLight,
    surface = NetSurfaceLight,
    onSurface = NetTextPrimaryLight,
    surfaceVariant = NetSurfaceElevatedLight,
    onSurfaceVariant = NetTextSecondaryLight,
    outline = NetOutlineLight,
    outlineVariant = NetOutlineLight.copy(alpha = 0.7f),
    error = CrimsonAlertDark,
    onError = NetSurfaceLight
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
