package org.t1dy.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.t1dy.app.R

/** The color tokens of DESIGN.md. The band colors are separate from the accent (R-061). */
@Immutable
data class Palette(
    val background: Color,
    val band: Color,
    val foreground: Color,
    val muted: Color,
    val line: Color,
    val stripe: Color,
    val inRange: Color,
    val high: Color,
    val low: Color,
    val accent: Color = Color(0xFF10B981),
    val onAccent: Color = Color(0xFF04211A),
)

val DarkPalette =
    Palette(
        background = Color(0xFF0B100F),
        band = Color(0xFF17211D),
        foreground = Color(0xFFF1F6F3),
        muted = Color(0xFF9AAAA3),
        line = Color(0xFF2B3833),
        stripe = Color(0xFF35443D),
        inRange = Color(0xFF34D399),
        high = Color(0xFFF8BD45),
        low = Color(0xFFFF8F85),
    )

val LightPalette =
    Palette(
        background = Color(0xFFF8FBF9),
        band = Color(0xFFE6EEEA),
        foreground = Color(0xFF0D1613),
        muted = Color(0xFF4F5F58),
        line = Color(0xFFCBD7D1),
        stripe = Color(0xFFC3D0CA),
        inRange = Color(0xFF047857),
        high = Color(0xFFA85A00),
        low = Color(0xFFB3261E),
    )

val LocalPalette = staticCompositionLocalOf { DarkPalette }

private val Geist = FontFamily(Font(R.font.geist_regular), Font(R.font.geist_semibold, FontWeight.SemiBold))
val GeistMono = FontFamily(Font(R.font.geist_mono_regular), Font(R.font.geist_mono_medium, FontWeight.Medium))

/** The type tokens of DESIGN.md. */
object Type {
    val headline =
        TextStyle(
            fontFamily = Geist,
            fontWeight = FontWeight.SemiBold,
            fontSize = 46.sp,
            lineHeight = 50.sp,
            letterSpacing = (-0.035).em,
        )
    val status = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 32.sp)
    val body = TextStyle(fontFamily = Geist, fontSize = 18.sp, lineHeight = 24.sp)
    val strongBody = body.copy(fontWeight = FontWeight.SemiBold)
    val label = TextStyle(fontFamily = Geist, fontSize = 16.sp, lineHeight = 24.sp)
    val axis = TextStyle(fontFamily = GeistMono, fontSize = 15.sp)
    val now = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    val dialogTitle =
        TextStyle(
            fontFamily = Geist,
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            letterSpacing = (-0.02).em,
        )
}

@Composable
fun T1DyTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (dark) DarkPalette else LightPalette
    val base = if (dark) darkColorScheme() else lightColorScheme()
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(
            colorScheme =
                base.copy(
                    primary = palette.accent,
                    onPrimary = palette.onAccent,
                    background = palette.background,
                    onBackground = palette.foreground,
                    surface = palette.background,
                    onSurface = palette.foreground,
                    error = palette.low,
                ),
            content = content,
        )
    }
}
