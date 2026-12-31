package com.securevpn.client.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgPrimary = Color(0xFF0A0F1E)
val BgSurface = Color(0xFF131B2E)
val BgSurfaceElevated = Color(0xFF1B2540)
val AccentCyan = Color(0xFF22D3EE)
val AccentEmerald = Color(0xFF10B981)
val StatusYellow = Color(0xFFF59E0B)
val StatusRed = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val BorderSubtle = Color(0xFF253252)

private val SecureVpnDarkColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = Color(0xFF06202A),
    secondary = AccentEmerald,
    onSecondary = Color(0xFF042218),
    background = BgPrimary,
    onBackground = TextPrimary,
    surface = BgSurface,
    onSurface = TextPrimary,
    surfaceVariant = BgSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    error = StatusRed,
    onError = Color.White,
    outline = BorderSubtle
)

@Composable
fun SecureVpnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SecureVpnDarkColorScheme,
        content = content
    )
}
