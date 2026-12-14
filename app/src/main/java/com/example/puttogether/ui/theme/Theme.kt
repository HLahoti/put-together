package com.example.puttogether.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.TableStyle

private val Scheme = darkColorScheme(
    primary = AppConfig.Palette.Accent,
    onPrimary = AppConfig.Palette.OnAccent,
    secondary = AppConfig.Palette.Accent,
    background = Color(0xFF101317),
    surface = Color(0xFF1A1E24),
    surfaceContainerHigh = Color(0xFF22272E),
    onBackground = AppConfig.Palette.OnGlass,
    onSurface = AppConfig.Palette.OnGlass,
    onSurfaceVariant = AppConfig.Palette.OnGlassDim,
)

/** Light, airy type: the photo should be the loudest thing on screen. */
private val Type = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Light, letterSpacing = 0.2.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp),
)

@Composable
fun PutTogetherTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, content = content)
}

/** Inner and outer colours of a table's soft radial gradient. */
fun TableStyle.colors(): Pair<Color, Color> = when (this) {
    TableStyle.DUSK -> Color(0xFF2A3038) to Color(0xFF101317)
    TableStyle.FELT -> Color(0xFF24443A) to Color(0xFF0B1714)
    TableStyle.SLATE -> Color(0xFF34404F) to Color(0xFF12171E)
    TableStyle.SAND -> Color(0xFFE6DFD2) to Color(0xFFBFB5A4)
}

/** The calm backdrop behind every screen. */
@Composable
fun TableBackground(style: TableStyle, modifier: Modifier = Modifier) {
    val (inner, outer) = style.colors()
    Box(
        modifier.background(
            Brush.radialGradient(
                colors = listOf(inner, outer),
                center = Offset.Unspecified,
                radius = 2200f,
            ),
        ),
    )
}
