package vn.ancarauto.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.ancarauto.app.Config
import vn.ancarauto.app.R
import vn.ancarauto.app.Store

private val Roboto = FontFamily(Font(R.font.roboto_regular), Font(R.font.roboto_medium, FontWeight.Medium), Font(R.font.roboto_bold, FontWeight.Bold))
private val Inter = FontFamily(Font(R.font.inter_regular), Font(R.font.inter_medium, FontWeight.Medium), Font(R.font.inter_bold, FontWeight.Bold))

/** Màu chữ nhấn trên nền: đậm hơn màu chính để đọc được. */
val LocalAccent = staticCompositionLocalOf { Color(0xFFA84300) }
val LocalRadius = staticCompositionLocalOf { 20 }

private fun mix(a: Color, b: Color, k: Float): Color =
    Color(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k)

private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance(); val y = b.luminance()
    return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
}

/** Từ một màu chính ra cả bảng màu. admin.js (hàm palette) dùng cùng công thức cho màn xem trước. */
class Palette(val seed: Color, val dark: Boolean) {
    private val ink = mix(seed, Color.Black, .83f)
    private val base = if (dark) Color(0xFF14110F) else Color.White
    val bg = mix(base, seed, if (dark) .03f else .035f)
    val box = mix(base, seed, if (dark) .13f else .12f)
    val fg = if (dark) Color(0xFFF1E6DF) else Color(0xFF221A15)
    val fg2 = if (dark) Color(0xFFD5C6BC) else Color(0xFF52443B)
    val p = if (dark) mix(seed, Color.White, .38f) else seed
    val onP = if (contrast(ink, p) >= contrast(Color.White, p)) ink else Color.White
    val pc = if (dark) mix(seed, Color.Black, .58f) else mix(seed, Color.White, .7f)
    val onPc = if (dark) Color.White else ink
    val accent: Color = run {
        var t = p; var i = 0
        while (i++ < 20 && contrast(t, bg) < 4.8f) t = mix(t, if (dark) Color.White else Color.Black, .1f)
        t
    }

    fun scheme() = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p, onPrimary = onP, primaryContainer = pc, onPrimaryContainer = onPc,
        secondary = accent, onSecondary = bg, secondaryContainer = pc, onSecondaryContainer = onPc,
        background = bg, onBackground = fg, surface = bg, onSurface = fg, surfaceVariant = box, onSurfaceVariant = fg2,
        surfaceContainerLowest = bg, surfaceContainerLow = mix(bg, box, .5f), surfaceContainer = mix(bg, box, .7f),
        surfaceContainerHigh = box, surfaceContainerHighest = box, surfaceTint = Color.Transparent,
        outline = if (dark) Color(0xFF9E8D82) else Color(0xFF85746A), outlineVariant = mix(bg, fg, .15f),
        error = if (dark) Color(0xFFFFB4AB) else Color(0xFFBA1A1A),
    )
}

private fun typography(f: FontFamily): Typography {
    val d = Typography()
    fun TextStyle.f(w: FontWeight? = null) = copy(fontFamily = f, fontWeight = w ?: fontWeight, letterSpacing = 0.sp)
    return Typography(
        d.displayLarge.f(), d.displayMedium.f(), d.displaySmall.f(), d.headlineLarge.f(FontWeight.Medium), d.headlineMedium.f(FontWeight.Medium), d.headlineSmall.f(FontWeight.Medium),
        d.titleLarge.f(FontWeight.Medium), d.titleMedium.f(FontWeight.Medium).copy(fontSize = 18.sp), d.titleSmall.f(FontWeight.Medium),
        d.bodyLarge.f(), d.bodyMedium.f(), d.bodySmall.f(), d.labelLarge.f(FontWeight.Medium), d.labelMedium.f(FontWeight.Medium), d.labelSmall.f(FontWeight.Medium),
    )
}

/** Người dùng chọn trong Cài đặt thì theo người dùng, không thì theo trang admin. */
@Composable
fun isDark(cfg: Config = Store.config): Boolean = when (Store.str("theme", cfg.dark)) {
    "dark" -> true
    "light" -> false
    else -> isSystemInDarkTheme()
}

@Composable
fun AppTheme(dark: Boolean = isDark(), content: @Composable () -> Unit) {
    val cfg = Store.config
    val font = Store.str("font", cfg.font)
    val pal = remember(cfg.seed, dark) { Palette(Color(android.graphics.Color.parseColor(cfg.seed)), dark) }
    val type = remember(font) { typography(if (font == "inter") Inter else Roboto) }
    val r = cfg.radius
    CompositionLocalProvider(LocalAccent provides pal.accent, LocalRadius provides r) {
        MaterialTheme(
            colorScheme = remember(pal) { pal.scheme() }, typography = type,
            shapes = Shapes(RoundedCornerShape((r * .4f).dp), RoundedCornerShape((r * .6f).dp), RoundedCornerShape((r * .8f).dp), RoundedCornerShape(r.dp), RoundedCornerShape((r + 8).dp)),
            content = content,
        )
    }
}
