package id.rekamlayar.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFFF4512B)

class Pal(
    val bg: Color, val card: Color, val fg: Color, val mut: Color,
    val line: Color, val gray: Color, val sheet: Color,
)

private val LightPal = Pal(
    Color(0xFFF8F6F5), Color.White, Color(0xFF17130F), Color(0xFF8B8480),
    Color(0xFFEBE5E2), Color(0xFFEFEBE9), Color(0xFFFFFAF7),
)
private val DarkPal = Pal(
    Color(0xFF151211), Color(0xFF211D1C), Color(0xFFF5EFEC), Color(0xFFA39B97),
    Color(0xFF332E2C), Color(0xFF2B2726), Color(0xFF1F1B1A),
)

val LocalPal = staticCompositionLocalOf { LightPal }

val pal: Pal
    @Composable get() = LocalPal.current

@Composable
fun RekamTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val p = if (dark) DarkPal else LightPal
    val scheme = if (dark) {
        darkColorScheme(
            primary = Accent, background = p.bg, surface = p.card,
            onSurface = p.fg, onBackground = p.fg, surfaceVariant = p.gray, outline = p.line,
        )
    } else {
        lightColorScheme(
            primary = Accent, background = p.bg, surface = p.card,
            onSurface = p.fg, onBackground = p.fg, surfaceVariant = p.gray, outline = p.line,
        )
    }
    CompositionLocalProvider(LocalPal provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
