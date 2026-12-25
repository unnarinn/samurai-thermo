package dev.samurai.thermo

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.tanh

/**
 * When the meat will reach a temperature. Same method as forecast/forecast.js for the web page; ForecastTest keeps the two in step.
 *
 * It boils the cook so far down to 14 numbers, such as how fast the meat warmed over the last 6, 15 and 40 minutes, and a small
 * neural network that has seen thousands of cooks turns those into a time and how sure it is. What it learned is in forecast.txt.
 * Ambient is left out on purpose: the sensor sits against the meat and reads so far below the oven that it misleads more than it helps.
 */
object Forecast {
    sealed interface Result
    data object Early : Result
    data object Done : Result
    /** Epoch milliseconds. It is ready between [low] and [high] four times out of five. */
    data class Estimate(val low: Long, val mid: Long, val high: Long, val path: List<Pair<Long, Double>>) : Result

    private val WINDOWS = doubleArrayOf(6.0, 15.0, 40.0, 100.0, 240.0)     // minutes
    private const val LEAST = 3.0       // minutes
    private const val STEPS = 12        // points drawn on the way

    fun run(points: List<Reading>, goal: Double): Result {
        val sofar = Sofar.at(points) ?: return Early
        val now = points.last().meat; val end = points.last().time
        if (now >= goal) return Done
        fun time(log: Double) = end + (exp(log) * 60_000).toLong()
        val q = learned(sofar.features(goal))
        val mid = time(q[1])
        // The way there, drawn through the times for the temperatures in between.
        val path = arrayListOf(end to now)
        for (i in 1 until STEPS) {
            val between = now + (goal - now) * i / STEPS
            path += time(learned(sofar.features(between))[1]).coerceAtMost(mid).coerceAtLeast(path.last().first) to between
        }
        path += mid to goal
        return Estimate(time(q[0]), mid, time(q[2]), path)
    }

    /** The cook so far, whatever the target is. */
    private class Sofar(val length: Double, val now: Double, val low: Double, val rates: List<Double>, val shape: List<Double>) {
        fun features(goal: Double): DoubleArray {
            fun log(v: Double) = ln(max(v, 1e-3))
            return (listOf(log(goal - now), log(length), now / 50, goal / 50, log(now - low + .3)) +
                rates.map { log(max(it, 0.0) + .01) } + shape.map { (now - it) / (now - low + .5) }).toDoubleArray()
        }

        companion object {
            fun at(all: List<Reading>): Sofar? {
                // Before the lowest reading the probe wasn't in the meat yet.
                val points = all.subList(all.indices.minBy { all[it].meat }, all.size)
                val end = points.last().time
                fun ago(r: Reading) = (end - r.time) / 60_000.0
                val length = ago(points.first())
                if (length < LEAST || points.size < 4) return null

                // One value per step, averaged; gaps filled in a straight line.
                val step = max(.5, length / 400)
                val n = floor(length / step).toInt() + 1
                val meat = DoubleArray(n); val count = IntArray(n)
                for (r in points) {
                    val i = max(0, n - 1 - floor(ago(r) / step + .5).toInt())
                    meat[i] += r.meat; count[i]++
                }
                var before = -1
                for (i in 0 until n) if (count[i] > 0) {
                    meat[i] /= count[i].toDouble()
                    for (j in before + 1 until i) {
                        val b = if (before < 0) i else before
                        meat[j] = meat[b] + (meat[i] - meat[b]) * if (before < 0) 1.0 else (j - before).toDouble() / (i - before)
                    }
                    before = i
                }

                /** A straight line through the last so many minutes: its value now, and the change per minute. */
                fun line(minutes: Double): Pair<Double, Double> {
                    val m = max(3, minOf(n, floor(minutes / step).toInt() + 1))
                    val c = (m - 1) / 2.0
                    var a = 0.0; var b = 0.0; var mean = 0.0
                    for (i in 0 until m) { val y = meat[n - m + i]; a += (i - c) * y; b += (i - c) * (i - c); mean += y / m }
                    return mean + a / b * c to a / b / step
                }
                fun at(part: Double): Double {
                    val x = part * (n - 1); val i = floor(x).toInt()
                    return if (i + 1 < n) meat[i] + (meat[i + 1] - meat[i]) * (x - i) else meat[n - 1]
                }
                return Sofar(length, line(WINDOWS[0]).first, meat.min(), WINDOWS.map { line(it).second }, listOf(.2, .4, .6, .8).map(::at))
            }
        }
    }

    /** One line per block of numbers: its name, then the numbers. */
    private val net: Map<String, DoubleArray> by lazy {
        Forecast::class.java.getResource("/forecast.txt")!!.readText().trim().lines().filter { !it.startsWith("#") }
            .map { it.split(" ") }.associate { l -> l[0] to DoubleArray(l.size - 1) { l[it + 1].toDouble() } }
    }

    private fun layer(x: DoubleArray, name: String): DoubleArray {
        val weights = net.getValue(name); val bias = net[name + "0"]
        return DoubleArray(weights.size / x.size) { i -> var s = bias?.get(i) ?: 0.0; for (j in x.indices) s += weights[i * x.size + j] * x[j]; s }
    }
    private fun DoubleArray.bent() = DoubleArray(size) { tanh(this[it]) }

    /** Two layers, and a shortcut straight from the input. Answers with logs of minutes: early, middle and late. */
    private fun learned(features: DoubleArray): DoubleArray {
        val mean = net.getValue("mean"); val spread = net.getValue("spread")
        val x = DoubleArray(features.size) { ((features[it] - mean[it]) / spread[it]).coerceIn(-6.0, 6.0) }
        val deep = layer(layer(layer(x, "a").bent(), "b").bent(), "c")
        val short = layer(x, "s")
        val o = DoubleArray(deep.size) { deep[it] + short[it] }
        fun up(i: Int) = ln(1 + exp(o[i]))
        val wide = net.getValue("wide")[0]
        return doubleArrayOf(o[2] - wide * (up(1) + up(0)), o[2], o[2] + wide * (up(3) + up(4)))
    }
}
