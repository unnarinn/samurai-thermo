package dev.samurai.thermo

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Test

class LimitsTest {
    /** Every change with the minute it came, for an ambient curve that starts when the limits are set. */
    private fun run(low: Int, high: Int, length: Int = 400, ambient: (Double) -> Double?): String {
        val points = ArrayList<Reading>()
        var limits = Limits(low.toDouble(), high.toDouble(), 0)
        val said = ArrayList<String>()
        for (s in 0 until length * 60 step 5) {
            val a = ambient(s / 60.0) ?: continue
            points += Reading(s * 1000L, 50.0, a + .2 * sin(s * 1.7))
            val before = limits.heat
            limits = limits.check(points)
            if (limits.heat != before) said += "${limits.heat} ${s / 60}"
        }
        return said.joinToString()
    }
    /** Levels off at 100. */
    private fun warm(m: Double) = 100 - 80 * exp(-m / 12)
    private fun from(minute: Int, m: Double, then: (Double) -> Double) = if (m < minute) warm(m) else then(m - minute)

    private val lid = { m: Double -> from(200, m) { if (it < 2) 55.0 else 100 - 45 * exp(-(it - 2) / 6) } }
    private val wrapping = { m: Double -> from(200, m) { if (it < 10) 30.0 else 100 - 70 * exp(-(it - 10) / 10) } }
    private val dying = { m: Double -> from(200, m) { 20 + 80 * exp(-it / 160) } }

    @Test fun quietOnTheWayUpAndInside() = assertEquals("", run(90, 112, ambient = ::warm))
    @Test fun quietOnTheCounter() = assertEquals("", run(90, 112) { 21.0 })
    @Test fun quietWhileTheOvenSwings() = assertEquals("", run(90, 112) { warm(it) + 14 * sin(it * PI / 10) * (1 - exp(-it / 30)) })
    @Test fun quietWhenTheLidIsOpened() = assertEquals("", run(90, 112, ambient = lid))
    @Test fun quietWhileTheMeatIsWrapped() = assertEquals("", run(90, 112, ambient = wrapping))
    @Test fun ringsWhenTheFireDies() = assertEquals("Low 238", run(90, 112, ambient = dying))
    @Test fun ringsWhenItIsTooHot() = assertEquals("High 201, Fine 231", run(90, 112) { if (it in 200.0..230.0) 130.0 else warm(it) })
    @Test fun ringsWhenTheHeatWentWhileOutOfRange() = assertEquals("Low 254", run(90, 112) { if (it in 200.0..240.0) null else from(200, it) { 70.0 } })

    @Test fun aShortGapDoesNotSilenceIt() = assertEquals("Low 238", run(90, 112) { if (it in 260.0..266.0) null else dying(it) })
    @Test fun levellingOffBelowTheLimitsIsSaidOnce() = assertEquals("Stuck 61", run(110, 130, ambient = ::warm))
    @Test fun aLidDoesNotRepeatIt() = assertEquals("Stuck 61", run(110, 130, ambient = lid))
    @Test fun ringsWhenItFallsBeforeTheLimitsWereReached() = assertEquals("Stuck 61, Falling 220", run(110, 130, ambient = dying))

    @Test fun suggestsLimitsAroundASettledOven() {
        fun suggest(ambient: (Double) -> Double) = Limits.suggested(List(600) { Reading(it * 5_000L, 40.0, ambient(it / 12.0)) }, 0).let { "${it.low} ${it.high}" }
        assertEquals("140.0 175.0", suggest { 148 + 3.5 * sin(it * .7) }); assertEquals("70.0 150.0", suggest { 40 + it * .5 }); assertEquals("70.0 230.0", suggest { 80 + it * 2 })
    }
}
