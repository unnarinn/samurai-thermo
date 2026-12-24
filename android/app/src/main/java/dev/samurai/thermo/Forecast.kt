package dev.samurai.thermo

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Finish-time forecast. Same method as forecast() in ../index.html; ForecastTest keeps the two in step.
 *
 * Heat flows from the air to the outside of the meat, then inwards to the core.
 * Moisture evaporating off the meat cools it, which causes the plateau big cuts hit.
 * Try many sizes of meat and ways of heating it, trust those that best match the last hours, and
 * run them forward from the newest reading. Every new reading corrects it.
 */
object Forecast {
    sealed interface Result
    data object Early : Result
    data object Done : Result
    /** Epoch milliseconds, or null when the target is not reached within 24 hours. The path runs from the newest reading to the target at [mid]. */
    data class Estimate(
        val low: Long?, val mid: Long?, val high: Long?, val airNow: Double, val slope: Double,
        val path: List<Pair<Long, Double>> = emptyList(),
    ) : Result

    private const val WAIT = 4.0             // minutes
    private const val WINDOW = 150.0
    private const val HORIZON = 24 * 60.0
    private const val HALF_LIFE = 60.0
    // Strong evaporation is the exception, so it needs more evidence.
    private val WET = arrayOf(0.0 to 1.0, .5 to .4, 1.0 to .2, 2.0 to .1)
    // How far off the fitted time tends to be, measured on simulated cooks.
    private val SPREAD = arrayOf(.65 to 1, .83 to 2, 1.0 to 3, 1.18 to 2, 1.45 to 1)
    // Big cuts cooked past 75 °C hit the plateau, which makes it much less certain.
    private val SPREAD_HOT = arrayOf(.2 to 1, .35 to 2, .6 to 3, 1.0 to 2, 1.5 to 1)
    private val AIR = arrayOf(0.0 to 200.0, 0.0 to 500.0, 30.0 to 300.0, 100.0 to 200.0, 100.0 to 500.0)
    private val STEAM = DoubleArray(1501) { .61 * exp(17.3 * it / 10 / (it / 10.0 + 237)) }

    private fun steam(t: Double) = STEAM[if (t < 0) 0 else if (t > 150) 1500 else floor(t * 10 + .5).toInt()]
    private fun share(dt: Double, time: Double) = 1 - exp(-dt / time)

    private class Fit(val ta: Double, val tb: Double, val wet: Double, val lead: Double, val half: Double, val score: Double)
    private class End(val time: Double, val weight: Double)
    private class Run(val fit: Fit, val keep: Double, val drying: Double, val time: Double, val weight: Double)

    fun run(points: List<Reading>, goal: Double): Result {
        val end = points.last().time / 1000.0
        val first = points.first { it.time / 1000.0 >= end - WINDOW * 60 }.time / 1000.0
        val span = (end - first) / 60
        if (span < WAIT) return Early
        val step = if (span < 30) .5 else if (span < 75) 1.0 else 2.0
        val n = floor(span / step).toInt() + 1

        // Average the readings around each step; fill gaps in a straight line.
        val meat = DoubleArray(n); val air = DoubleArray(n); val count = IntArray(n)
        for (p in points) {
            if (p.time / 1000.0 < first) continue
            val i = maxOf(0, n - 1 - floor((end - p.time / 1000.0) / 60 / step + .5).toInt())
            meat[i] += p.meat; air[i] += p.ambient; count[i]++
        }
        var prev = -1
        for (i in 0 until n) if (count[i] > 0) {
            meat[i] /= count[i]; air[i] /= count[i]
            for (j in prev + 1 until i) {
                val f = if (prev < 0) 1.0 else (j - prev).toDouble() / (i - prev)
                val k = if (prev < 0) i else prev
                meat[j] = meat[k] + (meat[i] - meat[k]) * f
                air[j] = air[k] + (air[i] - air[k]) * f
            }
            prev = i
        }
        val now = meat[n - 1]
        if (now >= goal) return Done

        // The less the meat has warmed so far, the closer a fit has to be.
        val err = min(.6, .1 + .04 * (meat.max() - meat.min()))
        val fade = DoubleArray(n) { 2.0.pow(-(n - 1 - it) * step / HALF_LIFE) }
        val fits = ArrayList<Fit>(3264)
        var best = Double.POSITIVE_INFINITY
        for (a in 0 until 12) for (b in 0 until 17) for (f in doubleArrayOf(0.0, .2, .4, .7)) for ((wet, odds) in WET) {
            // Minutes for heat to reach the core, from 3 for thin to 200 for very thick meat. How fast the
            // outside warms follows from that thickness and from how well the air heats, 5 to 60 W/m²K.
            val tb = 3 * (200 / 3.0).pow(b / 16.0)
            val ta = 190 * sqrt(tb) / (5 * 12.0.pow(a / 11.0))
            val ka = share(step, ta); val kb = share(step, tb); val kc = share(step, .3 * tb)
            var core = meat[0]
            var shell = core + f * (air[0] - core)
            var inner = core + f / 2 * (air[0] - core)
            var miss = 0.0
            for (i in 1 until n) {
                core += kb * (inner - core)
                inner += kc * (shell - inner)
                shell += ka * (air[i] - wet * steam(shell) - shell)
                miss += (core - meat[i]) * (core - meat[i]) * fade[i]
            }
            val score = miss / (2 * err * err) * step / 10 - ln(odds)
            best = min(best, score)
            fits += Fit(ta, tb, wet, shell - core, inner - core, score)
        }

        // The air may level off now or keep its recent trend for a while; allow for both.
        val m = min(n, (32 / step).toInt())
        val center = (m - 1) / 2.0
        var top = 0.0; var bottom = 0.0; var level = 0.0
        for (i in 0 until m) {
            val v = air[n - m + i]
            top += (i - center) * v; bottom += (i - center) * (i - center); level += v / m
        }
        val slope = top / bottom / step
        val airNow = level + slope * center * step

        /** Minutes until the core reaches the target, or infinity. */
        fun ahead(p: Fit, keep: Double, drying: Double, path: MutableList<Pair<Double, Double>>? = null): Double {
            var core = now; var shell = now + p.lead; var inner = now + p.half; var t = 0.0; var dt = step
            var ka = share(dt, p.ta); var kb = share(dt, p.tb); var kc = share(dt, .3 * p.tb)
            if (maxOf(core, maxOf(inner, shell), maxOf(airNow, airNow + slope * keep)) < goal) return Double.POSITIVE_INFINITY
            while (core < goal && t < HORIZON) {
                if (dt < 8 && t >= 40 * dt) {   // far ahead, longer steps are exact enough
                    dt *= 2
                    ka = share(dt, p.ta); kb = share(dt, p.tb); kc = share(dt, .3 * p.tb)
                }
                t += dt
                core += kb * (inner - core)
                inner += kc * (shell - inner)
                val rise = if (keep > 0) slope * keep * (1 - exp(-t / keep)) else 0.0
                shell += ka * (airNow + rise - p.wet * exp(-t / drying) * steam(shell) - shell)
                path?.add(t to core)
            }
            return if (core >= goal) t else Double.POSITIVE_INFINITY
        }

        val ends = ArrayList<End>()
        val runs = ArrayList<Run>()
        var total = 0.0
        for (p in fits) {
            val w = exp(best - p.score)
            if (w < .03) continue
            for ((keep, drying) in AIR) {
                val t = ahead(p, keep, drying)
                runs += Run(p, keep, drying, t, w)
                for ((k, part) in if (goal > 75) SPREAD_HOT else SPREAD) ends += End(t * k, w * part)
                total += w * 9
            }
        }
        ends.sortBy { it.time }
        fun at(q: Double): Long? {
            var sum = 0.0
            for (e in ends) { sum += e.weight; if (sum >= q * total) return if (e.time.isInfinite()) null else ((end + e.time * 60) * 1000).toLong() }
            return null
        }
        val mid = at(.5)
        return Estimate(at(.1), mid, at(.9), airNow, slope, if (mid == null) emptyList() else {
            // The likeliest run that ends about then, stretched to end exactly then.
            val left = mid / 1000.0 - end
            val near = runs.filter { !it.time.isInfinite() }.sortedBy { abs(it.time * 60 - left) }.take(maxOf(1, runs.size / 10)).maxBy { it.weight }
            val steps = ArrayList<Pair<Double, Double>>()
            ahead(near.fit, near.keep, near.drying, steps)
            listOf(points.last().time to now) + steps.dropLast(1).map { (t, v) -> ((end + left * t / near.time) * 1000).toLong() to v } + (mid to goal)
        })
    }
}
