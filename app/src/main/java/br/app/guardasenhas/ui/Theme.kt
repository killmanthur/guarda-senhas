package br.app.guardasenhas.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Green = Color(0xFF53C556)
private val GreenDark = Color(0xFF18291A)
private val Background = Color(0xFF1F1F1F)
private val Tile = Color(0xFF2A2A2A)
private val Line = Color(0xFF363636)
private val TextColor = Color(0xFFEFEFEF)
private val Muted = Color(0xFF9C9C9C)
private val Red = Color(0xFFF49090)

/** O app é sempre escuro. Verde para agir, âmbar (tertiary) para avisar, vermelho para apagar. */
private val Colors = darkColorScheme(
    primary = Green,
    onPrimary = GreenDark,
    primaryContainer = GreenDark,
    onPrimaryContainer = Green,
    tertiary = Color(0xFFE49C06),
    tertiaryContainer = Color(0xFF2B2519),
    onTertiaryContainer = Color(0xFFE49C06),
    error = Red,
    onError = Color(0xFF402020),
    errorContainer = Color(0xFF402020),
    onErrorContainer = Red,
    background = Background,
    onBackground = TextColor,
    surface = Background,
    onSurface = TextColor,
    onSurfaceVariant = Muted,
    surfaceContainerLow = Background,
    surfaceContainer = Color(0xFF252525),
    surfaceContainerHigh = Tile,
    surfaceContainerHighest = Tile,
    outline = Line,
    outlineVariant = Line,
)

/** extraSmall é o canto dos campos de texto. */
private val Corners = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
)

private val Type = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(Colors, shapes = Corners, typography = Type, content = content)
