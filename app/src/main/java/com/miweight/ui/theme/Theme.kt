package com.miweight.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miweight.protocol.BmiBand

object MiPalette {
    val Ink = Color(0xFF1B2A4A)
    val Muted = Color(0xFF6E7C93)
    val Track = Color(0xFFDCE8F8)
    val Card = Color.White
    val Selected = Color(0xFF3B82F6)
    val Line = Color(0xFFD7E3F2)
    val Grid = Color(0xFFE3EDF8)
    val ChartLine = Color(0xFF3B82F6)
    val Thin = Color(0xFF3B82F6)
    val Normal = Color(0xFF22C55E)
    val Over = Color(0xFFF5A524)
    val Obese = Color(0xFFFF5D73)
    val Down = Color(0xFF16A34A)
    val PageTop = Color(0xFFD7E8FF)
    val PageMid = Color(0xFFF5F9FF)
    val PageBottom = Color(0xFFFFF4E8)
    val Page = Color(0xFFEAF3FF)

    fun bandColor(bmi: Double?): Color = bmi?.let { bandColor(BmiBand.fromBmi(it)) } ?: Thin

    internal fun bandColor(band: BmiBand): Color = when (band) {
        BmiBand.Underweight -> Thin
        BmiBand.Standard -> Normal
        BmiBand.Overweight -> Over
        BmiBand.Obesity -> Obese
        BmiBand.SevereObesity -> Color(0xFF9F1239)
    }
}

fun Modifier.washBackground(): Modifier = background(
    Brush.verticalGradient(listOf(MiPalette.PageTop, MiPalette.PageMid, MiPalette.PageBottom)),
)

fun Modifier.floatCard(): Modifier = this
    .shadow(12.dp, RoundedCornerShape(28.dp), ambientColor = Color(0x223B82F6), spotColor = Color(0x143B82F6))
    .clip(RoundedCornerShape(28.dp))
    .background(MiPalette.Card)

private val LightColors = lightColorScheme(
    primary = MiPalette.Selected,
    onPrimary = Color.White,
    background = MiPalette.Page,
    onBackground = MiPalette.Ink,
    surface = MiPalette.Card,
    onSurface = MiPalette.Ink,
    surfaceVariant = MiPalette.Track,
    onSurfaceVariant = MiPalette.Muted,
    outline = MiPalette.Line,
    outlineVariant = MiPalette.Line,
    error = MiPalette.Obese,
)

private val AppTypography = Typography(
    displayLarge = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium),
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun MiWeightTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = AppTypography,
        content = content,
    )
}
