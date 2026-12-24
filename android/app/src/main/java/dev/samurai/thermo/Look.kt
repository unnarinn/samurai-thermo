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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Blue is the meat, orange the air, steel the target. Green means done. */
object Look {
    val page = Color(0xFF121315)
    val surface = Color(0xFF1A1B1E)
    val ink = Color(0xFFE6E3DE)
    val dim = Color(0xFF9B9CA1)
    val meat = Color(0xFF338CED)
    val ambient = Color(0xFFE76624)
    val goal = Color(0xFFA9BCCF)
    val done = Color(0xFF2FB457)
    val warn = Color(0xFFD9A441)
    val bad = Color(0xFFDC3C3D)
    val off = Color(0xFF34353A)
    val grid = Color(0xFF2B2C30)
    val axis = Color(0xFF47484D)
    val line = Color(0x14FFFFFF)

    private const val BELL_SHAPE = "M6 10a6 6 0 0 1 12 0c0 5 2 6.5 2 6.5H4S6 15 6 10M10 20a2.2 2.2 0 0 0 4 0"
    val bell = icon("bell", BELL_SHAPE)
    val bellOff = icon("bellOff", "$BELL_SHAPE M4 3l16 18")
    val cross = icon("cross", "M7 7l10 10M17 7l-10 10")
    val minus = icon("minus", "M6 12h12")
    val plus = icon("plus", "M6 12h12M12 6v12")

    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(path).toNodes(),
        stroke = SolidColor(Color.White), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()
}

@Composable
fun Words(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 14.sp,
    color: Color = Look.dim,
    weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Center,
) = BasicText(text, modifier, TextStyle(color = color, fontSize = size, fontWeight = weight, textAlign = align, lineHeight = size * 1.35f))
