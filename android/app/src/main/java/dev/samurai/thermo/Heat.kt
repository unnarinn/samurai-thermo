package dev.samurai.thermo

/**
 * Limits for the ambient temperature. Without them, nothing here says a word.
 *
 * The sensor sits against the meat and reads far below the oven, so on the way up the direction counts, not the number:
 * rising is fine, levelling off below them gets one short sound, and falling rings. Once the limits have been
 * reached, leaving them rings.
 */
data class Limits(
    val low: Double,
    val high: Double,
    val since: Long,                // set, or the last alarm stopped. What came before doesn't count
    val top: Double = 0.0,          // the highest since then
    val heat: Heat = Heat.Fine,     // as of the last check
) {
    enum class Heat(val rings: Boolean) { Fine(false), Stuck(false), Falling(true), Low(true), High(true) }

    /** [points] end with the newest reading, and only their last 20 minutes are looked at. */
    fun check(points: List<Reading>): Limits {
        val minutes = minutes(points, since)
        val now = median(minutes.take(3).filterNotNull()) ?: return copy(heat = Heat.Fine)
        val before = median(minutes.subList(5, 8).filterNotNull())
        val up = if (before == null) 0.0 else now - before
        val next = copy(top = maxOf(top, now))

        // For so many minutes in a row, of which some may be missing.
        fun all(count: Int, bad: (Double) -> Boolean) =
            minutes[count - 1] != null && minutes.take(count).all { it == null || bad(it) }
        return next.copy(heat = when {
            if (heat == Heat.High) now > high - 1 else all(5) { it > high } || (now > high + 15 && minutes[1] != null) -> Heat.High
            // A lid that was closed again, or a fire that is catching.
            up >= (if (heat.rings) 1.0 else .5) -> if (heat == Heat.Stuck && now < low) Heat.Stuck else Heat.Fine
            // Not better just because nothing was heard for a while.
            (heat == Heat.Low || heat == Heat.Falling) && now < low - 1 -> heat
            next.top >= low -> if (all(15) { it < low - 1 }) Heat.Low else Heat.Fine
            next.top < 40 -> Heat.Fine      // not in the oven yet
            all(15) { it < next.top - 3 } -> Heat.Falling
            heat == Heat.Stuck || (now < low - 3 && levelled(minutes, low - now)) -> Heat.Stuck
            else -> Heat.Fine
        })
    }

    /** Stopping the alarm gives half an hour to do something about it. */
    fun stopped(now: Long) = copy(since = now + 30 * 60_000, top = if (top < low) 0.0 else top, heat = Heat.Fine)

    fun afresh(now: Long) = Limits(low, high, maxOf(since, now))

    companion object {
        /** Limits that fit what the sensor shows. It goes on climbing for hours in a steady oven, as the meat around it warms. */
        fun around(ambient: Double, now: Long) = Math.round(ambient).let { Limits(it - 5.0, it + 30.0, now) }

        /** A first guess for the user to change: around what the sensor has settled at, or wide while it is still climbing. */
        fun suggested(points: List<Reading>, now: Long): Limits {
            val known = minutes(points, 0).filterNotNull()
            val ambient = known.firstOrNull() ?: 0.0
            val settled = known.size > 15 && ambient > 40 && known.max() - known.min() < 12 && perTenMinutes(known) in -1.5..1.5
            return if (settled) around(known.min(), now)
            else Limits(70.0, maxOf(150.0, Math.round(ambient / 10) * 10 + 50.0), now)
        }

        /** The middle value of each of the last 20 minutes, newest first. Null where nothing was heard. */
        private fun minutes(points: List<Reading>, since: Long): List<Double?> {
            val end = points.lastOrNull()?.time ?: return List(20) { null }
            val values = List(20) { ArrayList<Double>() }
            for (i in points.indices.reversed()) {
                val r = points[i]
                val ago = ((end - r.time) / 60_000).toInt()
                if (ago >= 20 || r.time < since) break
                values[ago] += r.ambient
            }
            return values.map(::median)
        }

        private fun median(v: List<Double>) = if (v.isEmpty()) null else v.sorted()[v.size / 2]

        /** Hardly rising for 20 minutes, and more than an hour away from the limit at this pace. */
        private fun levelled(minutes: List<Double?>, missing: Double): Boolean {
            if (minutes.last() == null) return false
            val perHour = perTenMinutes(minutes.filterNotNull()) * 6
            return perHour < 6 && perHour < missing
        }

        /** From one half of the 20 minutes to the other, so the swings of a thermostat cancel out. */
        private fun perTenMinutes(known: List<Double>) = known.take(known.size / 2).average() - known.drop(known.size / 2).average()
    }
}
