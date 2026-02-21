package com.yap.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import android.os.Build

// Android 16 Minimalist Fallback Palette (Deep Slate & Mint)
private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF00E676),      // Vivid Mint
    onPrimary = Color(0xFF00391C),
    primaryContainer = Color(0xFF00522C),
    onPrimaryContainer = Color(0xFFB9FFC9),
    secondary = Color(0xFFB4CCBB),
    onSecondary = Color(0xFF1F3524),
    surface = Color(0xFF0A0F0D),      // Deep Slate
    surfaceContainerHigh = Color(0xFF161D1A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

@Composable
fun YapTheme(
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            dynamicDarkColorScheme(context)
        }
        else -> DarkColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        content = content
    )
}
