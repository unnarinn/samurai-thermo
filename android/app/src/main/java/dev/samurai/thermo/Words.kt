package dev.samurai.thermo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val HOUR_MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

fun clockTime(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String = HOUR_MINUTE.format(Instant.ofEpochMilli(ms).atZone(zone))

fun degrees(v: Double): String = String.format(Locale.ROOT, "%.1f", v)

/** 60.0 reads "60", 60.5 reads "60.5". */
fun goalText(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else degrees(v)

fun ago(ms: Long): String = when {
    ms < 10_000 -> "now"
    ms < 90_000 -> "${ms / 1000} s ago"
    ms < 90 * 60_000 -> "${Math.round(ms / 60_000.0)} min ago"
    else -> "${Math.round(ms / 3_600_000.0)} h ago"
}

/** Rounded to 5 minutes, or to the minute once it's close: the forecast is not more exact than that. */
fun soon(ms: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val step = if (ms - now < 20 * 60_000) 60_000 else 300_000
    val at = Math.round(ms.toDouble() / step) * step
    fun day(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(day(now), day(at))
    return clockTime(at, zone) + if (days == 1L) " tomorrow" else if (days > 1) " in $days days" else ""
}

/** Only an estimate whose range is narrow enough, compared to the time left. */
private fun usable(f: Forecast.Result, end: Long, width: Double = 1.2): Forecast.Estimate? =
    (f as? Forecast.Estimate)?.takeIf { it.high != null && it.high - it.low!! < width * (it.mid!! - end) }

/** A rough range needs 8 minutes of cooking, or 2 hours when a plateau may still be coming. */
private fun enough(f: Forecast.Estimate, end: Long, goal: Double) =
    if (goal > 75 && f.mid!! - end > 90 * 60_000) 120 * 60_000 else 8 * 60_000

fun forecastText(points: List<Reading>, goal: Double, now: Long): Ready {
    val label = "Ready around"
    val end = points.last().time
    return when (val f = Forecast.run(points, goal)) {
        Forecast.Done -> Ready("", "Ready", "")
        Forecast.Early -> Ready(label, "Still learning", "Watching how fast the meat warms")
        is Forecast.Estimate -> {
            // Until the middle has warmed a little, the estimate rests on guesses about the meat.
            val warmed = points.last().meat - points.minOf { it.meat }
            val good = usable(f, end)?.takeIf { warmed >= 3 }
            if (good != null) {
                val old = points.filter { it.time <= end - 3_600_000 }
                val before = if (old.isEmpty()) null else usable(Forecast.run(old, goal), end - 3_600_000)
                val range = (if (goal > 75) "Rough guess, " else "Likely ") + "${soon(good.low!!, now)} to ${soon(good.high!!, now)}"
                Ready(label, soon(good.mid!!, now), range + if (before != null) "\nAn hour ago it said ${soon(before.mid!!, now)}" else "",
                    Ahead(good.path, good.low, good.high, soon(good.mid, now).take(5)))
            } else if (warmed >= 1 && usable(f, end, width = 2.5) != null && end - points.first().time >= enough(f, end, goal)) {
                Ready("Ready sometime from", "${soon(f.low!!, now)} to ${soon(f.high!!, now)}", "Gets more exact as it cooks")
            } else if (f.low == null && f.slope < .05) {
                Ready("", "Won't reach ${goalText(goal)}° at this heat", "Ambient is ${Math.round(f.airNow)} °C")
            } else {
                Ready(label, "Too early to say", if (f.low != null && warmed >= 1) "Probably not before ${soon(f.low, now)}" else "")
            }
        }
    }
}
