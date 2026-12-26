package dev.samurai.thermo

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class Palette(
    val page: Color, val surface: Color, val ink: Color, val dim: Color,
    val meat: Color, val ambient: Color, val goal: Color,
    val done: Color, val warn: Color, val bad: Color,
    val off: Color, val grid: Color, val axis: Color,
)

private val Day = Palette(
    page = Color(0xFFEFEFEC), surface = Color(0xFFF9F9F7), ink = Color(0xFF262725), dim = Color(0xFF5A5B57),
    meat = Color(0xFFC14A2C), ambient = Color(0xFF4D7C70), goal = Color(0xFF8E3420),
    done = Color(0xFF2A6A31), warn = Color(0xFF7D5200), bad = Color(0xFFB3201A),
    off = Color(0xFFD7D7D2), grid = Color(0xFFE0E0DC), axis = Color(0xFFB9B9B3),
)
private val Night = Palette(
    page = Color(0xFF1C1C1B), surface = Color(0xFF252624), ink = Color(0xFFE7E7E1), dim = Color(0xFFA7A8A2),
    meat = Color(0xFFC86649), ambient = Color(0xFF95A899), goal = Color(0xFFDDA890),
    done = Color(0xFF7DB37F), warn = Color(0xFFD9B36A), bad = Color(0xFFE0564A),
    off = Color(0xFF383A37), grid = Color(0xFF333532), axis = Color(0xFF50534E),
)

/** Brick is the meat, sage the air, the darker or paler brick the target. Green means done. */
object Look {
    /** Set before the screen is drawn. Android starts the screen again when the phone switches between light and dark. */
    var night = true
    private val now get() = if (night) Night else Day

    val page get() = now.page
    val surface get() = now.surface
    val ink get() = now.ink
    val dim get() = now.dim
    /** For numbers that are no longer live. */
    val old get() = dim.copy(alpha = if (night) .65f else .8f)
    val meat get() = now.meat
    val ambient get() = now.ambient
    val goal get() = now.goal
    val done get() = now.done
    val warn get() = now.warn
    val bad get() = now.bad
    val off get() = now.off
    val grid get() = now.grid
    val axis get() = now.axis

    val type = TextStyle(fontFamily = FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold).map {
        Font(R.font.albert_sans, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    }))

    private const val BELL_SHAPE = "M6 10a6 6 0 0 1 12 0c0 5 2 6.5 2 6.5H4S6 15 6 10M10 20a2.2 2.2 0 0 0 4 0"
    val bell = icon("bell", BELL_SHAPE)
    val bellOff = icon("bellOff", "$BELL_SHAPE M4 3l16 18")
    val cross = icon("cross", "M7 7l10 10M17 7l-10 10")
    val minus = icon("minus", "M6 12h12")
    val plus = icon("plus", "M6 12h12M12 6v12")
    val back = icon("back", "M14.5 5l-7 7 7 7")
    val handle = icon("handle", "M5 9.5h14M5 14.5h14")
    val trash = icon("trash", "M10 11v6M14 11v6M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6M3 6h18M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2")      // from Lucide, see resources/licenses
    val gear = icon("gear", "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0")      // from Lucide, see resources/licenses

    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(path).toNodes(),
        stroke = SolidColor(Color.White), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

    fun solid(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.White)).build()
}

@Composable
fun Words(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 14.sp,
    color: Color = Look.dim,
    weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Center,
    tight: Boolean = false,
    lines: Int = Int.MAX_VALUE,
) = BasicText(text, modifier, maxLines = lines, overflow = TextOverflow.Ellipsis, style = Look.type.copy(
    color = color, fontSize = size, fontWeight = weight, textAlign = align,
    lineHeight = size * if (tight) 1.12f else 1.35f, letterSpacing = if (tight) size * -.02f else TextUnit.Unspecified,
))
