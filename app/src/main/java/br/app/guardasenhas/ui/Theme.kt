package br.app.guardasenhas.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF0F5C5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE6E3),
    onPrimaryContainer = Color(0xFF06302F),
    background = Color(0xFFFAF8F3),
    surface = Color(0xFFFAF8F3),
    surfaceContainerLow = Color(0xFFF1EEE6),
    surfaceContainerHigh = Color(0xFFE9E5DB),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FD0CB),
    onPrimary = Color(0xFF00312F),
    primaryContainer = Color(0xFF134846),
    onPrimaryContainer = Color(0xFFCFE6E3),
    background = Color(0xFF111615),
    surface = Color(0xFF111615),
    surfaceContainerLow = Color(0xFF1A201F),
    surfaceContainerHigh = Color(0xFF252C2B),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
