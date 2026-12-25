package dev.samurai.thermo

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.ceil
import kotlin.math.floor

/** What the user has chosen. */
object Settings {
    var fahrenheit by mutableStateOf(false)
        private set
    var foods by mutableStateOf(FOODS)
        private set
    private var prefs: SharedPreferences? = null

    fun load(from: SharedPreferences) {
        prefs = from
        fahrenheit = from.getBoolean("fahrenheit", false)
        foods = from.getString("foods", null)?.let { runCatching { read(it) }.getOrNull() } ?: FOODS
    }

    fun use(fahrenheit: Boolean) { this.fahrenheit = fahrenheit; prefs?.edit()?.putBoolean("fahrenheit", fahrenheit)?.apply() }

    fun keep(foods: List<Food>) {
        this.foods = foods
        prefs?.edit()?.putString("foods", if (foods == FOODS) null else write(foods))?.apply()
    }

    // One food on each line: name, icon, the usual way, and then the name, target and color of each way.
    fun write(foods: List<Food>) = foods.joinToString("\n") { f ->
        (listOf(f.name, f.icon, "${f.usual}") + f.ways.flatMap { listOf(it.name, "${it.goal}", "${it.color ?: ""}") }).joinToString("\t") { it.replace(Regex("\\s"), " ") }
    }

    fun read(text: String) = if (text.isEmpty()) emptyList() else text.split("\n").map { line ->
        val c = line.split("\t")
        Food(c[0], c[1], c.drop(3).chunked(3).map { (name, goal, color) -> Way(name, goal.toDouble(), color.toIntOrNull()) }, c[2].toInt()).sorted()
    }
}

// Inside the app every temperature is in °C. Only what is shown or typed is in the unit the user chose.

fun shown(c: Double) = if (Settings.fahrenheit) c * 1.8 + 32 else c
fun inside(v: Double) = if (Settings.fahrenheit) (v - 32) / 1.8 else v
val unit get() = if (Settings.fahrenheit) "°F" else "°C"

/** To a whole degree of that unit, and [by] degrees on. */
fun step(c: Double, by: Int = 0) = inside(Math.round(shown(c)) + by.toDouble())

/** The same from a number that is shown with its decimal: from 60.5 one up is 61, and one down is 60. */
fun next(c: Double, by: Int) = inside(by + if (by > 0) floor(shown(c) + 1e-6) else ceil(shown(c) - 1e-6))
