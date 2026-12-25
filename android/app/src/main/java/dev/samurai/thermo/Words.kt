package dev.samurai.thermo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val HOUR_MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

fun clockTime(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String = HOUR_MINUTE.format(Instant.ofEpochMilli(ms).atZone(zone))

fun degrees(c: Double): String = String.format(Locale.ROOT, "%.1f", shown(c))

/** So many degrees between two temperatures. */
fun apart(c: Double): String = String.format(Locale.ROOT, "%.1f", if (Settings.fahrenheit) c * 1.8 else c)

fun whole(c: Double): String = Math.round(shown(c)).toString()

/** 60.0 reads "60", 60.5 reads "60.5". */
fun goalText(c: Double): String = degrees(c).removeSuffix(".0")

fun ago(ms: Long): String = when {
    ms < 10_000 -> "now"
    ms < 90_000 -> "${ms / 1000} s ago"
    ms < 90 * 60_000 -> "${Math.round(ms / 60_000.0)} min ago"
    else -> "${Math.round(ms / 3_600_000.0)} h ago"
}

fun lasted(ms: Long): String = Math.round(ms / 60_000.0).let { m -> if (m < 60) "$m min" else "${m / 60} h" + if (m % 60 > 0) " ${m % 60} min" else "" }

/** After the target. The ambient sensor tells whether it's out of the heat. */
fun after(s: CookState): String = if (s.alarm.under) "Not done here" else if (s.note == Note.Rested) "Rested" else if (s.latest!!.ambient > s.latest.meat) "Done" else "Resting"

/** What is ringing, except for a lost signal. */
fun trouble(s: CookState): String = when (s.alarm.why) {
    Why.Over -> "Still in the heat: ${degrees(s.latest!!.meat)}°"
    Why.Heat -> when (s.alarm.limits?.heat) {
        Limits.Heat.Falling -> "Ambient is falling: ${degrees(s.latest!!.ambient)}°"
        Limits.Heat.High -> "Ambient is too high: ${degrees(s.latest!!.ambient)}°"
        else -> "Ambient is too low: ${degrees(s.latest!!.ambient)}°"
    }
    else -> "Target reached"
}

fun ringing(s: CookState): String = when {
    s.alarm.why == null -> ""
    s.alarm.why != Why.Lost -> trouble(s)
    s.radio == Radio.NoProbe || s.radio == Radio.Linking -> "The base lost the probe"
    else -> "Thermometer signal lost"
}

/** Title and explanation. */
fun noteText(note: Note, s: CookState): Pair<String, String> = when (note) {
    Note.Stuck -> "Ambient has levelled off at ${whole(s.latest!!.ambient)}°" to
        "That is below your lower limit, ${whole(s.alarm.limits!!.low)}°. The sensor reads lower than the oven, so it can be normal."
    Note.Stalled -> "The meat has stopped warming" to
        "This is normal for large cuts and can last for hours. Wrapping it speeds it up."
    Note.Rested -> "The meat has rested" to "It got to ${degrees(s.peak!!.meat)}° and is down to ${degrees(s.latest!!.meat)}°."
}

/** Rounded to 5 minutes, or to the minute once it's close: the forecast is not more exact than that. A rough one gets half hours. */
fun soon(ms: Long, now: Long, zone: ZoneId = ZoneId.systemDefault(), rough: Boolean = false): String {
    val step = if (ms - now < 20 * 60_000) 60_000 else if (rough && ms - now > 2 * 3_600_000) 1_800_000 else 300_000
    val at = Math.round(ms.toDouble() / step) * step
    fun day(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(day(now), day(at))
    return clockTime(at, zone) + if (days == 1L) " tomorrow" else if (days > 1) " in $days days" else ""
}

/** Narrow enough to be held to. Large cuts can stall for hours when it looks as if they are nearly done. [held]: it was, a moment ago. */
private fun exact(f: Forecast.Result, from: Reading, goal: Double, held: Boolean = false): Forecast.Estimate? = (f as? Forecast.Estimate)
    ?.takeIf { it.high - it.low < maxOf((if (held) 1.4 else 1.2) * (it.mid - from.time), 20 * 60_000.0) && (goal < 80 || goal - from.meat < 10) }

private fun cooling(points: List<Reading>, goal: Double): Boolean {
    val now = points.last()
    val least = if (goal >= Alarm.TENDER && now.meat in 60.0..80.0) 3.0 else 1.5     // in a stall it can sink a little, and go on
    fun ago(minutes: Int) = points.asReversed().asSequence().takeWhile { it.time > now.time - minutes * 60_000 }
    return ago(45).any { it.meat >= now.meat + least } && ago(10).last().meat >= now.meat
}

fun forecastText(points: List<Reading>, goal: Double, now: Long, held: Boolean = false): Ready {
    val last = points.last()
    val f = Forecast.run(points, goal)
    if (f == Forecast.Done) return Ready("", "Ready", "")
    val soonest = (f as? Forecast.Estimate)?.low
    // Until the middle has warmed a little, all it says is how thick the meat is at least.
    if (last.meat - points.minOf { it.meat } < 1) return Ready("", "Too early to say", "The middle hasn't started warming yet", soonest = soonest)
    if (cooling(points, goal)) return Ready("", "Not warming", "The meat is cooling down", soonest = soonest)
    if (f !is Forecast.Estimate) return Ready("", "Too early to say", "Watching how fast the meat warms")
    val range = "${soon(f.low, now)} to ${soon(f.high, now)}"
    if (exact(f, last, goal, held) == null) return Ready("Very roughly", soon(f.mid, now, rough = true), "Could be $range", soonest = f.low)
    val old = points.filter { it.time <= last.time - 3_600_000 }
    val before = if (old.isEmpty()) null else exact(Forecast.run(old, goal), old.last(), goal)
    return Ready("Ready around", soon(f.mid, now), "Likely $range" + if (before != null) "\nAn hour ago it said ${soon(before.mid, now)}" else "",
        Ahead(f.path, f.low, f.high, soon(f.mid, now).take(5)), f.low)
}

/** Meat never warms this fast: the probe touched something hot, went back into the meat or is under the tap. */
fun jumped(before: List<Reading>, r: Reading, ms: Long = 60_000) = before.asReversed().asSequence().takeWhile { r.time - it.time < ms }.any { r.meat - it.meat >= 10 }

/** The highest the meat got. */
fun highest(points: List<Reading>): Double = points.filterIndexed { i, r -> !jumped(points.subList(0, i), r) }.maxOf { it.meat }
