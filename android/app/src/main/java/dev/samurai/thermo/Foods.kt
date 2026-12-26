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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One way to have it, and the target for that. Without a [color] of its own it gets the one the food has at that temperature. */
data class Way(val name: String, val goal: Double, val color: Int? = null)

/** [usual] is the way you get when you don't go on to the list. */
data class Food(val name: String, val icon: String, val ways: List<Way>, val usual: Int = 0) {
    val symbol get() = SYMBOLS[icon] ?: SYMBOLS.getValue("steak")
    val title get() = name.ifBlank { symbol.name }

    /** From less to more done. */
    fun sorted(): Food = ways.sortedBy { it.goal }.let { copy(ways = it, usual = maxOf(0, it.indexOf(ways.getOrNull(usual)))) }
}

/** [inside]: what the food looks like inside at some temperatures. */
class Symbol(val name: String, shape: String, private val inside: List<Pair<Int, Long>>) {
    val image by lazy { Look.solid(name, shape) }
    fun color(goal: Double): Color {
        val (low, from) = inside.lastOrNull { it.first <= goal } ?: inside.first()
        val (high, to) = inside.firstOrNull { it.first > goal } ?: inside.last()
        return lerp(Color(from), Color(to), if (high <= low) 0f else ((goal - low) / (high - low)).toFloat().coerceIn(0f, 1f))
    }
}

private val RED = listOf(50 to 0xFFB4283A, 55 to 0xFFCC5062, 60 to 0xFFDB8A8C, 65 to 0xFFC99C8A, 70 to 0xFF94705B, 90 to 0xFF5E4032)
private val PALE = listOf(55 to 0xFFE8A09A, 63 to 0xFFEDB9AE, 70 to 0xFFD6B79E, 78 to 0xFFC9A483, 93 to 0xFF8A5A42)
private val FISH = listOf(44 to 0xFFEC6F50, 52 to 0xFFF08C6C, 60 to 0xFFF3E8D8, 75 to 0xFFDCC7A6)
private val GOLD = listOf(60 to 0xFFF6DC8C, 75 to 0xFFEFC468, 90 to 0xFFD79C52, 98 to 0xFFB87A3E)

/** The shapes are from Material Design Icons (pictogrammers.com). Their licence is in resources/licenses. */
val SYMBOLS = linkedMapOf(
    "cow" to Symbol("Beef", "M10.5,18A0.5,0.5 0 0,1 11,18.5A0.5,0.5 0 0,1 10.5,19A0.5,0.5 0 0,1 10,18.5A0.5,0.5 0 0,1 10.5,18M13.5,18A0.5,0.5 0 0,1 14,18.5A0.5,0.5 0 0,1 13.5,19A0.5,0.5 0 0,1 13,18.5A0.5,0.5 0 0,1 13.5,18M10,11A1,1 0 0,1 11,12A1,1 0 0,1 10,13A1,1 0 0,1 9,12A1,1 0 0,1 10,11M14,11A1,1 0 0,1 15,12A1,1 0 0,1 14,13A1,1 0 0,1 13,12A1,1 0 0,1 14,11M18,18C18,20.21 15.31,22 12,22C8.69,22 6,20.21 6,18C6,17.1 6.45,16.27 7.2,15.6C6.45,14.6 6,13.35 6,12L6.12,10.78C5.58,10.93 4.93,10.93 4.4,10.78C3.38,10.5 1.84,9.35 2.07,8.55C2.3,7.75 4.21,7.6 5.23,7.9C5.82,8.07 6.45,8.5 6.82,8.96L7.39,8.15C6.79,7.05 7,4 10,3L9.91,3.14V3.14C9.63,3.58 8.91,4.97 9.67,6.47C10.39,6.17 11.17,6 12,6C12.83,6 13.61,6.17 14.33,6.47C15.09,4.97 14.37,3.58 14.09,3.14L14,3C17,4 17.21,7.05 16.61,8.15L17.18,8.96C17.55,8.5 18.18,8.07 18.77,7.9C19.79,7.6 21.7,7.75 21.93,8.55C22.16,9.35 20.62,10.5 19.6,10.78C19.07,10.93 18.42,10.93 17.88,10.78L18,12C18,13.35 17.55,14.6 16.8,15.6C17.55,16.27 18,17.1 18,18M12,16C9.79,16 8,16.9 8,18C8,19.1 9.79,20 12,20C14.21,20 16,19.1 16,18C16,16.9 14.21,16 12,16M12,14C13.12,14 14.17,14.21 15.07,14.56C15.65,13.87 16,13 16,12A4,4 0 0,0 12,8A4,4 0 0,0 8,12C8,13 8.35,13.87 8.93,14.56C9.83,14.21 10.88,14 12,14M14.09,3.14V3.14Z", RED),
    "sheep" to Symbol("Lamb", "M20,8.5A2.5,2.5 0 0,1 17.5,11C16.42,11 15.5,10.31 15.16,9.36C14.72,9.75 14.14,10 13.5,10C12.94,10 12.42,9.81 12,9.5C11.58,9.81 11.07,10 10.5,10C9.86,10 9.28,9.75 8.84,9.36C8.5,10.31 7.58,11 6.5,11A2.5,2.5 0 0,1 4,8.5C4,7.26 4.91,6.23 6.1,6.04C6.04,5.87 6,5.69 6,5.5A1.5,1.5 0 0,1 7.5,4C7.7,4 7.89,4.04 8.06,4.11C8.23,3.47 8.81,3 9.5,3C9.75,3 10,3.07 10.18,3.17C10.5,2.5 11.19,2 12,2C12.81,2 13.5,2.5 13.82,3.17C14,3.07 14.25,3 14.5,3C15.19,3 15.77,3.47 15.94,4.11C16.11,4.04 16.3,4 16.5,4A1.5,1.5 0 0,1 18,5.5C18,5.69 17.96,5.87 17.9,6.04C19.09,6.23 20,7.26 20,8.5M10,12A1,1 0 0,0 9,13A1,1 0 0,0 10,14A1,1 0 0,0 11,13A1,1 0 0,0 10,12M14,12A1,1 0 0,0 13,13A1,1 0 0,0 14,14A1,1 0 0,0 15,13A1,1 0 0,0 14,12M20.23,10.66C19.59,11.47 18.61,12 17.5,12C17.05,12 16.62,11.9 16.21,11.73C16.2,14.28 15.83,17.36 14.45,18.95C13.93,19.54 13.3,19.86 12.5,19.96V18H11.5V19.96C10.7,19.86 10.07,19.55 9.55,18.95C8.16,17.35 7.79,14.29 7.78,11.74C7.38,11.9 6.95,12 6.5,12C5.39,12 4.41,11.47 3.77,10.66C2.88,11.55 2,12 2,12C2,12 3,14 5,14C5.36,14 5.64,13.96 5.88,13.91C6.22,17.73 7.58,22 12,22C16.42,22 17.78,17.73 18.12,13.91C18.36,13.96 18.64,14 19,14C21,14 22,12 22,12C22,12 21.12,11.55 20.23,10.66Z", RED),
    "pig" to Symbol("Pork", "M9.5,9A1.5,1.5 0 0,0 8,10.5A1.5,1.5 0 0,0 9.5,12A1.5,1.5 0 0,0 11,10.5A1.5,1.5 0 0,0 9.5,9M14.5,9A1.5,1.5 0 0,0 13,10.5A1.5,1.5 0 0,0 14.5,12A1.5,1.5 0 0,0 16,10.5A1.5,1.5 0 0,0 14.5,9M12,4L12.68,4.03C13.62,3.24 14.82,2.59 15.72,2.35C17.59,1.85 20.88,2.23 21.31,3.83C21.62,5 20.6,6.45 19.03,7.38C20.26,8.92 21,10.87 21,13A9,9 0 0,1 12,22A9,9 0 0,1 3,13C3,10.87 3.74,8.92 4.97,7.38C3.4,6.45 2.38,5 2.69,3.83C3.12,2.23 6.41,1.85 8.28,2.35C9.18,2.59 10.38,3.24 11.32,4.03L12,4M10,16A1,1 0 0,1 11,17A1,1 0 0,1 10,18A1,1 0 0,1 9,17A1,1 0 0,1 10,16M14,16A1,1 0 0,1 15,17A1,1 0 0,1 14,18A1,1 0 0,1 13,17A1,1 0 0,1 14,16M12,13C9.24,13 7,15.34 7,17C7,18.66 9.24,20 12,20C14.76,20 17,18.66 17,17C17,15.34 14.76,13 12,13M7.76,4.28C7.31,4.16 4.59,4.35 4.59,4.35C4.59,4.35 6.8,6.1 7.24,6.22C7.69,6.34 9.77,6.43 9.91,5.9C10.06,5.36 8.2,4.4 7.76,4.28M16.24,4.28C15.8,4.4 13.94,5.36 14.09,5.9C14.23,6.43 16.31,6.34 16.76,6.22C17.2,6.1 19.41,4.35 19.41,4.35C19.41,4.35 16.69,4.16 16.24,4.28Z", PALE),
    "chicken" to Symbol("Chicken", "M20.16 12.73C22.93 9.96 22.57 5.26 19.09 3C17.08 1.67 14.39 1.66 12.36 2.97C10.6 4.1 9.63 5.86 9.46 7.68C9.33 9 8.83 10.23 7.91 11.15L7.88 11.18C6.72 12.34 6.72 14.11 7.81 15.19L8.8 16.18C9.89 17.27 11.66 17.27 12.75 16.18C13.72 15.21 15 14.68 16.39 14.53C17.76 14.38 19.1 13.78 20.16 12.73M6.26 19.86C6.53 20.42 6.44 21.1 5.97 21.56C5.39 22.15 4.44 22.15 3.85 21.56C3.58 21.29 3.44 20.94 3.42 20.58C3.06 20.56 2.71 20.42 2.44 20.15C1.85 19.56 1.85 18.61 2.44 18.03C2.9 17.57 3.59 17.47 4.14 17.74L6.62 15.31C6.76 15.5 6.92 15.72 7.1 15.9L8.09 16.89C8.3 17.09 8.5 17.26 8.76 17.41L6.26 19.86Z", PALE),
    "turkey" to Symbol("Turkey", "M10.5 19.44C9.75 19.8 8.9 20 8 20C4.69 20 2 17.31 2 14V9C2 5.69 4.69 3 8 3L10.5 7.58C8.1 8.81 6.5 11 6.5 13.5C6.5 16 8.11 18.2 10.5 19.44M16 18.94V20H17C17.55 20 18 20.45 18 21S17.55 22 17 22H14C13.45 22 13 21.55 13 21S13.45 20 14 20V18.94C10.61 18.56 8 16.27 8 13.5C8 10.46 11.13 8 15 8C15.19 8 15.37 8 15.56 8C14.84 6.63 14 5.23 14 4C14 2.9 14.9 2 16 2C18.21 2 20 3.79 20 6H18C18 6 22 9 22 13.5C22 16.27 19.39 18.56 16 18.94M16 4C16 4.55 16.45 5 17 5S18 4.55 18 4 17.55 3 17 3 16 3.45 16 4M17 12C17 10.9 16.11 10 15 10C12.79 10 11 11.79 11 14H15C16.11 14 17 13.11 17 12Z", PALE),
    "duck" to Symbol("Duck", "M8.5,5A1.5,1.5 0 0,0 7,6.5A1.5,1.5 0 0,0 8.5,8A1.5,1.5 0 0,0 10,6.5A1.5,1.5 0 0,0 8.5,5M10,2A5,5 0 0,1 15,7C15,8.7 14.15,10.2 12.86,11.1C14.44,11.25 16.22,11.61 18,12.5C21,14 22,12 22,12C22,12 21,21 15,21H9C9,21 4,21 4,16C4,13 7,12 6,10C2,10 2,6.5 2,6.5C3,7 4.24,7 5,6.65C5.19,4.05 7.36,2 10,2Z", RED),
    "fish" to Symbol("Fish", "M12,20L12.76,17C9.5,16.79 6.59,15.4 5.75,13.58C5.66,14.06 5.53,14.5 5.33,14.83C4.67,16 3.33,16 2,16C3.1,16 3.5,14.43 3.5,12.5C3.5,10.57 3.1,9 2,9C3.33,9 4.67,9 5.33,10.17C5.53,10.5 5.66,10.94 5.75,11.42C6.4,10 8.32,8.85 10.66,8.32L9,5C11,5 13,5 14.33,5.67C15.46,6.23 16.11,7.27 16.69,8.38C19.61,9.08 22,10.66 22,12.5C22,14.38 19.5,16 16.5,16.66C15.67,17.76 14.86,18.78 14.17,19.33C13.33,20 12.67,20 12,20M17,11A1,1 0 0,0 16,12A1,1 0 0,0 17,13A1,1 0 0,0 18,12A1,1 0 0,0 17,11Z", FISH),
    "burger" to Symbol("Mince", "M22 13C22 14.11 21.11 15 20 15H4C2.9 15 2 14.11 2 13S2.9 11 4 11H13L15.5 13L18 11H20C21.11 11 22 11.9 22 13M12 3C3 3 3 9 3 9H21C21 9 21 3 12 3M3 18C3 19.66 4.34 21 6 21H18C19.66 21 21 19.66 21 18V17H3V18Z", RED),
    "steak" to Symbol("Steak", "M11.9 2C8 2 4.9 5.4 5 9.3C5.1 11.9 6.6 14.1 8.7 15.2C10.1 15.9 11 17.3 11 18.8V19C11 20.7 12.3 22 14 22C18 22 19 17 19 9C19 9 19 2 11.9 2M14 20C13.4 20 13 19.6 13 19V18.8C13 16.6 11.7 14.5 9.7 13.4C8.1 12.6 7.1 11 7 9.2C7 7.9 7.5 6.5 8.4 5.5C9.3 4.5 10.6 4 11.8 4C16.7 4 17 8.2 17 9C17 18.9 15.3 20 14 20M15.8 7.6L8.3 10.3C8.1 10 8 9.6 8 9.1C8 8.4 8.2 7.8 8.5 7.1L13.7 5.2C14.9 5.8 15.5 6.7 15.8 7.6M12.9 15.1L15.7 14.1C15.6 15.6 15.3 16.7 15.1 17.4L13.8 17.9C13.8 16.9 13.5 16 12.9 15.1M16 9.2C16 10.4 16 11.5 15.9 12.4L11.9 13.9C11.4 13.4 10.8 12.9 10.1 12.6C9.7 12.4 9.3 12.1 9 11.8L16 9.2Z", RED),
    "sausage" to Symbol("Sausage", "M19 5.3C20.2 5.8 21 7.1 21 8.5C21 15.4 15.4 21 8.5 21C7.1 21 5.9 20.2 5.3 19L3 20.5V14.5L5.3 16C5.9 14.8 7.1 14 8.5 14C11.5 14 14 11.5 14 8.5C14 7.1 14.8 5.9 16 5.3L14.5 3H20.5L19 5.3Z", RED),
    "roast" to Symbol("Roast", "M5.44 7.96L5.96 7.43C6.54 6.85 7.5 6.85 8.1 7.47L8.12 7.5C8.61 8 9.26 8.24 9.97 8.31C10.94 8.4 11.88 8.92 12.5 9.86C13.18 10.94 13.17 12.38 12.46 13.45C11.26 15.3 8.75 15.5 7.28 14C6.72 13.45 6.4 12.74 6.32 12C6.24 11.27 5.95 10.58 5.44 10.07C4.86 9.5 4.86 8.54 5.44 7.96M9.64 16C8.47 16 7.38 15.55 6.57 14.72C5.87 14 5.43 13.1 5.32 12.12C5.29 11.82 5.2 11.43 4.96 11.07C4.36 11.9 4 12.9 4 14C4 15.64 4.8 17.09 6.03 18H19V17C19 13.4 16.61 10.35 13.34 9.35C14.23 10.75 14.21 12.62 13.3 14C12.5 15.25 11.12 16 9.64 16M14.78 7.56H16.05C16.92 7.56 17.68 8.17 17.68 9.26V10H18.93V9C18.93 7.5 17.6 6.36 16.05 6.36H14.78C13.95 6.36 13.24 5.54 13.24 4.7S13.95 3.24 14.78 3.24V2C13.24 2 12 3.24 12 4.78S13.24 7.56 14.78 7.56M4.5 7.55C4.56 7.45 4.64 7.35 4.73 7.25L5.25 6.73C5.34 6.64 5.44 6.57 5.54 6.5L4.13 5.07C4.27 4.8 4.22 4.45 4 4.22C3.7 3.93 3.22 3.93 2.93 4.22C2.79 4.36 2.72 4.53 2.71 4.71C2.53 4.72 2.36 4.79 2.22 4.93C1.93 5.22 1.93 5.7 2.22 6C2.45 6.22 2.79 6.27 3.07 6.13L4.5 7.55M18.39 4.39C18.9 3.88 19.22 3.19 19.22 2.42H17.97C17.97 3.25 17.27 3.95 16.44 3.95V5.19C18.3 5.19 19.76 6.71 19.76 8.57V11H21V8.57C21 6.72 19.94 5.13 18.39 4.39M5 21H19C20.11 21 21 20.11 21 19H3C3 20.11 3.9 21 5 21Z", PALE),
    "rabbit" to Symbol("Game", "M18.05,21L15.32,16.26C15.32,14.53 14.25,13.42 12.95,13.42C12.05,13.42 11.27,13.92 10.87,14.66C11.2,14.47 11.59,14.37 12,14.37C13.3,14.37 14.36,15.43 14.36,16.73C14.36,18.04 13.31,19.11 12,19.11H15.3V21H6.79C6.55,21 6.3,20.91 6.12,20.72C5.75,20.35 5.75,19.75 6.12,19.38V19.38L6.62,18.88C6.28,18.73 6,18.5 5.72,18.26C5.5,18.76 5,19.11 4.42,19.11C3.64,19.11 3,18.47 3,17.68C3,16.9 3.64,16.26 4.42,16.26L4.89,16.34V14.37C4.89,11.75 7,9.63 9.63,9.63H9.65C11.77,9.64 13.42,10.47 13.42,9.16C13.42,8.23 13.62,7.86 13.96,7.34C13.23,7 12.4,6.79 11.53,6.79C11,6.79 10.58,6.37 10.58,5.84C10.58,5.41 10.86,5.05 11.25,4.93L10.58,4.89C10.06,4.89 9.63,4.47 9.63,3.95C9.63,3.42 10.06,3 10.58,3H11.53C13.63,3 15.47,4.15 16.46,5.85L16.74,5.84C17.45,5.84 18.11,6.07 18.65,6.45L19.1,6.83C21.27,8.78 21,10.1 21,10.11C21,11.39 19.94,12.44 18.65,12.44L18.16,12.39V12.47C18.16,13.58 17.68,14.57 16.93,15.27L20.24,21H18.05M18.16,7.74C17.63,7.74 17.21,8.16 17.21,8.68C17.21,9.21 17.63,9.63 18.16,9.63C18.68,9.63 19.11,9.21 19.11,8.68C19.11,8.16 18.68,7.74 18.16,7.74Z", RED),
    "horse" to Symbol("Horse", "M20 8V16L17 17L13.91 11.5C13.65 11.04 12.92 11.27 13 11.81L14 21L4 17L5.15 8.94C5.64 5.53 8.56 3 12 3H20L18.42 5.37C19.36 5.88 20 6.86 20 8Z", RED),
    "egg" to Symbol("Egg", "M19.5,14.5A7.5,7.5 0 0,1 12,22A7.5,7.5 0 0,1 4.5,14.5C4.5,10.36 7.86,2 12,2C16.14,2 19.5,10.36 19.5,14.5Z", GOLD),
    "bread" to Symbol("Bread", "M12,2C17.5,2 22,5.36 22,9.5C22,11.19 21.26,12.75 20,14V22H4V14C2.74,12.75 2,11.19 2,9.5C2,5.36 6.5,2 12,2M8,18H12V14H8V18Z", GOLD),
    "grill" to Symbol("Grill", "M8.06,2C7.88,3.17 8.17,4.16 8.95,4.97C9.45,5.47 9.61,6.14 9.42,7H10.41C10.53,6.45 10.55,6 10.45,5.55C10.36,5.13 10.05,4.63 9.5,4.03C9.05,3.47 8.89,2.8 9.05,2H8.06M10.55,2C10.36,3.17 10.66,4.16 11.44,4.97C11.94,5.47 12.09,6.14 11.91,7H12.89C13,6.45 13.03,6 12.94,5.55C12.84,5.13 12.53,4.63 12,4.03C11.53,3.47 11.38,2.8 11.53,2H10.55M13.08,2C12.89,3.17 13.19,4.16 13.97,4.97C14.47,5.47 14.61,6.14 14.39,7H15.42C15.55,6.45 15.56,6 15.47,5.55C15.38,5.13 15.06,4.63 14.53,4.03C14.06,3.47 13.91,2.8 14.06,2H13.08M5,8C5,9.42 5.39,10.7 6.14,11.84C6.87,12.96 7.91,13.85 9.14,14.39L5.16,20.44C5.06,20.56 5,20.75 5,21C5,21.41 5.16,21.69 5.44,21.84C5.56,21.94 5.75,22 6,22C6.41,22 6.69,21.84 6.84,21.56L7.83,19.97H14.2C14.41,20.55 14.79,21.05 15.28,21.42C15.78,21.8 16.36,22 17,22C17.83,22 18.53,21.69 19.13,21.09C19.72,20.5 20,19.8 20,19C20,18.17 19.72,17.47 19.13,16.88C18.53,16.28 17.83,16 17,16C16.36,16 15.78,16.17 15.28,16.55C14.78,16.92 14.42,17.41 14.2,18H9.14L11.11,14.95C11.27,15 11.56,15 12,15C12.44,15 12.73,15 12.89,14.95L13.88,16.5C14.29,15.96 14.84,15.54 15.47,15.28L14.91,14.39C16.03,13.89 17,13 17.79,11.77C18.59,10.5 19,9.27 19,8H5M17,18C17.3,18 17.53,18.09 17.72,18.28C17.91,18.47 18,18.72 18,19C18,19.27 17.91,19.5 17.72,19.71C17.54,19.91 17.28,20 17,20C16.74,20 16.5,19.91 16.29,19.71C16.09,19.5 16,19.26 16,19C16,18.7 16.09,18.47 16.29,18.28C16.5,18.09 16.73,18 17,18Z", RED),
)

private val PINK = listOf(Way("Rare", 50.0), Way("Medium rare", 55.0), Way("Medium", 60.0), Way("Medium well", 65.0), Way("Well done", 70.0))

/** Until the user changes them. What cooks aim for, not official advice. */
val FOODS = listOf(
    Food("Beef", "cow", PINK + Way("Brisket", 93.0), usual = 1),
    Food("Lamb", "sheep", PINK + Way("Pulled", 90.0), usual = 1),
    Food("Pork", "pig", listOf(Way("Juicy", 63.0), Way("Well done", 70.0), Way("Pulled", 93.0))),
    Food("Chicken", "chicken", listOf(Way("", 75.0))),
    Food("Fish", "fish", listOf(Way("Salmon", 52.0), Way("White fish", 60.0))),
    Food("Mince", "burger", listOf(Way("", 75.0))),
)
const val MOST = 8      // foods next to each other, and ways under one: a finger must still be able to tell them apart

private const val WHEEL = 8f        // dp: above this the finger is still on the wheel
private const val LEAST = 90f       // dp: a list any lower is no use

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
    val words get() = food?.let { it.title + if (picked!!.name.isBlank()) "" else ", ${picked!!.name.let { if (it.drop(1).any(Char::isUpperCase)) it else it.replaceFirstChar(Char::lowercase) }}" }

    /** Those with nothing to pick are only in the settings. */
    val foods get() = Settings.foods.filter { it.ways.isNotEmpty() }

    var icons = 0f; var room = 0f; var tallest = 0f       // the height of the icons, of the list, and of a line in it, in pixels
    var place: LayoutCoordinates? = null
    fun line(food: Food) = minOf(tallest, room / food.ways.size)

    /** The finger is at [p], in pixels from the corner of the icons. False: it's on the wheel, not down here. */
    fun point(p: Offset, wide: Float, wheel: Float): Boolean {
        val before = food
        val foods = foods
        if (p.y < wheel || room == 0f || foods.isEmpty()) food = null
        else if (p.y < icons || before == null) {
            food = foods[(p.x / wide * foods.size).toInt().coerceIn(foods.indices)]
            if (food != before || p.y < icons) way = food!!.usual.coerceIn(food!!.ways.indices)
        } else way = ((p.y - icons) / line(before)).toInt().coerceIn(before.ways.indices)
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

/** Comes up under the target while it's held: the foods, and under the one the finger is on, the ways to have it. */
@Composable
fun Foods(picker: Picker) = BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { picker.place = it }.clearAndSetSemantics {}) {
    val icons = if (maxHeight < 330.dp) 84.dp else 104.dp
    val density = LocalDensity.current
    val fits = maxHeight - icons >= LEAST.dp
    picker.icons = with(density) { icons.toPx() }
    picker.room = if (fits) with(density) { (maxHeight - icons).toPx() } else 0f
    picker.tallest = with(density) { 44.dp.toPx() }
    if (!fits) return@BoxWithConstraints
    val foods = picker.foods
    val food = picker.food
    val many = foods.size > 6
    Column {
        Row(Modifier.fillMaxWidth().height(icons), verticalAlignment = Alignment.CenterVertically) {
            for (f in foods) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val on = f === food
                Box(Modifier.size(if (many) 42.dp else 50.dp).background(if (on) Look.goal else Color.Transparent, CircleShape), Alignment.Center) {
                    Image(f.symbol.image, null, Modifier.size(if (many) 26.dp else 30.dp), colorFilter = ColorFilter.tint(if (on) Look.page else Look.ink))
                }
                Words(f.title, size = with(density) { (if (many) 10.5f else minOf(12.5f * fontScale, 14f)).dp.toSp() }, color = if (on) Look.ink else Look.dim,
                    weight = if (on) FontWeight.SemiBold else FontWeight.Normal, lines = 1)
            }
        }
        if (food != null && food.ways.size > 1) {
            val line = with(density) { picker.line(food).toDp() }
            val tall = minOf(16.5f * density.fontScale, line.value * .5f).dp      // big text must still fit the line
            val letters = with(density) { tall.toSp() }
            for (w in food.ways) {
                val on = w === picker.picked
                Row(Modifier.fillMaxWidth().height(line).clip(CircleShape).background(if (on) Look.goal else Color.Transparent), Arrangement.Center, Alignment.CenterVertically) {
                    val weight = if (on) FontWeight.SemiBold else FontWeight.Medium
                    Dot(food, w, Modifier.size(minOf(26.dp, line * .7f)))
                    Words(w.name, Modifier.padding(start = 12.dp).width(tall * 7), size = letters, color = if (on) Look.page else Look.ink, weight = weight, align = TextAlign.Start, lines = 1)
                    Words("${whole(w.goal)}°", Modifier.width(tall * 2.7f), size = letters, color = if (on) Look.page else Look.dim, weight = weight, align = TextAlign.End)
                }
            }
        }
    }
}

@Composable
fun Dot(food: Food, way: Way, modifier: Modifier) =
    if (way.color == null) Dot(food.symbol.color(way.goal), modifier, Color(0xFF7A5340)) else Dot(Color(way.color), modifier)

@Composable
fun Dot(color: Color, modifier: Modifier, edge: Color = lerp(color, Color.Black, .35f)) = Canvas(modifier) {
    val rim = size.width * .1f
    drawCircle(color, size.width / 2 - rim / 2)
    drawCircle(edge, size.width / 2 - rim / 2, style = Stroke(rim))
}
