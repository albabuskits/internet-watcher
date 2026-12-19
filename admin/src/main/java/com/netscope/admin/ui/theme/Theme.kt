package com.netscope.admin.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF080D18)
val SurfaceDark = Color(0xFF0F172A)
val OutlineDark = Color(0xFF253554)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

val CyanAccent = Color(0xFF00E5FF)
val EmeraldAccent = Color(0xFF10B981)
val IndigoAccent = Color(0xFF6366F1)
val AmberAccent = Color(0xFFF59E0B)
val CrimsonAccent = Color(0xFFEF4444)

private val AdminDarkColors = darkColorScheme(
    primary = CyanAccent,
    onPrimary = Color(0xFF042029),
    secondary = IndigoAccent,
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFF17223B),
    onSurfaceVariant = TextSecondary,
    outline = OutlineDark,
    error = CrimsonAccent
)

@Composable
fun NetScopeAdminTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AdminDarkColors,
        content = content
    )
}
