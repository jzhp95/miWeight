package com.miweight.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miweight.protocol.BmiBand

object MiPalette {
    val Ink = Color(0xFF10281E)
    val Muted = Color(0xFF59665D)
    val Track = Color(0xFFECEDE3)
    val Card = Color(0xFFFFFDF7)
    val Apricot = Color(0xFFFFA34D)
    val Night = Color(0xFF004432)
    val Mint = Color(0xFF9BE2B7)
    val Selected = Color(0xFF00633F)
    val Line = Color(0xFFE1E0D4)
    val Thin = Color(0xFF3278AE)
    val Normal = Color(0xFF138669)
    val Over = Color(0xFFCC730E)
    val Obese = Color(0xFFC23F53)
    val Down = Color(0xFF007463)
    val Page = Color(0xFFFFFAF1)

    fun bandColor(bmi: Double?): Color = bmi?.let { bandColor(BmiBand.fromBmi(it)) } ?: Thin

    internal fun bandColor(band: BmiBand): Color = when (band) {
        BmiBand.Underweight -> Thin
        BmiBand.Standard -> Normal
        BmiBand.Overweight -> Over
        BmiBand.Obesity -> Obese
        BmiBand.SevereObesity -> Color(0xFF9F1239)
    }
}

fun Modifier.washBackground(): Modifier = background(MiPalette.Page)

fun Modifier.floatCard(): Modifier = clip(RoundedCornerShape(20.dp)).background(MiPalette.Card)

private val LightColors = lightColorScheme(
    primary = MiPalette.Selected,
    onPrimary = Color.White,
    primaryContainer = MiPalette.Track,
    onPrimaryContainer = MiPalette.Ink,
    secondary = MiPalette.Selected,
    secondaryContainer = MiPalette.Track,
    onSecondaryContainer = MiPalette.Ink,
    surfaceTint = MiPalette.Selected,
    surfaceContainer = MiPalette.Page,
    surfaceContainerHigh = MiPalette.Page,
    surfaceContainerHighest = MiPalette.Track,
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
    headlineMedium = TextStyle(fontSize = 23.sp, fontWeight = FontWeight.Bold),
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
