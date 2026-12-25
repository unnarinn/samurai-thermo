package dev.samurai.thermo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One way to have it, the target for that, and what it looks like inside. */
class Way(val name: String, val goal: Int, val color: Color)

/** [usual] is the way you get when you don't go on to the list. */
class Food(val name: String, shape: String, val ways: List<Way>, val usual: Int = 0) {
    val icon = Look.solid(name, shape)
}

private val PINK = listOf(
    Way("Rare", 50, Color(0xFFB4283A)), Way("Medium rare", 55, Color(0xFFCC5062)), Way("Medium", 60, Color(0xFFDB8A8C)),
    Way("Medium well", 65, Color(0xFFC99C8A)), Way("Well done", 70, Color(0xFF94705B)),
)

/** What cooks aim for, not official advice. The shapes are from Material Design Icons (pictogrammers.com, Apache 2.0). */
val FOODS = listOf(
    Food("Beef", "M10.5,18A0.5,0.5 0 0,1 11,18.5A0.5,0.5 0 0,1 10.5,19A0.5,0.5 0 0,1 10,18.5A0.5,0.5 0 0,1 10.5,18M13.5,18A0.5,0.5 0 0,1 14,18.5A0.5,0.5 0 0,1 13.5,19A0.5,0.5 0 0,1 13,18.5A0.5,0.5 0 0,1 13.5,18M10,11A1,1 0 0,1 11,12A1,1 0 0,1 10,13A1,1 0 0,1 9,12A1,1 0 0,1 10,11M14,11A1,1 0 0,1 15,12A1,1 0 0,1 14,13A1,1 0 0,1 13,12A1,1 0 0,1 14,11M18,18C18,20.21 15.31,22 12,22C8.69,22 6,20.21 6,18C6,17.1 6.45,16.27 7.2,15.6C6.45,14.6 6,13.35 6,12L6.12,10.78C5.58,10.93 4.93,10.93 4.4,10.78C3.38,10.5 1.84,9.35 2.07,8.55C2.3,7.75 4.21,7.6 5.23,7.9C5.82,8.07 6.45,8.5 6.82,8.96L7.39,8.15C6.79,7.05 7,4 10,3L9.91,3.14V3.14C9.63,3.58 8.91,4.97 9.67,6.47C10.39,6.17 11.17,6 12,6C12.83,6 13.61,6.17 14.33,6.47C15.09,4.97 14.37,3.58 14.09,3.14L14,3C17,4 17.21,7.05 16.61,8.15L17.18,8.96C17.55,8.5 18.18,8.07 18.77,7.9C19.79,7.6 21.7,7.75 21.93,8.55C22.16,9.35 20.62,10.5 19.6,10.78C19.07,10.93 18.42,10.93 17.88,10.78L18,12C18,13.35 17.55,14.6 16.8,15.6C17.55,16.27 18,17.1 18,18M12,16C9.79,16 8,16.9 8,18C8,19.1 9.79,20 12,20C14.21,20 16,19.1 16,18C16,16.9 14.21,16 12,16M12,14C13.12,14 14.17,14.21 15.07,14.56C15.65,13.87 16,13 16,12A4,4 0 0,0 12,8A4,4 0 0,0 8,12C8,13 8.35,13.87 8.93,14.56C9.83,14.21 10.88,14 12,14M14.09,3.14V3.14Z", PINK + Way("Brisket", 93, Color(0xFF5E4032)), usual = 1),
    Food("Lamb", "M20,8.5A2.5,2.5 0 0,1 17.5,11C16.42,11 15.5,10.31 15.16,9.36C14.72,9.75 14.14,10 13.5,10C12.94,10 12.42,9.81 12,9.5C11.58,9.81 11.07,10 10.5,10C9.86,10 9.28,9.75 8.84,9.36C8.5,10.31 7.58,11 6.5,11A2.5,2.5 0 0,1 4,8.5C4,7.26 4.91,6.23 6.1,6.04C6.04,5.87 6,5.69 6,5.5A1.5,1.5 0 0,1 7.5,4C7.7,4 7.89,4.04 8.06,4.11C8.23,3.47 8.81,3 9.5,3C9.75,3 10,3.07 10.18,3.17C10.5,2.5 11.19,2 12,2C12.81,2 13.5,2.5 13.82,3.17C14,3.07 14.25,3 14.5,3C15.19,3 15.77,3.47 15.94,4.11C16.11,4.04 16.3,4 16.5,4A1.5,1.5 0 0,1 18,5.5C18,5.69 17.96,5.87 17.9,6.04C19.09,6.23 20,7.26 20,8.5M10,12A1,1 0 0,0 9,13A1,1 0 0,0 10,14A1,1 0 0,0 11,13A1,1 0 0,0 10,12M14,12A1,1 0 0,0 13,13A1,1 0 0,0 14,14A1,1 0 0,0 15,13A1,1 0 0,0 14,12M20.23,10.66C19.59,11.47 18.61,12 17.5,12C17.05,12 16.62,11.9 16.21,11.73C16.2,14.28 15.83,17.36 14.45,18.95C13.93,19.54 13.3,19.86 12.5,19.96V18H11.5V19.96C10.7,19.86 10.07,19.55 9.55,18.95C8.16,17.35 7.79,14.29 7.78,11.74C7.38,11.9 6.95,12 6.5,12C5.39,12 4.41,11.47 3.77,10.66C2.88,11.55 2,12 2,12C2,12 3,14 5,14C5.36,14 5.64,13.96 5.88,13.91C6.22,17.73 7.58,22 12,22C16.42,22 17.78,17.73 18.12,13.91C18.36,13.96 18.64,14 19,14C21,14 22,12 22,12C22,12 21.12,11.55 20.23,10.66Z", PINK + Way("Pulled", 90, Color(0xFF5E4032)), usual = 1),
    Food("Pork", "M9.5,9A1.5,1.5 0 0,0 8,10.5A1.5,1.5 0 0,0 9.5,12A1.5,1.5 0 0,0 11,10.5A1.5,1.5 0 0,0 9.5,9M14.5,9A1.5,1.5 0 0,0 13,10.5A1.5,1.5 0 0,0 14.5,12A1.5,1.5 0 0,0 16,10.5A1.5,1.5 0 0,0 14.5,9M12,4L12.68,4.03C13.62,3.24 14.82,2.59 15.72,2.35C17.59,1.85 20.88,2.23 21.31,3.83C21.62,5 20.6,6.45 19.03,7.38C20.26,8.92 21,10.87 21,13A9,9 0 0,1 12,22A9,9 0 0,1 3,13C3,10.87 3.74,8.92 4.97,7.38C3.4,6.45 2.38,5 2.69,3.83C3.12,2.23 6.41,1.85 8.28,2.35C9.18,2.59 10.38,3.24 11.32,4.03L12,4M10,16A1,1 0 0,1 11,17A1,1 0 0,1 10,18A1,1 0 0,1 9,17A1,1 0 0,1 10,16M14,16A1,1 0 0,1 15,17A1,1 0 0,1 14,18A1,1 0 0,1 13,17A1,1 0 0,1 14,16M12,13C9.24,13 7,15.34 7,17C7,18.66 9.24,20 12,20C14.76,20 17,18.66 17,17C17,15.34 14.76,13 12,13M7.76,4.28C7.31,4.16 4.59,4.35 4.59,4.35C4.59,4.35 6.8,6.1 7.24,6.22C7.69,6.34 9.77,6.43 9.91,5.9C10.06,5.36 8.2,4.4 7.76,4.28M16.24,4.28C15.8,4.4 13.94,5.36 14.09,5.9C14.23,6.43 16.31,6.34 16.76,6.22C17.2,6.1 19.41,4.35 19.41,4.35C19.41,4.35 16.69,4.16 16.24,4.28Z", listOf(Way("Juicy", 63, Color(0xFFEDB9AE)), Way("Well done", 70, Color(0xFFD6B79E)), Way("Pulled", 93, Color(0xFF8A5A42)))),
    Food("Chicken", "M20.16 12.73C22.93 9.96 22.57 5.26 19.09 3C17.08 1.67 14.39 1.66 12.36 2.97C10.6 4.1 9.63 5.86 9.46 7.68C9.33 9 8.83 10.23 7.91 11.15L7.88 11.18C6.72 12.34 6.72 14.11 7.81 15.19L8.8 16.18C9.89 17.27 11.66 17.27 12.75 16.18C13.72 15.21 15 14.68 16.39 14.53C17.76 14.38 19.1 13.78 20.16 12.73M6.26 19.86C6.53 20.42 6.44 21.1 5.97 21.56C5.39 22.15 4.44 22.15 3.85 21.56C3.58 21.29 3.44 20.94 3.42 20.58C3.06 20.56 2.71 20.42 2.44 20.15C1.85 19.56 1.85 18.61 2.44 18.03C2.9 17.57 3.59 17.47 4.14 17.74L6.62 15.31C6.76 15.5 6.92 15.72 7.1 15.9L8.09 16.89C8.3 17.09 8.5 17.26 8.76 17.41L6.26 19.86Z", listOf(Way("", 75, Color.Unspecified))),
    Food("Fish", "M12,20L12.76,17C9.5,16.79 6.59,15.4 5.75,13.58C5.66,14.06 5.53,14.5 5.33,14.83C4.67,16 3.33,16 2,16C3.1,16 3.5,14.43 3.5,12.5C3.5,10.57 3.1,9 2,9C3.33,9 4.67,9 5.33,10.17C5.53,10.5 5.66,10.94 5.75,11.42C6.4,10 8.32,8.85 10.66,8.32L9,5C11,5 13,5 14.33,5.67C15.46,6.23 16.11,7.27 16.69,8.38C19.61,9.08 22,10.66 22,12.5C22,14.38 19.5,16 16.5,16.66C15.67,17.76 14.86,18.78 14.17,19.33C13.33,20 12.67,20 12,20M17,11A1,1 0 0,0 16,12A1,1 0 0,0 17,13A1,1 0 0,0 18,12A1,1 0 0,0 17,11Z", listOf(Way("Salmon", 52, Color(0xFFF08C6C)), Way("White fish", 60, Color(0xFFF3E8D8)))),
    Food("Mince", "M22 13C22 14.11 21.11 15 20 15H4C2.9 15 2 14.11 2 13S2.9 11 4 11H13L15.5 13L18 11H20C21.11 11 22 11.9 22 13M12 3C3 3 3 9 3 9H21C21 9 21 3 12 3M3 18C3 19.66 4.34 21 6 21H18C19.66 21 21 19.66 21 18V17H3V18Z", listOf(Way("", 75, Color.Unspecified))),
)

private const val WHEEL = 8f        // dp: above this the finger is still on the wheel
private const val LEAST = 24f       // dp: a list any tighter is no use

/** While the target is held: what the finger is on. Nothing is set until it lets go. */
class Picker {
    var held by mutableStateOf(false)
    var goal by mutableStateOf<Double?>(null)
    var food by mutableStateOf<Food?>(null)
        private set
    private var way by mutableIntStateOf(0)
    var away by mutableStateOf(false)       // it has been down here, so the wheel is over: back up means never mind
        private set
    val picked get() = food?.ways?.get(way)
    val words get() = food?.let { it.name + if (picked!!.name.isEmpty()) "" else ", ${picked!!.name.lowercase()}" }

    var icons = 0f; var step = 0f       // the height of the icons, and of one line in the list, in pixels
    var place: LayoutCoordinates? = null

    /** The finger is at [p], in pixels from the corner of the icons. False: it's on the wheel, not down here. */
    fun point(p: Offset, wide: Float, wheel: Float): Boolean {
        val before = food
        if (p.y < wheel || step == 0f) food = null
        else if (p.y < icons || before == null) {
            food = FOODS[(p.x / wide * FOODS.size).toInt().coerceIn(FOODS.indices)]
            if (food != before || p.y < icons) way = food!!.usual
        } else way = ((p.y - icons) / step).toInt().coerceIn(before.ways.indices)
        if (food != null) away = true
        return food != null
    }

    fun point(from: LayoutCoordinates, p: Offset, density: Float): Boolean {
        val to = place?.takeIf { it.isAttached && from.isAttached } ?: return false
        return point(to.localPositionOf(from, p), to.size.width.toFloat(), WHEEL * density)
    }

    fun start() { held = true; goal = null; food = null; away = false }
    fun end() { held = false; goal = null; food = null }
}

/** Comes up under the target while it's held: the animals, and under the one the finger is on, the ways to have it. */
@Composable
fun Foods(picker: Picker) = BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { picker.place = it }.clearAndSetSemantics {}) {
    val icons = if (maxHeight < 330.dp) 84.dp else 104.dp
    val step = ((maxHeight - icons) / FOODS.maxOf { it.ways.size }).coerceAtMost(44.dp)
    val density = LocalDensity.current
    val fits = step.value >= LEAST
    picker.icons = with(density) { icons.toPx() }
    picker.step = if (fits) with(density) { step.toPx() } else 0f
    if (!fits) return@BoxWithConstraints
    val food = picker.food
    val tall = minOf(16.5f * density.fontScale, step.value * .5f).dp      // big text must still fit the line
    val letters = with(density) { tall.toSp() }
    Column {
        Row(Modifier.fillMaxWidth().height(icons), verticalAlignment = Alignment.CenterVertically) {
            for (f in FOODS) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val on = f === food
                Box(Modifier.size(50.dp).background(if (on) Look.goal else Color.Transparent, CircleShape), Alignment.Center) {
                    Image(f.icon, null, Modifier.size(30.dp), colorFilter = ColorFilter.tint(if (on) Look.page else Look.ink))
                }
                Words(f.name, size = with(density) { minOf(12.5f * fontScale, 14f).dp.toSp() }, color = if (on) Look.ink else Look.dim, weight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
        if (food != null && food.ways.size > 1) for (w in food.ways) {
            val on = w === picker.picked
            Row(Modifier.fillMaxWidth().height(step).clip(CircleShape).background(if (on) Look.goal else Color.Transparent), Arrangement.Center, Alignment.CenterVertically) {
                val weight = if (on) FontWeight.SemiBold else FontWeight.Medium
                Canvas(Modifier.size(minOf(26.dp, step * .7f))) {
                    val rim = size.width * .1f
                    drawCircle(w.color, size.width / 2 - rim / 2)
                    drawCircle(Color(0xFF7A5340), size.width / 2 - rim / 2, style = Stroke(rim))
                }
                Words(w.name, Modifier.padding(start = 12.dp).width(tall * 7), size = letters, color = if (on) Look.page else Look.ink, weight = weight, align = TextAlign.Start)
                Words("${w.goal}°", Modifier.width(tall * 2.7f), size = letters, color = if (on) Look.page else Look.dim, weight = weight, align = TextAlign.End)
            }
        }
    }
}
