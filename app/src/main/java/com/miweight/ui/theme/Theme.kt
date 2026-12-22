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

internal class JournalColors(private val dark: Boolean) {
    val OnSelected = if (dark) Color(0xFF10281E) else Color.White
    val OnWarm = Color(0xFF10281E)
    val Hill = if (dark) Color(0xFF244437) else Color(0xFFD9E8D9)
    val Ridge = if (dark) Color(0xFF355942) else Color(0xFFB7D6BF)
    val Ink = if (dark) Color(0xFFF1F5EE) else Color(0xFF10281E)
    val Muted = if (dark) Color(0xFFBCCBC0) else Color(0xFF59665D)
    val Track = if (dark) Color(0xFF293E34) else Color(0xFFECEDE3)
    val Card = if (dark) Color(0xFF182720) else Color(0xFFFFFDF7)
    val Apricot = Color(0xFFFFA34D)
    val Night = Color(0xFF004432)
    val Mint = Color(0xFF9BE2B7)
    val Selected = if (dark) Color(0xFF9BE2B7) else Color(0xFF00633F)
    val Line = if (dark) Color(0xFF42574C) else Color(0xFFE1E0D4)
    val Thin = if (dark) Color(0xFF8FCCFF) else Color(0xFF3278AE)
    val Normal = if (dark) Color(0xFF7FDCB9) else Color(0xFF138669)
    val Over = if (dark) Color(0xFFFFC27C) else Color(0xFFCC730E)
    val Obese = if (dark) Color(0xFFFFB3BB) else Color(0xFFC23F53)
    val Down = if (dark) Color(0xFF89E3D7) else Color(0xFF007463)
    val Page = if (dark) Color(0xFF101B16) else Color(0xFFFFFAF1)

    fun bandColor(bmi: Double?): Color = bmi?.let { bandColor(BmiBand.fromBmi(it)) } ?: Thin

    internal fun bandColor(band: BmiBand): Color = when (band) {
        BmiBand.Underweight -> Thin
        BmiBand.Standard -> Normal
        BmiBand.Overweight -> Over
        BmiBand.Obesity -> Obese
        BmiBand.SevereObesity -> if (dark) Color(0xFFFF91AB) else Color(0xFF9F1239)
    }
}

internal val MiPalette = JournalColors(false)
private val DarkPalette = JournalColors(true)
private val LocalColors = androidx.compose.runtime.staticCompositionLocalOf { MiPalette }
internal val palette: JournalColors @Composable get() = LocalColors.current

@Composable
fun Modifier.washBackground(): Modifier = background(palette.Page)

@Composable
fun Modifier.floatCard(): Modifier = clip(RoundedCornerShape(20.dp)).background(palette.Card)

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

private val DarkColors = with(DarkPalette) {
    androidx.compose.material3.darkColorScheme(
        primary = Selected, onPrimary = OnSelected, primaryContainer = Track, onPrimaryContainer = Ink,
        secondary = Selected, onSecondary = OnSelected, secondaryContainer = Track, onSecondaryContainer = Ink,
        surfaceTint = Selected, background = Page, onBackground = Ink, surface = Card, onSurface = Ink,
        surfaceContainer = Card, surfaceContainerLow = Card, surfaceContainerHigh = Card,
        surfaceContainerHighest = Track, surfaceVariant = Track, onSurfaceVariant = Muted,
        outline = Muted, outlineVariant = Line, error = Obese,
    )
}

@Composable
fun MiWeightTheme(content: @Composable () -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    androidx.compose.runtime.CompositionLocalProvider(LocalColors provides if (dark) DarkPalette else MiPalette) {
        MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = AppTypography, content = content)
    }
}
